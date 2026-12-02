package de.kango99w.orbitadmin

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.locks.ReentrantLock
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One bounded, encrypted staging slot per bound device. No source URI, password,
 * TOTP, plaintext name or plaintext file is persisted. All calls are on IO. */
internal class NativeTransferCheckpointStore(context:Context,private val receiving:Boolean=false) {
    private val root=File(context.noBackupFilesDir,if(receiving)"orbit-receive-checkpoints-v1" else "orbit-transfer-checkpoints-v1")
    private val alias=if(receiving)"orbit_receive_checkpoint_aes_gcm_v1" else ALIAS
    companion object {
        const val CHUNK=8388608
        const val MAX=104857600L
        private const val ALIAS="orbit_transfer_checkpoint_aes_gcm_v1"
        private const val META_LIMIT=16384
        private val ownerPattern=Regex("^[A-Za-z0-9_-]{16,128}$")
        private val tokenPattern=Regex("^[A-Za-z0-9_-]{43}$")
        private val idPattern=Regex("^[A-Za-z0-9_-]{20,64}$")
        private val processLock=ReentrantLock()
        fun <T> exclusive(busy:()->T,action:()->T):T {
            if(!processLock.tryLock())return busy()
            try{return action()}finally{processLock.unlock()}
        }
        internal fun digest(bytes:ByteArray)=Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes))
    }
    data class Record(val id:String,val token:String,val key:ByteArray,val expires:Long,
        val total:Long,val hashes:List<String>,val manifestHash:String,val finalizing:Boolean=false,val committed:Boolean=false){
        val count:Int get()=((total+CHUNK-1)/CHUNK).toInt()
        fun wipe(){key.fill(0)}
        override fun toString()="NativeTransferCheckpoint(redacted)"
    }
    private fun dir(owner:String):File{
        require(ownerPattern.matches(owner))
        val name=digest(owner.toByteArray(Charsets.UTF_8))
        return File(root,name)
    }
    private fun metadata(owner:String)=AtomicFile(File(dir(owner),"checkpoint"))
    private fun aad(owner:String)=((if(receiving)"orbit-receive-checkpoint-v1:" else "orbit-transfer-checkpoint-v1:")+owner).toByteArray(Charsets.UTF_8)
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
    fun hasAny():Boolean=try{root.exists()&&root.listFiles()?.isNotEmpty()!=false}catch(_:Exception){true}
    fun exists(owner:String):Boolean=try{dir(owner).exists()}catch(_:Exception){false}
    fun begin(owner:String,requiredBytes:Long=MAX):Boolean {
        require(requiredBytes in 1..MAX)
        val d=dir(owner)
        if(d.exists())return false
        // Bound disk consumption even if an older device binding was abandoned.
        if(!root.isDirectory&&!root.mkdirs())return false
        if(root.listFiles()?.isNotEmpty()!=false)return false
        if(root.usableSpace<requiredBytes+2L*1024*1024)return false
        return d.mkdir()
    }
    private fun packet(owner:String,index:Int):File{
        require(index in 0..13)
        return File(dir(owner),if(index==13)"manifest" else "chunk-$index")
    }
    fun writePacket(owner:String,index:Int,bytes:ByteArray):String{
        require(bytes.size in 29..CHUNK+28)
        if(index==13)require(bytes.size<=META_LIMIT)
        val f=packet(owner,index)
        if(f.exists())throw IOException("CHECKPOINT_PACKET_EXISTS")
        FileOutputStream(f).use{out->out.write(bytes);out.fd.sync()}
        return digest(bytes)
    }
    private fun validate(r:Record){
        require(idPattern.matches(r.id)&&tokenPattern.matches(r.token)&&r.key.size==32)
        require(!r.committed||(receiving&&r.finalizing))
        require(r.total in 1..MAX&&r.expires>0&&r.hashes.size==r.count&&r.hashes.all{tokenPattern.matches(it)}&&tokenPattern.matches(r.manifestHash))
    }
    fun seal(owner:String,r:Record){
        validate(r)
        val data=JSONObject().put("v",1).put("id",r.id).put("token",r.token)
            .put("key",Base64.getUrlEncoder().withoutPadding().encodeToString(r.key))
            .put("expires",r.expires).put("total",r.total).put("hashes",JSONArray(r.hashes))
            .put("manifest",r.manifestHash).put("finalizing",r.finalizing).put("committed",r.committed)
            .toString().toByteArray(Charsets.UTF_8)
        try{
            require(data.size<=META_LIMIT)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key(true)?:throw IOException("CHECKPOINT_KEY"))
            cipher.updateAAD(aad(owner))
            val enc=cipher.doFinal(data)
            require(cipher.iv.size==12)
            val file=metadata(owner);val out=file.startWrite()
            try{out.write(cipher.iv);out.write(enc);file.finishWrite(out)}catch(e:Exception){file.failWrite(out);throw e}
            finally{enc.fill(0)}
        }finally{data.fill(0)}
    }
    private fun bounded(file:File,max:Int):ByteArray{
        if(!file.isFile||file.length() !in 1..max.toLong())throw IOException("CHECKPOINT_LENGTH")
        return file.inputStream().use{input->
            val bytes=ByteArray(file.length().toInt());var n=0
            while(n<bytes.size){val got=input.read(bytes,n,bytes.size-n);if(got<=0)throw IOException("CHECKPOINT_LENGTH");n+=got}
            if(input.read()!=-1)throw IOException("CHECKPOINT_LENGTH")
            bytes
        }
    }
    fun load(owner:String):Record? {
        var decoded:ByteArray?=null
        return try{
            val file=metadata(owner)
            val raw=file.openRead().use{input->
                val b=ByteArray(META_LIMIT+29);var n=0
                while(n<b.size){val got=input.read(b,n,b.size-n);if(got<0)break;if(got==0)throw IOException("CHECKPOINT_LENGTH");n+=got}
                if(n !in 29..META_LIMIT+28)throw IOException("CHECKPOINT_LENGTH")
                b.copyOf(n)
            }
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(false)?:return null,GCMParameterSpec(128,raw.copyOfRange(0,12)))
            cipher.updateAAD(aad(owner))
            val plain=cipher.doFinal(raw,12,raw.size-12)
            val obj=try{JSONObject(String(plain,Charsets.UTF_8))}finally{plain.fill(0);raw.fill(0)}
            require(obj.getInt("v")==1)
            val hashes=obj.getJSONArray("hashes")
            require(hashes.length() in 1..13)
            val bytes=Base64.getUrlDecoder().decode(obj.getString("key"));decoded=bytes
            val r=Record(obj.getString("id"),obj.getString("token"),bytes,obj.getLong("expires"),
                obj.getLong("total"),(0 until hashes.length()).map{hashes.getString(it)},obj.getString("manifest"),obj.getBoolean("finalizing"),obj.optBoolean("committed",false))
            validate(r);decoded=null;r
        }catch(_:Exception){null}finally{decoded?.fill(0)}
    }
    fun readPacket(owner:String,r:Record,index:Int):ByteArray{
        validate(r);require(index==13||index in 0 until r.count)
        val max=if(index==13)META_LIMIT else (minOf(CHUNK.toLong(),r.total-index.toLong()*CHUNK)+28).toInt()
        val bytes=bounded(packet(owner,index),max)
        if((index!=13&&bytes.size!=max)||digest(bytes)!=(if(index==13)r.manifestHash else r.hashes[index])){
            bytes.fill(0);throw IOException("CHECKPOINT_INTEGRITY")
        }
        return bytes
    }
    /** Only after an authenticated ready response. Keep the sealed metadata
     * and key so a lost UI response does not lose the share. Never use for receive. */
    fun compactReadyUpload(owner:String,r:Record):Boolean {
        if(receiving||!r.finalizing)return false
        val persisted=load(owner)?:return false
        try{
            if(!persisted.finalizing||persisted.id!=r.id||persisted.token!=r.token||
                persisted.expires!=r.expires||persisted.total!=r.total||
                persisted.hashes!=r.hashes||persisted.manifestHash!=r.manifestHash||
                !MessageDigest.isEqual(persisted.key,r.key))return false
            var ok=true
            for(i in 0..13){val f=packet(owner,i);if(f.exists()&&!f.delete())ok=false}
            return ok
        }finally{persisted.wipe()}
    }
    fun clear(owner:String):Boolean=try{val d=dir(owner);!d.exists()||d.deleteRecursively()}catch(_:Exception){false}
    /** Called only on deliberate local device unbinding, not ordinary screen lock. */
    fun clearAll():Boolean=try{!root.exists()||root.deleteRecursively()}catch(_:Exception){false}
}
