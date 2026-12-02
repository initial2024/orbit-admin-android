package de.kango99w.orbitadmin
import org.json.JSONObject

internal data class TransferQuota(val sharedRemaining:Long,val activeRemaining:Long,val accountRemaining:Long?,val fileLimit:Long?,val checked:Long)
internal data class OwnedTransfer(val id:String,val created:Long,val expires:Long,val status:String,val size:Long,val uploaded:Int,val chunks:Int,val downloads:Int)
internal object NativeTransferReadPolicy {
 private fun integer(v:Any?,max:Long=Long.MAX_VALUE):Long? {
    val n=v as? Number?:return null
    val x=n.toLong()
    return x.takeIf{it in 0..max&&n.toDouble()==it.toDouble()}
 }
 fun quota(v:JSONObject?,now:Long=System.currentTimeMillis()):TransferQuota? {
    if(v==null||!v.has("product"))return null
    val checked=integer(v.opt("checked_at"))?:return null
    if(checked<=0||checked>now+120000||now-checked>600000)return null
    fun remaining(obj:JSONObject?):Long? {
        if(obj==null)return null
        val limit=integer(obj.opt("limit_bytes"))?:return null
        val used=integer(obj.opt("used_bytes"))?:return null
        val left=integer(obj.opt("remaining_bytes"))?:return null
        return left.takeIf{it==maxOf(0L,limit-used)}
    }
    val shared=remaining(v)?:return null
    val active=remaining(v.optJSONObject("active_storage"))?:return null
    if(v.isNull("product"))return TransferQuota(shared,active,null,null,checked)
    val product=v.optJSONObject("product")?:return null
    val limit=integer(product.opt("quota_limit_bytes"))?:return null
    val used=integer(product.opt("quota_used_bytes"))?:return null
    val left=integer(product.opt("quota_remaining_bytes"))?:return null
    if(left!=maxOf(0L,limit-used))return null
    val file=integer(product.opt("file_limit_bytes"),524288000)?:return null
    if(file==0L)return null
    return TransferQuota(shared,active,left,file,checked)
 }
 fun owned(v:JSONObject?,now:Long=System.currentTimeMillis()):List<OwnedTransfer>? {
    val rows=v?.optJSONArray("items")?:return null
    if(rows.length()>50)return null
    val result=(0 until rows.length()).map{
        val r=rows.optJSONObject(it)?:return null
        val id=r.opt("id") as? String?:return null
        if(!Regex("^[A-Za-z0-9_-]{20,64}$").matches(id))return null
        val created=integer(r.opt("created_at"))?:return null
        val expires=integer(r.opt("expires_at"))?:return null
        val status=r.opt("status") as? String?:return null
        if(created<=0||created>now+120000||expires<=created||status !in setOf("ready","uploading"))return null
        val size=integer(r.opt("plain_bytes"),524288000)?:return null
        val chunks=integer(r.opt("chunk_count"),64)?.toInt()?:return null
        val uploaded=integer(r.opt("uploaded_chunks"),64)?.toInt()?:return null
        val downloads=integer(r.opt("downloads_remaining"),10)?.toInt()?:return null
        if(size==0L||chunks==0||uploaded>chunks||(status=="ready"&&uploaded!=chunks))return null
        OwnedTransfer(id,created,expires,status,size,uploaded,chunks,downloads)
    }
    if(result.map{it.id}.distinct().size!=result.size)return null
    return result.filter{it.expires>now}
 }
}
