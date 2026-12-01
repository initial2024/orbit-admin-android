package de.kango99w.orbitadmin
import org.json.JSONObject
import android.util.Base64

internal data class NativeAttachment(val id:String,val name:String,val size:Int)
internal data class NativeAttachmentList(val retained:Boolean,val omitted:Int,val files:List<NativeAttachment>)
internal object NativeAttachmentPolicy {
 private fun identity(v:JSONObject,mailbox:String,message:String)=v.opt("mailbox_id")==mailbox&&v.opt("id")==message
 private fun meta(v:JSONObject):NativeAttachment? {
    val id=v.opt("id") as? String?:return null
    val name=v.opt("name") as? String?:return null
    val n=v.opt("size_bytes") as? Number?:return null
    val size=n.toInt()
    if(!NativeInboxPolicy.isSafeId(id)||name.isBlank()||name.length>120||name.all{it=='.'}||
       name.any{it.isISOControl()||it=='/'||it=='\\'||Character.getType(it)==Character.FORMAT.toInt()}||
       size !in 1..524288||n.toDouble()!=size.toDouble())return null
    return NativeAttachment(id,name,size)
 }
 fun list(v:JSONObject?,mailbox:String,message:String):NativeAttachmentList? {
    if(v==null||!identity(v,mailbox,message))return null
    val rows=v.optJSONArray("attachments")?:return null
    if(v.opt("state")=="not_retained"&&rows.length()==0)return NativeAttachmentList(false,0,emptyList())
    if(v.opt("state")!="retained"||rows.length()>3)return null
    val o=v.opt("omitted") as? Number?:return null
    val omitted=o.toInt()
    if(omitted<0||o.toDouble()!=omitted.toDouble())return null
    val files=(0 until rows.length()).map{meta(rows.optJSONObject(it)?:return null)?:return null}
    if(files.map{it.id}.distinct().size!=files.size||files.sumOf{it.size}>1048576)return null
    return NativeAttachmentList(true,omitted,files)
 }
 fun payload(v:JSONObject?,mailbox:String,message:String,expected:NativeAttachment):ByteArray? {
    if(v==null||!identity(v,mailbox,message))return null
    val row=v.optJSONObject("attachment")?:return null
    if(meta(row)!=expected)return null
    val raw=row.opt("base64") as? String?:return null
    if(raw.length!=4*((expected.size+2)/3)||!raw.matches(Regex("^[A-Za-z0-9+/]+={0,2}$")))return null
    return try{Base64.decode(raw,Base64.NO_WRAP).takeIf{it.size==expected.size}}catch(_:Exception){null}
 }
}
