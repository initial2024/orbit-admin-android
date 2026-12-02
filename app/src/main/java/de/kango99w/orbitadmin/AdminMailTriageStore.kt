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

/** Local reversible presentation rules, never a server rejection or deletion. */
internal data class AdminMailTriage(val spam:Set<String> = emptySet(),val blocked:Set<String> = emptySet()) {
    fun isSpam(mailbox:String,id:String,sender:String):Boolean =
        key(mailbox,id)?.let{it in spam}==true || PrivateContactPolicy.fromSender(sender)?.email?.let{it in blocked}==true
    fun mark(mailbox:String,id:String,value:Boolean):AdminMailTriage? {
        val k=key(mailbox,id)?:return null
        return copy(spam=if(value)spam+k else spam-k).takeIf{it.valid()}
    }
    fun block(sender:String,value:Boolean):AdminMailTriage? {
        val e=PrivateContactPolicy.fromSender(sender)?.email?:return null
        return copy(blocked=if(value)blocked+e else blocked-e).takeIf{it.valid()}
    }
    fun valid()=spam.size<=500&&blocked.size<=200&&spam.all{it.matches(Regex("[A-Za-z0-9-]{8,64}:[A-Za-z0-9-]{8,64}"))}&&blocked.all{PrivateContactPolicy.normalize("",it)?.email==it}
    companion object {
        fun key(mailbox:String,id:String):String?=if(AdminNativeModels.validId(mailbox)&&AdminNativeModels.validId(id))"$mailbox:$id" else null
    }
}
internal class AdminMailTriageStore(context:Context) {
    private val dir=File(context.noBackupFilesDir,"orbit-admin-mail-triage")
    private val alias="orbit_admin_mail_triage_aes_gcm_v1"
    private val maxBytes=120_000
    private var generation=0L
    @Synchronized fun epoch()=generation
    @Synchronized fun invalidate(){generation++}
    private fun aad(owner:String)=("orbit-admin-mail-triage-v1:"+owner).toByteArray(Charsets.UTF_8)
    private fun target(owner:String):AtomicFile {
        require(PrivateMailDraftStore.validOwner(owner))
        val name=MessageDigest.getInstance("SHA-256").digest(aad(owner)).joinToString(""){"%02x".format(it.toInt() and 255)}
        return AtomicFile(File(dir,name+".triage"))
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
    /** null means corrupt/unavailable, not empty. Never overwrite an unreadable mail triage store. */
    @Synchronized fun load(owner:String,epoch:Long):AdminMailTriage? {
        if(epoch!=generation||!PrivateMailDraftStore.validOwner(owner))return null
        return try {
            val f=target(owner)
            if(!f.baseFile.exists()&&!File(f.baseFile.path+".bak").exists())return AdminMailTriage()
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
            fun read(name:String,max:Int):Set<String> {
                val array=obj.getJSONArray(name);require(array.length()<=max)
                val rows=(0 until array.length()).map{array.getString(it)}
                require(rows.distinct().size==rows.size);return rows.toSet()
            }
            AdminMailTriage(read("spam",500),read("blocked",200)).takeIf{it.valid()}
        }catch(_:Exception){null}
    }
    @Synchronized fun save(owner:String,epoch:Long,rows:AdminMailTriage,expected:AdminMailTriage?=null):Boolean {
        if(epoch!=generation||!PrivateMailDraftStore.validOwner(owner)||!rows.valid())return false
        val current=load(owner,epoch)?:return false
        // Compare while holding the same store lock as the atomic write. A stale
        // dialog may not silently overwrite rules edited by another entry point.
        if(expected!=null&&current!=expected)return false
        return try{
            val bytes=JSONObject().put("v",1).put("spam",JSONArray(rows.spam.toList().sorted())).put("blocked",JSONArray(rows.blocked.toList().sorted())).toString().toByteArray(Charsets.UTF_8)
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
