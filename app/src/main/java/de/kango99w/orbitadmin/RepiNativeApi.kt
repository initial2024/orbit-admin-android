package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class RepiQuota(val minuteUsed:Int,val minuteLimit:Int,val dayUsed:Int,val dayLimit:Int,val cooldown:Boolean) {
    fun allows(count:Int)=!cooldown&&count in 1..8&&minuteLimit-minuteUsed>=count&&dayLimit-dayUsed>=count
    fun display()="本机服务端保守额度估计：分钟 $minuteUsed/$minuteLimit · 日 $dayUsed/$dayLimit"+if(cooldown)" · 冷却中" else ""
}
internal data class RepiApiUi(val configured:Boolean,val signedIn:Boolean=false,val busy:Boolean=false,val message:String="",val quota:RepiQuota?=null)
internal class RepiApiFailure(val reason:String):Exception(reason)

/** Fixed first-party HTTPS origin, in-memory independent session; no browser cookies, redirects,
 * account endpoints, persisted passwords, automatic retries or trading credentials. */
internal class RepiNativeApi(configuredOrigin:String) {
    val origin=validateOrigin(configuredOrigin)
    private var cookie:String?=null
    private var generation=0L
    @Synchronized fun clear(){generation++;cookie=null}
    @Synchronized fun signedIn()=cookie!=null
    @Synchronized private fun ticket()=generation to cookie
    @Synchronized private fun install(expected:Long,value:String){
        if(generation!=expected)throw RepiApiFailure("SESSION_CANCELLED")
        cookie=value
    }
    @Synchronized private fun reject(expected:Long){if(generation==expected){generation++;cookie=null}}
    private data class Response(val json:JSONObject,val session:String?)
    private fun call(path:String,body:JSONObject?,token:String?,expected:Long):Response{
        require(path in setOf("/auth/password","/auth/logout","/api/quota","/api/research"))
        val endpoint=origin?:throw RepiApiFailure("PRIVATE_ORIGIN_NOT_CONFIGURED")
        val c=URL(endpoint+path).openConnection() as HttpsURLConnection
        try{
            c.instanceFollowRedirects=false;c.connectTimeout=12_000;c.readTimeout=100_000;c.useCaches=false
            c.requestMethod=if(body==null)"GET" else "POST"
            c.setRequestProperty("Accept","application/json")
            c.setRequestProperty("Cache-Control","no-store")
            if(token!=null)c.setRequestProperty("Cookie","__Host-repi_session=$token")
            if(body!=null){
                c.setRequestProperty("Origin",endpoint);c.setRequestProperty("Content-Type","application/json")
                c.doOutput=true
                c.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
            }
            val status=c.responseCode
            if(status==401){reject(expected);throw RepiApiFailure("AUTH_REQUIRED")}
            if(status !in 200..299)throw RepiApiFailure("HTTP_$status")
            if(!c.contentType.orEmpty().substringBefore(';').trim().equals("application/json",true))
                throw RepiApiFailure("UNEXPECTED_CONTENT_TYPE")
            val text=c.inputStream.use{input->
                val out=ByteArrayOutputStream();val buf=ByteArray(8192)
                while(true){val n=input.read(buf);if(n<0)break;if(n==0)continue
                    if(out.size()+n>384*1024)throw RepiApiFailure("RESPONSE_TOO_LARGE")
                    out.write(buf,0,n)
                }
                out.toByteArray().toString(Charsets.UTF_8)
            }
            val session=c.headerFields.entries.filter{it.key?.equals("Set-Cookie",true)==true}
                .flatMap{it.value.orEmpty()}.mapNotNull{h->
                    val parts=h.split(';').map{it.trim()}
                    val first=parts.firstOrNull().orEmpty()
                    val value=first.removePrefix("__Host-repi_session=")
                    if(first.startsWith("__Host-repi_session=")&&value.matches(Regex("[A-Za-z0-9_-]{43}"))&&
                        parts.any{it.equals("Secure",true)}&&parts.any{it.equals("HttpOnly",true)}&&
                        parts.any{it.equals("Path=/",true)}&&parts.none{it.startsWith("Domain=",true)})value else null
                }.singleOrNull()
            return Response(JSONObject(text),session)
        }finally{c.disconnect()}
    }
    fun login(password:String,totp:String){
        require(password.length in 1..1024&&totp.matches(Regex("[0-9]{6}")))
        val (g,_)=ticket()
        val r=call("/auth/password",JSONObject().put("password",password).put("totp",totp),null,g)
        if(!r.json.optBoolean("ok")||r.session==null)throw RepiApiFailure("AUTH_RESPONSE_INVALID")
        install(g,r.session)
    }
    fun quota():RepiQuota {
        val (g,t)=ticket();if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val j=call("/api/quota",null,t,g).json
        if(j.optString("scope")!="LOCAL_ESTIMATE_NOT_PROVIDER_USAGE")throw RepiApiFailure("QUOTA_UNAVAILABLE")
        val m=j.optInt("minute_reserved",-1);val ml=j.optInt("minute_budget",-1)
        val d=j.optInt("day_reserved",-1);val dl=j.optInt("day_budget",-1)
        if(m<0||ml !in 1..100||d<0||dl !in 1..10000||!j.has("cooldown_active"))
            throw RepiApiFailure("QUOTA_UNAVAILABLE")
        return RepiQuota(m,ml,d,dl,j.optBoolean("cooldown_active",true))
    }
    fun research(symbols:List<String>,interval:Int):Pair<RepiReport,RepiQuota>{
        require(symbols.isNotEmpty()&&symbols.size<=8&&symbols.distinct().size==symbols.size&&symbols.all{it in SYMBOLS})
        require(interval in listOf(1,5,15,30,60))
        val (g,t)=ticket();if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val before=quota()
        if(!before.allows(symbols.size))throw RepiApiFailure("QUOTA_LIMIT_OR_COOLDOWN")
        // The service performs the authoritative quota reservation and policy checks.
        val r=call("/api/research",JSONObject().put("source","equity").put("symbols",JSONArray(symbols)).put("interval",interval),t,g)
        val report=RepiNativeParser.parse(r.json.toString())
        // The last read is a local estimate, not another provider request. Do not retry research if it fails.
        val after=runCatching{quota()}.getOrDefault(before)
        return report to after
    }
    fun logout(){
        val (g,t)=ticket()
        clear()
        if(t!=null)call("/auth/logout",JSONObject(),t,g)
    }
    companion object {
        val SYMBOLS=listOf("NVDA","AMD","AVGO","GOOGL","AMZN","MSFT","AAPL","QQQ")
        internal fun validateOrigin(value:String):String? {
            if(value.isBlank())return null
            return runCatching{
                val u=URI(value);val host=u.host?:return null
                require(value=="https://$host"&&u.scheme=="https"&&u.port==-1&&u.userInfo==null&&
                    host.contains('.')&&!host.endsWith(".workers.dev")&&!host.endsWith(".localhost")&&
                    !host.endsWith(".local")&&!host.endsWith(".internal")&&host.last().isLetter()&&
                    host.matches(Regex("[a-z0-9.-]{4,253}")))
                value
            }.getOrNull()
        }
    }
}
