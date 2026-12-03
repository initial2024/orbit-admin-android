package de.kango99w.orbitadmin

import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.io.EOFException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

/** Only for individually idempotent chunks, never create/complete/lease allocation.
 * A caller must reuse the same ciphertext on every upload attempt. */
internal object NativeTransferChunkRetry {
    private val retryStatuses=setOf(408,500,502,503,504)
    internal class HttpFailure(val status:Int):IOException("TRANSFER_HTTP_$status")
    internal fun retryable(error:IOException):Boolean = when(error){
        is HttpFailure->error.status in retryStatuses
        is SocketTimeoutException,is SocketException,is UnknownHostException,is EOFException->true
        else->false
    }
    fun <T> run(allowed:()->Boolean, pause:(Long)->Unit={Thread.sleep(it)}, operation:()->T):T {
        for(attempt in 0..2){
            if(!allowed())throw IOException("TRANSFER_CANCELLED")
            try{return operation()}catch(error:IOException){
                if(attempt==2||!retryable(error)||!allowed())throw error
                // Bounded delays, checking cancellation throughout.
                repeat(if(attempt==0)5 else 10){
                    if(!allowed())throw IOException("TRANSFER_CANCELLED")
                    pause(100L)
                }
            }
        }
        throw IOException("TRANSFER_RETRY_EXHAUSTED")
    }
}

/** Existing browser protocol: bounded streaming, ciphertext-only network, explicit
 * step-up at creation. No background upload, no automatic replay of create. */
