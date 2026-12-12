package de.kango99w.orbitadmin

import org.json.JSONObject

internal object NativeAccountInternalProtocol {
    const val prefix="/api/account/native-device/internal-mail/"
    val reads=setOf("mailboxes","quota","inbox","sent","read","blocks","profile","friends-settings","friends-list")
    val writes=setOf("send","block","unblock","accept","report","profile-save","friends-save","friends-match","friends-request","friends-respond","friends-remove","friends-block")
    val ops=reads+writes
    fun operation(path:String):String?=path.takeIf{it.startsWith(prefix)}?.removePrefix(prefix)?.takeIf{it in ops}
    private val safeId=Regex("^[A-Za-z0-9_-]{1,128}$")
    private val addressPattern=Regex("^[^\\s@]+@[^\\s@]+$")
    val genders=mapOf("undisclosed" to "未公开","female" to "女（自填）","male" to "男（自填）","other" to "其他（自填）")
    val topics=listOf("学习交流","科技数码","日常聊天","语言学习","兴趣分享")
    fun id(value:Any?):String?=(value as? String)?.takeIf{safeId.matches(it)}
    fun address(value:Any?):String?=(value as? String)?.takeIf{it.length<=254&&addressPattern.matches(it)&&it.none{c->c.code<32||c.code==127}}
    fun str(value:Any?,limit:Int):String?=(value as? String)?.takeIf{it.length<=limit}
    fun int(value:Any?,min:Int,max:Int):Int?=(value as? Number)?.toDouble()?.takeIf{it.isFinite()&&it%1==0.0&&it>=min&&it<=max}?.toInt()
    fun time(value:Any?):Long?=(value as? Number)?.toDouble()?.takeIf{it.isFinite()&&it%1==0.0&&it>0&&it<=8.64e15}?.toLong()
    fun envelope(value:JSONObject?):JSONObject?=value?.takeIf{it.opt("kind")=="orbit_account_internal"}
    data class Box(val id:String,val address:String)
    data class Mail(val id:String,val from:String,val to:String,val subject:String,val created:Long,val expires:Long,val body:String?,val intro:String)
    data class Friend(val token:String,val name:String,val bio:String,val gender:String,val topics:Int,val state:String?,val incoming:Boolean?,val address:String?)
    data class Profile(val name:String,val bio:String,val strangers:Boolean,val share:Boolean)
    data class Discovery(val enabled:Boolean,val mailbox:String,val topics:Int,val gender:String)
    data class Moderation(val count:Int,val warning:Boolean,val until:Long,val limit:Int)
    data class Quota(val used:Int,val limit:Int,val minute:Int,val reset:Long,val reports:Int?=null,val senderPolicy:Moderation?=null,val reporterPolicy:Moderation?=null,val reportUsed:Int?=null)
    data class Block(val id:String,val created:Long)
    data class Page(val items:List<Mail>,val cursor:JSONObject?)
    private fun rows(j:JSONObject,limit:Int):List<JSONObject>?{
        val a=j.optJSONArray("items")?:return null
        if(a.length()>limit)return null
        return (0 until a.length()).map{a.optJSONObject(it)?:return null}
    }
    fun boxes(j:JSONObject):List<Box>?{
        if(envelope(j)==null||j.opt("partial")!=false)return null
        val out=rows(j,100)?.map{Box(id(it.opt("id"))?:return null,address(it.opt("address"))?:return null)}?:return null
        return out.takeIf{it.map{b->b.id}.distinct().size==it.size}
    }
    fun quota(j:JSONObject):Quota?{
        if(envelope(j)==null||int(j.opt("daily_limit"),10,10)==null||int(j.opt("minute_limit"),1,1)==null||
            int(j.opt("resend_used"),0,0)==null||int(j.opt("retention_days"),3,3)==null)return null
        val limit=int(j.opt("effective_daily_limit"),0,10)?:return null
        val reports=if(j.has("report_daily_limit"))int(j.opt("report_daily_limit"),0,5)?:return null else null
        val reportUsed=if(j.has("report_daily_used")){
            if(reports==null)return null
            int(j.opt("report_daily_used"),0,5)?:return null
        }else null
        fun policy(key:String,max:Int):Moderation? {
            val p=j.optJSONObject(key)?:return null
            if(int(p.opt("policy_version"),1,1)==null)return null
            val until=if((p.opt("restricted_until") as? Number)?.toDouble()==0.0)0L else time(p.opt("restricted_until"))?:return null
            return Moderation(int(p.opt("confirmed_count"),0,Int.MAX_VALUE)?:return null,
                p.opt("warning") as? Boolean?:return null,until,int(p.opt("daily_limit"),0,max)?:return null)
        }
        val sender=if(j.has("sender_policy"))policy("sender_policy",10)?:return null else null
        val reporter=if(j.has("reporter_policy"))policy("reporter_policy",5)?:return null else null
        if(sender!=null&&sender.limit!=limit||reporter!=null&&reporter.limit!=reports)return null
        return Quota(int(j.opt("daily_used"),0,10)?:return null,limit,
            int(j.opt("minute_used"),0,1)?:return null,time(j.opt("reset_at"))?:return null,reports,sender,reporter,reportUsed)
    }
    fun mail(j:JSONObject,detail:Boolean):Mail?{
        if(envelope(j)==null)return null
        val created=time(j.opt("created_at"))?:return null
        val expiry=time(j.opt("expires_at"))?.takeIf{it>created}?:return null
        val body=if(detail)str(j.opt("text"),5000)?:return null else null
        val intro=j.optJSONObject("sender_intro")?.let{listOf(str(it.opt("nickname"),32)?:return null,str(it.opt("bio"),160)?:return null).filter{v->v.isNotBlank()}.joinToString(" · ")}?:""
        return Mail(id(j.opt("id"))?:return null,address(j.opt("from"))?:return null,address(j.opt("to"))?:return null,
            str(j.opt("subject"),200)?:return null,created,expiry,body,intro)
    }
    fun page(j:JSONObject):Page?{
        if(envelope(j)==null)return null
        val items=rows(j,50)?.map{mail(it,false)?:return null}?:return null
        if(items.map{it.id}.distinct().size!=items.size)return null
        val partial=j.opt("partial") as? Boolean?:return null
        val cursor=if(partial){
            val c=j.optJSONObject("next_cursor")?:return null
            val last=items.lastOrNull()?:return null
            if(id(c.opt("before_id"))!=last.id||time(c.opt("before_created_at"))!=last.created)return null
            JSONObject().put("before_id",last.id).put("before_created_at",last.created)
        }else null
        return Page(items,cursor)
    }
    fun profile(j:JSONObject):Profile?{
        val p=envelope(j)?.optJSONObject("profile")?:return null
        return Profile(str(p.opt("nickname"),32)?:return null,str(p.opt("bio"),160)?:return null,
            p.opt("allow_strangers") as? Boolean?:return null,p.opt("share_intro") as? Boolean?:return null)
    }
    fun discovery(j:JSONObject):Discovery?{
        val s=envelope(j)?.optJSONObject("settings")?:return null
        val enabled=s.opt("enabled") as? Boolean?:return null
        val box=(s.opt("mailbox_id") as? String)?.takeIf{it==""&&!enabled||id(it)!=null}?:return null
        return Discovery(enabled,box,int(s.opt("topics"),0,31)?:return null,(s.opt("gender") as? String)?.takeIf{it in genders}?:return null)
    }
    fun friend(j:JSONObject,listed:Boolean):Friend?{
        val state=if(listed)(j.opt("state") as? String)?.takeIf{it in setOf("pending","accepted")}?:return null else null
        val incoming=if(listed)j.opt("incoming") as? Boolean?:return null else null
        if(state!="accepted"&&j.has("address"))return null
        val addr=if(j.has("address"))address(j.opt("address"))?:return null else null
        return Friend(id(j.opt("token"))?:return null,str(j.opt("nickname"),32)?:return null,str(j.opt("bio"),160)?:return null,
            (j.opt("gender") as? String)?.takeIf{it in genders}?:return null,int(j.opt("topics"),0,31)?:return null,state,incoming,addr)
    }
    fun friends(j:JSONObject):List<Friend>?{
        if(envelope(j)==null)return null
        val list=rows(j,12)?.map{friend(it,true)?:return null}?:return null
        return list.takeIf{it.map{f->f.token}.distinct().size==it.size}
    }
    fun blocks(j:JSONObject):List<Block>?{
        if(envelope(j)==null)return null
        val list=rows(j,200)?.map{Block(id(it.opt("id"))?:return null,time(it.opt("created_at"))?:return null)}?:return null
        return list.takeIf{it.map{b->b.id}.distinct().size==it.size}
    }
    fun reportFeedback(j:JSONObject):String?{
        if(envelope(j)==null)return null
        return when(j.opt("status")){
            "already_reported"->"该邮件已举报，不重复计入。"
            "report_recorded"->when(j.opt("review")){
                "confirmed_bulk_pattern"->"举报已记录；服务器确认重复群发证据。"
                "unconfirmed"->"举报已记录；证据尚不足，不自动处罚。"
                null->"举报已记录；审核结果尚未提供。"
                else->null
            }
            else->null
        }
    }
    fun receipt(op:String,j:JSONObject):Boolean{
        if(envelope(j)==null)return false
        return when(op){
            "send" -> j.opt("status")=="stored_internal"&&id(j.opt("id"))!=null&&
                time(j.opt("created_at"))!=null&&(time(j.opt("expires_at"))?:0)>(time(j.opt("created_at"))?:0)&&j.opt("replayed") is Boolean
            "friends-match" -> j.has("match")&&(j.isNull("match")||j.optJSONObject("match")?.let{friend(it,false)}!=null)
            "friends-save" -> discovery(j)!=null
            "profile-save" -> profile(j)!=null
            "friends-request" -> j.opt("status")=="requested"
            "friends-respond" -> j.opt("status") in setOf("accepted","declined")
            "friends-remove" -> j.opt("status")=="removed"
            "friends-block","block" -> j.opt("status")=="blocked"
            "accept" -> j.opt("status")=="accepted"
            "unblock" -> j.opt("status")=="unblocked"
            "report" -> reportFeedback(j)!=null
            else -> false
        }
    }
}
