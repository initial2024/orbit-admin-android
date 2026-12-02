package de.kango99w.orbitadmin

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class PrivateContact(val name:String,val email:String)
internal object PrivateContactPolicy {
    const val MAX=100
    fun normalize(name:String,email:String):PrivateContact? {
        val n=name.trim();val e=email.trim().lowercase(java.util.Locale.ROOT)
        if(n.length>80||n.any{it.isISOControl()}||e.length>254||e.any{it.isISOControl()||it in ",;"}||
            !NativePrivateMailClient.validEmailList(e,true))return null
        return PrivateContact(n,e)
    }
    fun append(current:String,email:String,maxLength:Int=1200):String? {
        val contact=normalize("",email)?:return null
        if(current.isNotBlank()&&!NativePrivateMailClient.validEmailList(current,true))return null
        val parts=current.split(',', ';', '\n').map{it.trim()}.filter{it.isNotBlank()}
        val result=(parts+contact.email).distinctBy{it.lowercase(java.util.Locale.ROOT)}.joinToString(", ")
        return result.takeIf{maxLength in 1..1200&&it.length<=maxLength&&NativePrivateMailClient.validEmailList(it,true)}
    }
    /** One address only. Reject malformed display-name and group syntax. */
    fun fromSender(value:String):PrivateContact? {
        if(value.length>500||value.any{it.isISOControl()})return null
        if('<' !in value && '>' !in value)return normalize("",value)
        val match=Regex("^([^<>]*?)\\s*<([^<>]+)>$").matchEntire(value.trim())?:return null
        return normalize(match.groupValues[1].trim().trim('"').take(80),match.groupValues[2])
    }
    fun suggestions(rows:List<PrivateContact>,current:String):List<PrivateContact> {
        val parts=current.split(',', ';', '\n')
        val query=parts.last().trim()
        if(query.length<2||NativePrivateMailClient.validEmailList(query,true))return emptyList()
        val selected=parts.dropLast(1).map{it.trim().lowercase(java.util.Locale.ROOT)}.toSet()
        return rows.filter{it.email !in selected &&
            (it.email.contains(query,true)||it.name.contains(query,true))}.take(5)
    }
    fun complete(current:String,email:String,maxLength:Int=1200):String? {
        val parts=current.split(',', ';', '\n')
        // A complete last address is an explicit recipient, not autocomplete text.
        if(NativePrivateMailClient.validEmailList(parts.last().trim(),true))return append(current,email,maxLength)
        return append(parts.dropLast(1).joinToString(", "),email,maxLength)
    }
    fun valid(rows:List<PrivateContact>)=rows.size<=MAX&&rows.map{it.email}.distinct().size==rows.size&&
        rows.all{normalize(it.name,it.email)==it}
}

internal class PrivateContactsStore(context:Context) {
    private val dir=File(context.noBackupFilesDir,"orbit-private-contacts")
    private val alias="orbit_private_contacts_aes_gcm_v1"
    private val maxBytes=120_000
    private var generation=0L
    @Synchronized fun epoch()=generation
    @Synchronized fun invalidate(){generation++}
    private fun aad(owner:String)=("orbit-private-contacts-v1:"+owner).toByteArray(Charsets.UTF_8)
    private fun target(owner:String):AtomicFile {
        require(PrivateMailDraftStore.validOwner(owner))
        val name=MessageDigest.getInstance("SHA-256").digest(aad(owner)).joinToString(""){"%02x".format(it.toInt() and 255)}
        return AtomicFile(File(dir,name+".contacts"))
    }
    private fun key(create:Boolean):SecretKey? {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        if(!create)return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    /** null means corrupt/unavailable, not empty. Never overwrite an unreadable address book. */
    @Synchronized fun load(owner:String,epoch:Long):List<PrivateContact>? {
        if(epoch!=generation||!PrivateMailDraftStore.validOwner(owner))return null
        return try {
            val f=target(owner)
            if(!f.baseFile.exists()&&!File(f.baseFile.path+".bak").exists())return emptyList()
            val raw=f.openRead().use{input->
                val buffer=ByteArray(maxBytes+29);var n=0
                while(n<buffer.size){val r=input.read(buffer,n,buffer.size-n);if(r<0)break;n+=r}
                if(n !in 29..maxBytes+28)return null
                buffer.copyOf(n)
            }
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(false)?:return null,GCMParameterSpec(128,raw.copyOfRange(0,12)))
            cipher.updateAAD(aad(owner))
            val plain=cipher.doFinal(raw,12,raw.size-12)
            val obj=try{JSONObject(String(plain,Charsets.UTF_8))}finally{plain.fill(0)}
            if(obj.optInt("v")!=1)return null
            val array=obj.getJSONArray("contacts")
            if(array.length()>PrivateContactPolicy.MAX)return null
            val rows=(0 until array.length()).map{val item=array.getJSONObject(it);PrivateContact(item.getString("name"),item.getString("email"))}
            rows.takeIf{PrivateContactPolicy.valid(it)}
        }catch(_:Exception){null}
    }
    @Synchronized fun save(owner:String,epoch:Long,rows:List<PrivateContact>,expected:List<PrivateContact>?=null):Boolean {
        if(epoch!=generation||!PrivateMailDraftStore.validOwner(owner)||!PrivateContactPolicy.valid(rows))return false
        val current=load(owner,epoch)?:return false
        // Compare while holding the same store lock as the atomic write. A stale
        // dialog may not silently overwrite contacts edited by another entry point.
        if(expected!=null&&current!=expected)return false
        return try{
            val array=JSONArray();rows.forEach{array.put(JSONObject().put("name",it.name).put("email",it.email))}
            val bytes=JSONObject().put("v",1).put("contacts",array).toString().toByteArray(Charsets.UTF_8)
            if(bytes.size>maxBytes||(!dir.isDirectory&&!dir.mkdirs()))return false
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key(true)?:return false);cipher.updateAAD(aad(owner))
            val encrypted=try{cipher.doFinal(bytes)}finally{bytes.fill(0)}
            if(cipher.iv.size!=12)return false
            val f=target(owner);val out=f.startWrite()
            try{out.write(cipher.iv);out.write(encrypted);f.finishWrite(out);true}catch(_:Exception){f.failWrite(out);false}
        }catch(_:Exception){false}
    }
    @Synchronized fun clearAll():Boolean {
        generation++
        val keyRemoved=try{val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};ks.deleteEntry(alias);!ks.containsAlias(alias)}catch(_:Exception){false}
        val filesRemoved=try{!dir.exists()||dir.deleteRecursively()}catch(_:Exception){false}
        return keyRemoved&&filesRemoved
    }
}
