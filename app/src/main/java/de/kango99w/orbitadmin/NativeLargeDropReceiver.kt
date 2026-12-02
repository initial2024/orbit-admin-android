package de.kango99w.orbitadmin

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HttpsURLConnection

/** Native reader for browser v2 single-file and v3 multi-file transfers.
 * No account cookies, no arbitrary URL fetch, no key in HTTP requests. */
internal object NativeLargeDropReceiver {
    const val CHUNK=8*1024*1024
    const val MAX=100L*1024*1024
    private const val ORIGIN="https://inbox.kango99w.de"
    private val idPattern=Regex("^[A-Za-z0-9_-]{20,64}$")
    private val tokenPattern=Regex("^[A-Za-z0-9_-]{32,128}$")
    data class Link(val id:String,val key:ByteArray)
    data class Entry(val name:String,val size:Long)
    data class Manifest(val name:String,val size:Long,val count:Int,val hashes:List<String>,val entries:List<Entry> = listOf(Entry(name,size)))
    class Prepared(val link:Link,val token:String,val manifest:Manifest,
        val manifestPacket:ByteArray?=null,val resumed:Boolean=false) {
        fun wipe(){link.key.fill(0);manifestPacket?.fill(0)}
    }
    // Re-entry of the exact original link is mandatory, including its secret
    // fragment. No discovery or listing of locally saved recipient keys.
    internal fun recoveryOwner(link:Link):String {
        require(idPattern.matches(link.id)&&link.key.size==32)
        val hash=MessageDigest.getInstance("SHA-256")
        hash.update("orbit-receive-v1:".toByteArray(Charsets.UTF_8))
        hash.update(link.id.toByteArray(Charsets.UTF_8));hash.update(0.toByte())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash.digest(link.key))
    }
    internal fun recoveryUsable(r:NativeTransferCheckpointStore.Record,link:Link,now:Long):Boolean =
        r.id==link.id&&r.expires>now&&MessageDigest.isEqual(r.key,link.key)
    fun parse(raw:String):Link? {
        if(raw.length>512)return null
        return try {
            val uri=URI(raw.trim())
            if(uri.scheme!="https"||uri.host!="inbox.kango99w.de"||uri.port!=-1||
                uri.rawUserInfo!=null||uri.rawPath!="/")return null
            val query=Regex("^large-drop=([A-Za-z0-9_-]{20,64})$").matchEntire(uri.rawQuery.orEmpty())?:return null
            val fragment=Regex("^v=2&k=([A-Za-z0-9_-]{43})$").matchEntire(uri.rawFragment.orEmpty())?:return null
            val key=Base64.getUrlDecoder().decode(fragment.groupValues[1])
            if(key.size!=32||Base64.getUrlEncoder().withoutPadding().encodeToString(key)!=fragment.groupValues[1])return null
            Link(query.groupValues[1],key)
        }catch(_:Exception){null}
    }
    private fun exactNumber(v:Any?):Long {
        val n=v as? Number?:throw IOException("TRANSFER_CONTRACT")
        val l=n.toLong()
        if(n.toDouble()!=l.toDouble()||l<0)throw IOException("TRANSFER_CONTRACT")
        return l
    }
    private fun entryName(raw:Any?):String {
        val name=raw as? String?:throw IOException("TRANSFER_FILENAME")
        if(name.isBlank()||name.length>180||name.all{it=='.'}||name.any{it.isISOControl()||it=='/'||it=='\\'||Character.getType(it)==Character.FORMAT.toInt()})throw IOException("TRANSFER_FILENAME")
        return name
    }
    fun manifest(v:JSONObject):Manifest {
        val version=exactNumber(v.opt("v"))
        if(version !in 2L..3L)throw IOException("TRANSFER_VERSION")
        val size=exactNumber(v.opt("size"))
        if(size !in 1..MAX||exactNumber(v.opt("chunk_size"))!=CHUNK.toLong())throw IOException("TRANSFER_SIZE")
        val entries=if(version==2L)listOf(Entry(entryName(v.opt("name")),size)) else {
            val files=v.optJSONArray("files")?:throw IOException("TRANSFER_CONTRACT")
            if(files.length() !in 2..10)throw IOException("TRANSFER_FILE_COUNT")
            (0 until files.length()).map { i->
                val row=files.optJSONObject(i)?:throw IOException("TRANSFER_CONTRACT")
                val bytes=exactNumber(row.opt("size"))
                if(bytes !in 1..MAX)throw IOException("TRANSFER_SIZE")
                Entry(entryName(row.opt("name")),bytes)
            }.also { if(it.sumOf{entry->entry.size}!=size)throw IOException("TRANSFER_SIZE") }
        }
        val count=((size+CHUNK-1)/CHUNK).toInt()
        if(exactNumber(v.opt("chunk_count"))!=count.toLong())throw IOException("TRANSFER_CONTRACT")
        val hashes=v.optJSONArray("chunk_plain_sha256")?:throw IOException("TRANSFER_CONTRACT")
        if(hashes.length()!=count)throw IOException("TRANSFER_CONTRACT")
        val rows=(0 until count).map {
            val hash=hashes.opt(it) as? String?:throw IOException("TRANSFER_CONTRACT")
            if(!Regex("^[A-Za-z0-9_-]{43}$").matches(hash))throw IOException("TRANSFER_CONTRACT")
            hash
        }
        return Manifest(if(version==2L)entries.first().name else "Orbit-files.zip",size,count,rows,entries)
    }
    // Numbered, flat entries prevent collisions (including case-insensitive
    // filesystems), path traversal and Windows device/stream filename tricks.
    internal fun archiveName(index:Int,name:String):String {
        val clean=name.map{if(it in ":*?\"<>|") '_' else it}.joinToString("").trimEnd(' ','.')
        return (index+1).toString().padStart(2,'0')+"-"+clean.ifBlank{"file.bin"}
    }
    internal fun writeVerifiedPayload(m:Manifest,out:OutputStream,allowed:()->Boolean,chunk:(Int)->ByteArray) {
        fun write(stream:OutputStream,zip:ZipOutputStream?) {
            var fileIndex=0
            var remaining=m.entries.first().size
            if(zip!=null)zip.putNextEntry(ZipEntry(archiveName(fileIndex,m.entries[fileIndex].name)))
            for(i in 0 until m.count){
                if(!allowed())throw IOException("TRANSFER_CANCELLED_AFTER_COMMIT")
                val plain=chunk(i)
                try{
                    val expected=minOf(CHUNK.toLong(),m.size-i.toLong()*CHUNK).toInt()
                    if(plain.size!=expected)throw IOException("TRANSFER_LENGTH")
                    var offset=0
                    while(offset<plain.size){
                        if(!allowed())throw IOException("TRANSFER_CANCELLED_AFTER_COMMIT")
                        val n=minOf(8192L,remaining,(plain.size-offset).toLong()).toInt()
                        if(n<=0)throw IOException("TRANSFER_LENGTH")
                        stream.write(plain,offset,n);offset+=n;remaining-=n
                        if(remaining==0L){
                            zip?.closeEntry()
                            fileIndex++
                            if(fileIndex<m.entries.size){
                                remaining=m.entries[fileIndex].size
                                zip?.putNextEntry(ZipEntry(archiveName(fileIndex,m.entries[fileIndex].name)))
                            }
                        }
                    }
                }finally{plain.fill(0)}
            }
            if(fileIndex!=m.entries.size||remaining!=0L||!allowed())throw IOException("TRANSFER_LENGTH_OR_CANCELLED")
            stream.flush()
        }
        if(m.entries.size==1)out.use{write(it,null)}
        else ZipOutputStream(out).use{zip->zip.setLevel(0);write(zip,zip)}
    }
    fun decrypt(packet:ByteArray,link:Link,label:String,index:Int?=null,count:Int?=null):ByteArray {
        if(packet.size<29||packet.size>CHUNK+28||link.key.size!=32||!idPattern.matches(link.id))throw IOException("TRANSFER_PACKET")
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(link.key,"AES"),GCMParameterSpec(128,packet.copyOfRange(0,12)))
        cipher.updateAAD("kango-large-temp-drop:v2:${link.id}:$label:${index?:""}:${count?:""}".toByteArray(Charsets.UTF_8))
        return cipher.doFinal(packet,12,packet.size-12)
    }
    fun verifyChunk(packet:ByteArray,prepared:Prepared,index:Int):ByteArray {
        val m=prepared.manifest
        if(index !in 0 until m.count)throw IOException("TRANSFER_INDEX")
        val size=minOf(CHUNK.toLong(),m.size-index.toLong()*CHUNK).toInt()
        if(packet.size!=size+28)throw IOException("TRANSFER_LENGTH")
        val plain=decrypt(packet,prepared.link,"chunk",index,m.count)
        val hash=Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(plain))
        if(plain.size!=size||hash!=m.hashes[index]){plain.fill(0);throw IOException("TRANSFER_HASH")}
        return plain
    }
    private fun request(id:String,path:String,method:String,token:String?,limit:Int,mime:String?):ByteArray {
        require(idPattern.matches(id))
        require(path in setOf("downloads","downloads/commit","manifest")||Regex("^chunks/[0-9]{1,2}$").matches(path))
        require(token==null||tokenPattern.matches(token))
        val c=URL("$ORIGIN/api/large-drops/$id/$path").openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects=false;c.useCaches=false;c.connectTimeout=15000;c.readTimeout=30000
            c.requestMethod=method
            c.setRequestProperty("Accept",mime?:"application/json")
            c.setRequestProperty("Cache-Control","no-store")
            if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
            val code=c.responseCode
            if(code !in 200..299)throw NativeTransferChunkRetry.HttpFailure(code)
            if(limit==0)return ByteArray(0)
            if(c.contentType?.substringBefore(';')?.trim()?.lowercase()!=mime)throw IOException("TRANSFER_MIME")
            if(c.contentLengthLong>limit)throw IOException("TRANSFER_LENGTH")
            return c.inputStream.use { input->
                val buf=ByteArray(limit+1);var n=0
                while(n<buf.size){val k=input.read(buf,n,buf.size-n);if(k<0)break;if(k==0)throw IOException("TRANSFER_BODY_READ");n+=k}
                if(n>limit)throw IOException("TRANSFER_LENGTH")
                buf.copyOf(n)
            }
        }finally{c.disconnect()}
    }
    private fun json(id:String,path:String,method:String,token:String?)=
        JSONObject(String(request(id,path,method,token,65536,"application/json"),Charsets.UTF_8))
    fun prepare(link:Link,allowed:()->Boolean,store:NativeTransferCheckpointStore?=null):Prepared {
        var token:String?=null
        try {
            if(!allowed())throw IOException("TRANSFER_CANCELLED")
            if(store!=null&&store.hasAny()){
                val owner=recoveryOwner(link)
                val r=store.load(owner)?:throw IOException("RECEIVE_CHECKPOINT_UNAVAILABLE")
                try{
                    if(!recoveryUsable(r,link,System.currentTimeMillis())||!allowed())throw IOException("RECEIVE_CHECKPOINT_EXPIRED")
                    val packet=store.readPacket(owner,r,13)
                    try{
                        val plain=decrypt(packet,link,"manifest")
                        val m=try{manifest(JSONObject(String(plain,Charsets.UTF_8)))}finally{plain.fill(0)}
                        if(m.size!=r.total||m.count!=r.count||!allowed())throw IOException("RECEIVE_CHECKPOINT_CONTRACT")
                        return Prepared(link,r.token,m,resumed=true)
                    }finally{packet.fill(0)}
                }finally{r.wipe()}
            }
            val lease=json(link.id,"downloads","POST",null)
            token=(lease.opt("lease_token") as? String)?.takeIf{tokenPattern.matches(it)}?:throw IOException("TRANSFER_LEASE")
            if(!allowed())throw IOException("TRANSFER_CANCELLED")
            val packet=request(link.id,"manifest","GET",token,65536,"application/octet-stream")
            try{
                val plain=decrypt(packet,link,"manifest")
                val m=try{manifest(JSONObject(String(plain,Charsets.UTF_8)))}finally{plain.fill(0)}
                if(!allowed())throw IOException("TRANSFER_CANCELLED")
                return Prepared(link,token,m,packet.copyOf())
            }finally{packet.fill(0)}
        }catch(e:Exception){
            if(token!=null)abandon(link.id,token)
            link.key.fill(0)
            throw e
        }
    }
    private fun abandon(id:String,token:String){try{request(id,"downloads","DELETE",token,0,null)}catch(_:Exception){}}
    fun cancel(p:Prepared){p.wipe();if(!p.resumed)abandon(p.link.id,p.token)}
    /** Keep only fully verified ciphertext; persist count confirmation before
     * opening an output stream. An uncertain commit may be checked only with
     * the exact original lease, never with a newly allocated lease. */
    fun saveRecoverable(p:Prepared,store:NativeTransferCheckpointStore,allowed:()->Boolean,
        progress:(Int,Int)->Unit,output:()->OutputStream?,
        confirmCount:(String,String)->Boolean={id,token->json(id,"downloads/commit","POST",token).opt("committed")==true}):Boolean {
        var owner:String?=null
        var started=false
        var sealed=p.resumed
        var record:NativeTransferCheckpointStore.Record?=null
        try{
            if(!allowed())throw IOException("TRANSFER_CANCELLED")
            val slot=recoveryOwner(p.link);owner=slot
            val r=if(p.resumed){
                store.load(slot)?:throw IOException("RECEIVE_CHECKPOINT_UNAVAILABLE")
            }else{
                if(!store.begin(slot,p.manifest.size))throw IOException("RECEIVE_CHECKPOINT_STORAGE")
                started=true
                val hashes=mutableListOf<String>()
                for(i in 0 until p.manifest.count){
                    if(!allowed())throw IOException("TRANSFER_CANCELLED")
                    val expected=minOf(CHUNK.toLong(),p.manifest.size-i.toLong()*CHUNK).toInt()+28
                    val packet=NativeTransferChunkRetry.run(allowed){
                        val bytes=request(p.link.id,"chunks/$i","GET",p.token,expected,"application/octet-stream")
                        if(bytes.size!=expected){bytes.fill(0);throw java.io.EOFException("TRANSFER_TRUNCATED_CHUNK")}
                        bytes
                    }
                    try{
                        verifyChunk(packet,p,i).fill(0)
                        if(!allowed())throw IOException("TRANSFER_CANCELLED")
                        hashes.add(store.writePacket(slot,i,packet))
                    }finally{packet.fill(0)}
                    progress(i+1,p.manifest.count)
                }
                val manifestPacket=p.manifestPacket?:throw IOException("RECEIVE_CHECKPOINT_MANIFEST")
                val next=NativeTransferCheckpointStore.Record(p.link.id,p.token,p.link.key,
                    System.currentTimeMillis()+10*60*1000L,p.manifest.size,hashes,store.writePacket(slot,13,manifestPacket))
                if(!allowed())throw IOException("TRANSFER_CANCELLED")
                store.seal(slot,next);sealed=true;next
            }
            record=r
            val canContinue={allowed()&&System.currentTimeMillis()<r.expires}
            if(!recoveryUsable(r,p.link,System.currentTimeMillis())||r.token!=p.token||
                r.total!=p.manifest.size||r.count!=p.manifest.count)throw IOException("RECEIVE_CHECKPOINT_CONTRACT")
            // Reauthenticate every packet before a count mutation or output.
            for(i in 0 until r.count){
                if(!canContinue())throw IOException("TRANSFER_CANCELLED")
                val packet=store.readPacket(slot,r,i)
                try{verifyChunk(packet,p,i).fill(0)}finally{packet.fill(0)}
            }
            val manifestPacket=store.readPacket(slot,r,13)
            try{
                val plain=decrypt(manifestPacket,p.link,"manifest")
                val current=try{manifest(JSONObject(String(plain,Charsets.UTF_8)))}finally{plain.fill(0)}
                if(current!=p.manifest)throw IOException("RECEIVE_CHECKPOINT_MANIFEST")
            }finally{manifestPacket.fill(0)}
            if(!canContinue())throw IOException("TRANSFER_CANCELLED")
            if(!r.committed){
                // Persist uncertainty BEFORE the POST. The Worker supports
                // idempotent commit confirmation for the same token (5 min).
                store.seal(slot,r.copy(finalizing=true))
                if(!canContinue())throw IOException("TRANSFER_CANCELLED")
                if(!confirmCount(p.link.id,r.token))throw IOException("TRANSFER_COMMIT_UNCONFIRMED")
                store.seal(slot,r.copy(finalizing=true,committed=true))
            }
            if(!canContinue())throw IOException("TRANSFER_CANCELLED_AFTER_COMMIT")
            val out=output()?:throw IOException("TRANSFER_OUTPUT_AFTER_COMMIT")
            writeVerifiedPayload(p.manifest,out,canContinue){i->
                val packet=store.readPacket(slot,r,i)
                try{verifyChunk(packet,p,i)}finally{packet.fill(0)}
            }
            store.clear(slot)
            return true
        }catch(_:Exception){return false}
        finally{
            if(!sealed){
                if(started&&owner!=null)store.clear(owner)
                abandon(p.link.id,p.token)
            }
            record?.wipe();p.wipe()
        }
    }
    /** Stage only ciphertext in app-private cache, authenticate every chunk, then
     * count the download before releasing plaintext to the explicit destination. */
    fun save(p:Prepared,cache:File,allowed:()->Boolean,progress:(Int,Int)->Unit,output:()->OutputStream?):Boolean {
        val dir=File(cache,"orbit-transfer-"+UUID.randomUUID())
        var committed=false
        try {
            if(!allowed()||cache.usableSpace<p.manifest.size+10485760||!dir.mkdir())throw IOException("TRANSFER_STORAGE")
            for(i in 0 until p.manifest.count){
                if(!allowed())throw IOException("TRANSFER_CANCELLED")
                val expected=minOf(CHUNK.toLong(),p.manifest.size-i.toLong()*CHUNK).toInt()+28
                val packet=NativeTransferChunkRetry.run(allowed){
                    val bytes=request(p.link.id,"chunks/$i","GET",p.token,expected,"application/octet-stream")
                    if(bytes.size<expected)throw java.io.EOFException("TRANSFER_TRUNCATED_CHUNK")
                    bytes
                }
                val plain=verifyChunk(packet,p,i);plain.fill(0)
                if(!allowed())throw IOException("TRANSFER_CANCELLED")
                File(dir,i.toString()).writeBytes(packet)
                progress(i+1,p.manifest.count)
            }
            if(!allowed())throw IOException("TRANSFER_CANCELLED")
            val reply=json(p.link.id,"downloads/commit","POST",p.token)
            if(reply.opt("committed")!=true)throw IOException("TRANSFER_COMMIT")
            committed=true
            if(!allowed())throw IOException("TRANSFER_CANCELLED_AFTER_COMMIT")
            val out=output()?:throw IOException("TRANSFER_OUTPUT_AFTER_COMMIT")
            writeVerifiedPayload(p.manifest,out,allowed){ i->
                verifyChunk(File(dir,i.toString()).readBytes(),p,i)
            }
            return true
        }catch(_:Exception){return false}
        finally{dir.deleteRecursively();p.wipe();if(!committed)abandon(p.link.id,p.token)}
    }
}