internal object NativeLargeDropUploader {
    private const val CHUNK=8388608
    const val MAX=104857600L
    private const val ORIGIN="https://inbox.kango99w.de"
    private val random=SecureRandom()
    private val ids=Regex("^[A-Za-z0-9_-]{20,64}$")
    private fun randomBytes(n:Int)=ByteArray(n).also{random.nextBytes(it)}
    private fun b64(v:ByteArray)=Base64.getUrlEncoder().withoutPadding().encodeToString(v)
    internal fun safeName(raw:String):String=raw.map{if(it.isISOControl()||it=='/'||it=='\\'||Character.getType(it)==Character.FORMAT.toInt()) '_' else it}.joinToString("").trim().take(160).let{if(it.isBlank()||it.all{c->c=='.'})"file.bin" else it}
    internal fun encrypt(plain:ByteArray,id:String,key:ByteArray,label:String,index:Int?=null,count:Int?=null):ByteArray {
        val iv=randomBytes(12)
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))
        c.updateAAD("kango-large-temp-drop:v2:$id:$label:${index?:""}:${count?:""}".toByteArray(Charsets.UTF_8))
        return iv+c.doFinal(plain)
    }
    data class Source(val name:String,val size:Long,val open:()->InputStream?)
    data class Result(val link:String?,val notice:String,val unauthorized:Boolean=false)
    private fun http(id:String,path:String,method:String,token:String,packet:ByteArray?=null,cleanupReceipt:((String)->Unit)?=null):Int {
        require(ids.matches(id)&&token.matches(Regex("^[A-Za-z0-9_-]{43}$")))
        require(path==""||path=="complete"||Regex("^chunks/[0-9]{1,2}$").matches(path))
        val connection=URL("$ORIGIN/api/large-drops/$id"+if(path.isBlank())"" else "/$path").openConnection() as HttpsURLConnection
        return try{
            connection.instanceFollowRedirects=false;connection.useCaches=false
            connection.requestMethod=method;connection.connectTimeout=15000;connection.readTimeout=60000
            connection.setRequestProperty("Authorization","Bearer $token")
            connection.setRequestProperty("Origin",ORIGIN)
            if(packet!=null){
                connection.doOutput=true
                connection.setRequestProperty("Content-Type","application/octet-stream")
                connection.setRequestProperty("X-Large-Drop-Ciphertext-Bytes",packet.size.toString())
                connection.setFixedLengthStreamingMode(packet.size)
                connection.outputStream.use{it.write(packet)}
            }
            val status=connection.responseCode
            if(path=="complete"&&status in 200..299){
                val data=connection.inputStream.use{ input->
                    val buffer=ByteArray(8193);var n=0
                    while(n<buffer.size){val k=input.read(buffer,n,buffer.size-n);if(k<0)break;if(k==0)throw IOException("TRANSFER_COMPLETE_RESPONSE");n+=k}
                    buffer.copyOf(n)
                }
                if(data.size>8192)throw IOException("TRANSFER_COMPLETE_RESPONSE")
                val v=JSONObject(String(data,Charsets.UTF_8))
                if(v.opt("id")!=id||v.opt("status")!="ready")throw IOException("TRANSFER_COMPLETE_RESPONSE")
            }
            if(method=="DELETE"&&cleanupReceipt!=null){
                val data=try{
                    val stream=if(status in 200..299)connection.inputStream else connection.errorStream
                    stream?.use{input->
                        val buffer=ByteArray(8193);var n=0
                        while(n<buffer.size){val k=input.read(buffer,n,buffer.size-n);if(k<0)break;if(k==0)throw IOException("TRANSFER_DELETE_RESPONSE");n+=k}
                        if(n>8192)null else JSONObject(String(buffer,0,n,Charsets.UTF_8))
                    }
                }catch(_:Exception){null}
                cleanupReceipt(NativeTransferMutationReceipt.cleanup(status,data))
            }
            status
        }finally{connection.disconnect()}
    }
    internal fun uploadedIndexes(v:JSONObject,expires:Long,count:Int):Set<Int>{
        if(v.opt("status")!="uploading"||(v.opt("expires_at") as? Number)?.toDouble()!=expires.toDouble()||
            (v.opt("chunk_count") as? Number)?.toDouble()!=count.toDouble())throw IOException("CHECKPOINT_SERVER_CONTRACT")
        val a=v.optJSONArray("uploaded")?:throw IOException("CHECKPOINT_SERVER_CONTRACT")
        if(a.length()>count)throw IOException("CHECKPOINT_SERVER_CONTRACT")
        val seen=mutableSetOf<Int>()
        for(i in 0 until a.length()){
            val number=a.opt(i) as? Number?:throw IOException("CHECKPOINT_SERVER_CONTRACT")
            val index=number.toInt()
            if(number.toDouble()!=index.toDouble()||index !in 0 until count||!seen.add(index))throw IOException("CHECKPOINT_SERVER_CONTRACT")
        }
        return seen
    }
    private fun queryUploaded(r:NativeTransferCheckpointStore.Record):Set<Int>{
        val connection=URL("$ORIGIN/api/large-drops/"+r.id+"/upload-status").openConnection() as HttpsURLConnection
        return try{
            connection.instanceFollowRedirects=false;connection.useCaches=false;connection.requestMethod="GET"
            connection.connectTimeout=15000;connection.readTimeout=15000
            connection.setRequestProperty("Authorization","Bearer "+r.token)
            connection.setRequestProperty("Origin",ORIGIN)
            val status=connection.responseCode
            if(status!=200)throw NativeTransferChunkRetry.HttpFailure(status)
            val raw=connection.inputStream.use{input->
                val b=ByteArray(8193);var n=0
                while(n<b.size){val got=input.read(b,n,b.size-n);if(got<0)break;if(got==0)throw IOException("CHECKPOINT_SERVER_CONTRACT");n+=got}
                if(n>8192)throw IOException("CHECKPOINT_SERVER_CONTRACT")
                b.copyOf(n)
            }
            try{uploadedIndexes(JSONObject(String(raw,Charsets.UTF_8)),r.expires,r.count)}finally{raw.fill(0)}
        }finally{connection.disconnect()}
    }
    private fun finishCheckpoint(store:NativeTransferCheckpointStore,owner:String,r:NativeTransferCheckpointStore.Record,
        allowed:()->Boolean,progress:(Int,Int)->Unit):Result{
        if(r.finalizing)return Result(null,"上次最终提交结果未确认；不会自动重放。请先核对账号文件空间。")
        val canContinue={allowed()&&System.currentTimeMillis()<r.expires}
        if(!canContinue())return Result(null,"传输已过期或授权已失效；请核对文件空间并清理本机暂存。")
        var finalizing=false
        try{
            for(i in 0 until r.count){if(!canContinue())throw IOException("CANCELLED");store.readPacket(owner,r,i).fill(0)}
            store.readPacket(owner,r,13).fill(0)
            val uploaded=NativeTransferChunkRetry.run(canContinue){queryUploaded(r)}
            var done=uploaded.size
            progress(done,r.count)
            for(i in 0 until r.count){
                if(i in uploaded)continue
                if(!canContinue())throw IOException("CANCELLED")
                val packet=store.readPacket(owner,r,i)
                try{
                    NativeTransferChunkRetry.run(canContinue){
                        val status=http(r.id,"chunks/$i","POST",r.token,packet)
                        if(status !in 200..299)throw NativeTransferChunkRetry.HttpFailure(status)
                    }
                }finally{packet.fill(0)}
                progress(++done,r.count)
            }
            val manifest=store.readPacket(owner,r,13)
            try{
                if(!canContinue())throw IOException("CANCELLED")
                store.seal(owner,r.copy(finalizing=true));finalizing=true
                if(http(r.id,"complete","POST",r.token,manifest) !in 200..299)throw IOException("COMPLETE_FAILED")
            }finally{manifest.fill(0)}
            // Keep only the sealed finalizing record after confirmed readiness.
            // A crash between acknowledgment and UI delivery must not lose the key.
            store.compactReadyUpload(owner,r.copy(finalizing=true))
            if(!allowed())return Result(null,"传输已完成，但授权已切换；重新核验后可恢复链接。")
            return Result(shareLink(r),"上传已确认就绪。请保存分享链接，再清理本机暂存以开始新上传。")
        }catch(_:Exception){
            return Result(null,if(finalizing)"最终提交结果未确认；不会自动重试或删除，请核对账号文件空间。"
                else "上传暂停，已保留加密暂存；重新授权后可主动继续，不重新创建传输。")
        }
    }
    private fun shareLink(r:NativeTransferCheckpointStore.Record)=
        "$ORIGIN/?large-drop="+r.id+"#v=2&k="+b64(r.key)
    internal enum class RecoveryAction { RESUME, RECOVER_LINK, WAIT, DENY }
    internal fun recoveryAction(r:NativeTransferCheckpointStore.Record,owned:OwnedTransfer?,now:Long):RecoveryAction {
        if(owned==null||r.expires<=now||owned.id!=r.id||owned.size!=r.total||
            owned.expires!=r.expires||owned.chunks!=r.count)return RecoveryAction.DENY
        return when(owned.status){
            "uploading"->if(r.finalizing)RecoveryAction.WAIT else RecoveryAction.RESUME
            "ready"->if(r.finalizing&&owned.uploaded==r.count&&owned.downloads>0)RecoveryAction.RECOVER_LINK else RecoveryAction.DENY
            else->RecoveryAction.DENY
        }
    }
    fun resume(store:NativeTransferCheckpointStore,owner:String,verifyOwner:(NativeTransferCheckpointStore.Record)->OwnedTransfer?,
        allowed:()->Boolean,progress:(Int,Int)->Unit):Result{
        if(!allowed())return Result(null,"设备授权已失效。")
        val r=store.load(owner)?:return Result(null,"没有完整可恢复的暂存，或暂存无法解密。可主动清理本机暂存。")
        try{
            if(!allowed())return Result(null,"设备授权已失效。")
            val owned=verifyOwner(r)
            if(!allowed())return Result(null,"设备授权已失效。")
            return when(recoveryAction(r,owned,System.currentTimeMillis())){
                RecoveryAction.RESUME->finishCheckpoint(store,owner,r,allowed,progress)
                RecoveryAction.RECOVER_LINK->{
                    // The authenticated ready state is authoritative. No POST,
                    // lease creation, quota allocation or automatic deletion.
                    if(!allowed())Result(null,"设备授权已失效。")
                    else {
                        store.compactReadyUpload(owner,r)
                        if(!allowed())Result(null,"设备授权已失效。")
                        else Result(shareLink(r),"服务器已确认上传就绪，已恢复原分享链接；请保存后清理暂存。")
                    }
                }
                RecoveryAction.WAIT->Result(null,"服务器尚未确认完成；不会重放最终提交。请稍后主动核验。")
                RecoveryAction.DENY->Result(null,"服务端未确认有效文件归属或已无下载次数；未发送任何分片。")
            }
        }catch(_:Exception){return Result(null,"暂存核验未完成；未重新创建传输。")}
        finally{r.wipe()}
    }
    internal fun total(files:List<Source>):Long? {
        if(files.isEmpty()||files.size>10||files.any{it.size !in 1..MAX})return null
        return files.sumOf{it.size}.takeIf{it in 1..MAX}
    }
    fun upload(files:List<Source>,ttl:Int,downloads:Int,password:String,totp:String,
        create:(JSONObject)->NativeDeviceClient.Response,allowed:()->Boolean,progress:(Int,Int)->Unit,
        store:NativeTransferCheckpointStore,owner:String):Result {
        val total=total(files)?:return Result(null,"请选择大小已知且合计不超过100 MiB的文件。")
        if(ttl !in listOf(5,10,20,30,60)||downloads !in 1..10||!allowed())return Result(null,"传输参数无效或已取消。")
        if(!try{store.begin(owner,total)}catch(_:Exception){false})return Result(null,"本机暂存已存在或空间不足；未创建新传输。请先继续或清理暂存。")
        val key=randomBytes(32);val token=b64(randomBytes(32));val count=((total+CHUNK-1)/CHUNK).toInt()
        var id:String?=null;var sealed=false
        var input:InputStream?=null
        var fileIndex=0;var left=files.first().size
        try{
            val payload=JSONObject().put("ttl_minutes",ttl).put("plain_bytes",total).put("chunk_size",CHUNK)
                .put("chunk_count",count).put("max_downloads",downloads).put("upload_token",token)
                .put("current_password",password).put("totp_code",totp)
            val res=try{create(payload)}finally{payload.remove("current_password");payload.remove("totp_code")}
            if(res.status!=201)return Result(null,when(res.status){401->"设备授权失效，请重新核验。";403->"身份复核失败，未开始上传。";429->"额度或限流阻断，请稍后查看额度。";else->"服务端未确认创建，未自动重试。"},res.status==401)
            val v=res.value?:throw IOException("TRANSFER_CREATE_RESPONSE")
            id=(v.opt("id") as? String)?.takeIf{ids.matches(it)}?:throw IOException("TRANSFER_CREATE_RESPONSE")
            val transferId=id
            val expires=(v.opt("expires_at") as? Number)?.toLong()?:throw IOException("TRANSFER_CREATE_RESPONSE")
            if((v.opt("chunk_count") as? Number)?.toDouble()!=count.toDouble()||(v.opt("chunk_size") as? Number)?.toDouble()!=CHUNK.toDouble()||
                expires<=System.currentTimeMillis())throw IOException("TRANSFER_CREATE_RESPONSE")
            val canContinue={allowed()&&System.currentTimeMillis()<expires}
            val hashes=JSONArray()
            val cipherHashes=mutableListOf<String>()
            for(index in 0 until count){
                if(!canContinue())throw IOException("CANCELLED_OR_EXPIRED")
                val size=minOf(CHUNK.toLong(),total-index.toLong()*CHUNK).toInt()
                val plain=ByteArray(size)
                try{
                    var offset=0
                    while(offset<size){
                        if(!canContinue())throw IOException("CANCELLED_OR_EXPIRED")
                        if(input==null)input=files[fileIndex].open()?:throw IOException("FILE_OPEN")
                        val stream=input?:throw IOException("FILE_OPEN")
                        val read=stream.read(plain,offset,minOf(left, (size-offset).toLong(),8192L).toInt())
                        if(read<=0)throw IOException("FILE_CHANGED")
                        offset+=read;left-=read
                        if(left==0L){
                            if(!canContinue())throw IOException("CANCELLED_OR_EXPIRED")
                            if(stream.read()!=-1)throw IOException("FILE_CHANGED")
                            stream.close();input=null;fileIndex++
                            if(fileIndex<files.size)left=files[fileIndex].size
                        }
                    }
                    hashes.put(b64(MessageDigest.getInstance("SHA-256").digest(plain)))
                    val packet=encrypt(plain,transferId,key,"chunk",index,count)
                    try{
                        if(!canContinue())throw IOException("CANCELLED_OR_EXPIRED")
                        cipherHashes.add(store.writePacket(owner,index,packet))
                    }finally{packet.fill(0)}
                }finally{plain.fill(0)}
            }
            if(fileIndex!=files.size||!canContinue())throw IOException("FILE_CHANGED_OR_CANCELLED")
            val entries=JSONArray()
            files.forEach{entries.put(JSONObject().put("name",safeName(it.name)).put("mime","application/octet-stream").put("size",it.size))}
            val manifest=JSONObject().put("v",if(files.size==1)2 else 3).put("size",total).put("chunk_size",CHUNK)
                .put("chunk_count",count).put("chunk_plain_sha256",hashes)
            if(files.size==1)manifest.put("name",safeName(files.first().name)).put("mime","application/octet-stream")
            else manifest.put("files",entries)
            val bytes=manifest.toString().toByteArray(Charsets.UTF_8)
            val packet=try{encrypt(bytes,transferId,key,"manifest")}finally{bytes.fill(0)}
            val record=try{
                if(!canContinue())throw IOException("CANCELLED_OR_EXPIRED")
                NativeTransferCheckpointStore.Record(transferId,token,key,expires,total,cipherHashes.toList(),store.writePacket(owner,13,packet))
            }finally{packet.fill(0)}
            if(!canContinue())throw IOException("CANCELLED_OR_EXPIRED")
            store.seal(owner,record);sealed=true
            return finishCheckpoint(store,owner,record,allowed,progress)
        }catch(_:Exception){
            var cleanup="服务器创建结果未确认或尚未取得传输编号，请刷新账号文件空间。"
            if(!sealed)id?.let{
                cleanup="服务器清理结果未确认；请刷新账号文件空间，勿重复创建。"
                try{http(it,"","DELETE",token,cleanupReceipt={receipt->cleanup=receipt})}catch(_:Exception){}
            }
            return Result(null,if(sealed)"加密暂存已保存，可主动继续。" else "暂存未完成。"+cleanup)
        }finally{try{input?.close()}catch(_:Exception){};key.fill(0);if(!sealed)store.clear(owner)}
    }
}
