package de.kango99w.orbitadmin
import org.json.JSONObject

/** Provider acceptance, not delivery. No message body, BCC or attachment data. */
internal data class PrivateSentReceipt(val id:String,val from:String,val to:String,val subject:String,
 val acceptedAt:Long,val scheduledAt:String,val canceled:Boolean=false) {
    fun valid():Boolean = validId(id) && from in NativePrivateMailClient.SENDERS &&
        to.length in 1..1200 && NativePrivateMailClient.validEmailList(to,true) &&
        subject.length in 1..200 && acceptedAt>0 &&
        (scheduledAt.isEmpty() || (scheduledAt.length<=40 && try{
            java.time.Instant.parse(scheduledAt).toEpochMilli()>0
        }catch(_:Exception){false})) && (!canceled||scheduledAt.isNotEmpty())
    fun json()=JSONObject().put("id",id).put("from",from).put("to",to).put("subject",subject)
        .put("accepted_at",acceptedAt).put("scheduled_at",scheduledAt).put("canceled",canceled)
    companion object {
        fun validId(id:String)=id.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"))
        fun parse(obj:JSONObject):PrivateSentReceipt? {
            val stamp=obj.opt("accepted_at") as? Number?:return null
            val canceled=obj.opt("canceled") as? Boolean?:return null
            if(stamp.toDouble()!=stamp.toLong().toDouble())return null
            return PrivateSentReceipt(obj.opt("id") as? String?:return null,obj.opt("from") as? String?:return null,
                obj.opt("to") as? String?:return null,obj.opt("subject") as? String?:return null,
                stamp.toLong(),obj.opt("scheduled_at") as? String?:return null,canceled).takeIf{it.valid()}
        }
        fun accepted(status:Int,value:JSONObject?,from:String,to:String,subject:String,scheduled:String,now:Long):PrivateSentReceipt? {
            if(status!=200||value?.opt("ok")!=true)return null
            val id=value.opt("id") as? String?:return null
            return PrivateSentReceipt(id,from,to,subject,now,scheduled).takeIf{it.valid()}
        }
        fun merge(rows:List<PrivateSentReceipt>,item:PrivateSentReceipt):List<PrivateSentReceipt> =
            if(rows.any{it.id.equals(item.id,true)})rows else (listOf(item)+rows).take(100)
        fun validRows(rows:List<PrivateSentReceipt>)=rows.size<=100&&rows.all{it.valid()}&&
            rows.map{it.id.lowercase(java.util.Locale.ROOT)}.distinct().size==rows.size
    }
}
