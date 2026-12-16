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

internal class PrivateSentStore(context:Context) {
    private val dir=File(context.noBackupFilesDir,"orbit-private-sent")
    private val alias="orbit_private_sent_aes_gcm_v1"
    private val maxBytes=750_000
    private var generation=0L
    @Synchronized fun epoch()=generation
    @Synchronized fun invalidate(){generation++}
    // The original receipt namespace, shape, and file name never change. Memos use
    // a separate authenticated namespace under the same owner/session/clear lifecycle.
    private enum class Record(val field:String, val suffix:String, val prefix:String) {
        SENT("receipts", ".sent", "orbit-private-sent-v1:"),
        AGENDA("memos", ".agenda", "orbit-private-agenda-v1:")
    }
    // Ordinary-device keys can address only .agenda files, never .sent records.
    private fun validOwner(owner: String, record: Record) =
        PrivateMailDraftStore.validOwner(owner) ||
            (record == Record.AGENDA && LocalAgendaScope.isOrdinary(owner))

    private fun aad(owner:String,record:Record)=(record.prefix+owner).toByteArray(Charsets.UTF_8)
    private fun target(owner:String,record:Record):AtomicFile {
        require(validOwner(owner,record))
        val name=MessageDigest.getInstance("SHA-256").digest(aad(owner,record)).joinToString(""){"%02x".format(it.toInt() and 255)}
        return AtomicFile(File(dir,name+record.suffix))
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
    /** null means corrupt/unavailable, not empty. Never overwrite an unreadable receipt history. */
    private fun read(owner:String,epoch:Long,record:Record):JSONArray? {
        if(epoch!=generation||!validOwner(owner,record))return null
        return try {
            val f=target(owner,record)
            if(!f.baseFile.exists()&&!File(f.baseFile.path+".bak").exists())return JSONArray()
            val raw=f.openRead().use{input->
                val buffer=ByteArray(maxBytes+29);var n=0
                while(n<buffer.size){val r=input.read(buffer,n,buffer.size-n);if(r<0)break;n+=r}
                if(n !in 29..maxBytes+28)return null
                buffer.copyOf(n)
            }
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(false)?:return null,GCMParameterSpec(128,raw.copyOfRange(0,12)))
            cipher.updateAAD(aad(owner,record))
            val plain=cipher.doFinal(raw,12,raw.size-12)
            val obj=try{JSONObject(String(plain,Charsets.UTF_8))}finally{plain.fill(0)}
            if(obj.optInt("v")!=1)return null
            obj.getJSONArray(record.field)
        }catch(_:Exception){null}
    }
    private fun write(owner:String,epoch:Long,record:Record,array:JSONArray):Boolean {
        if(epoch!=generation||!validOwner(owner,record))return false
        return try{
            val bytes=JSONObject().put("v",1).put(record.field,array).toString().toByteArray(Charsets.UTF_8)
            if(bytes.size>maxBytes||(!dir.isDirectory&&!dir.mkdirs()))return false
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key(true)?:return false);cipher.updateAAD(aad(owner,record))
            val encrypted=try{cipher.doFinal(bytes)}finally{bytes.fill(0)}
            if(cipher.iv.size!=12)return false
            val f=target(owner,record);val out=f.startWrite()
            try{out.write(cipher.iv);out.write(encrypted);f.finishWrite(out);true}catch(_:Exception){f.failWrite(out);false}
        }catch(_:Exception){false}
    }
    @Synchronized fun load(owner:String,epoch:Long):List<PrivateSentReceipt>? {
        val array=read(owner,epoch,Record.SENT)?:return null
        if(array.length()>100)return null
        return try {
            val rows=(0 until array.length()).map{PrivateSentReceipt.parse(array.getJSONObject(it))?:return null}
            rows.takeIf{PrivateSentReceipt.validRows(it)}
        }catch(_:Exception){null}
    }
    @Synchronized fun save(owner:String,epoch:Long,rows:List<PrivateSentReceipt>):Boolean {
        if(!PrivateSentReceipt.validRows(rows)||load(owner,epoch)==null)return false
        return try {
            val array=JSONArray();rows.forEach{array.put(it.json())}
            write(owner,epoch,Record.SENT,array)
        }catch(_:Exception){false}
    }
    @Synchronized fun memos(owner:String,epoch:Long):List<AgendaMemo>? =
        read(owner,epoch,Record.AGENDA)?.let { AgendaMemo.decode(it) }

    /** Compare before replacing so a stale editor cannot overwrite new or unreadable notes. */
    @Synchronized fun replaceMemos(owner:String,epoch:Long,before:List<AgendaMemo>,after:List<AgendaMemo>):Boolean {
        if(!AgendaMemo.validList(after)||memos(owner,epoch)!=before)return false
        return try {
            write(owner,epoch,Record.AGENDA,AgendaMemo.encode(after)) && memos(owner,epoch)==after
        }catch(_:Exception){false}
    }
    @Synchronized fun append(owner:String,epoch:Long,item:PrivateSentReceipt):Boolean {
        if(!item.valid())return false
        val rows=load(owner,epoch)?:return false
        return save(owner,epoch,PrivateSentReceipt.merge(rows,item))
    }
    @Synchronized fun canceled(owner:String,epoch:Long,id:String):Boolean {
        val rows=load(owner,epoch)?:return false
        if(rows.none{it.id==id&&it.scheduledAt.isNotEmpty()})return false
        return save(owner,epoch,rows.map{if(it.id==id)it.copy(canceled=true) else it})
    }
    @Synchronized fun clearAll():Boolean {
        generation++
        val keyRemoved=try{val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};ks.deleteEntry(alias);!ks.containsAlias(alias)}catch(_:Exception){false}
        val filesRemoved=try{!dir.exists()||dir.deleteRecursively()}catch(_:Exception){false}
        return keyRemoved&&filesRemoved
    }
}
