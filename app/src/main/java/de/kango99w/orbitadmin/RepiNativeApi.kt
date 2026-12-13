package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.CookieJar
import java.util.concurrent.TimeUnit

internal data class RepiQuota(val minuteUsed:Int,val minuteLimit:Int,val dayUsed:Int,val dayLimit:Int,val cooldown:Boolean) {
    fun allows(count:Int)=!cooldown&&count in 1..8&&minuteLimit-minuteUsed>=count&&dayLimit-dayUsed>=count
    fun display()="本机服务端保守额度估计：分钟 $minuteUsed/$minuteLimit · 日 $dayUsed/$dayLimit"+if(cooldown)" · 冷却中" else ""
}
internal data class RepiApiUi(val configured:Boolean,val signedIn:Boolean=false,val busy:Boolean=false,val message:String="",val quota:RepiQuota?=null,val job:RepiCpuJob?=null,val jobHistory:List<RepiCpuJobSummary>?=null,val dataset:RepiDatasetReceipt?=null,val automation:RepiAutoStatus?=null,val campaign:RepiCampaign?=null,val historyBudget:RepiHistoryBudget?=null,val offlineStatus:RepiOfflineResearchStatus?=null,val offlineCheckedAt:Long?=null,val offlineError:String?=null,val costStress:RepiStressStatus?=null,val campaignCheckedAt:Long?=null,val campaignError:String?=null,val bybitReceipt:BybitResearchSnapshot?=null,val bybitSyncFailed:Boolean=false,val forward:BybitForward?=null,val forwardFailed:Boolean=false)
internal data class RepiOfflineSync(val research:RepiOfflineResearchStatus,val bybit:BybitResearchSnapshot?,val invalid:Boolean,val forward:BybitForward?=null,val forwardInvalid:Boolean=false)

internal fun RepiApiUi.withBybitRead(value:BybitResearchSnapshot?,failed:Boolean):RepiApiUi {
    if(!signedIn)return copy(bybitReceipt=null,bybitSyncFailed=false)
    val old=bybitReceipt
    if(failed)return copy(bybitSyncFailed=true)
    // No extension on older hosts. Never infer a signed result from an import.
    if(value==null)return copy(bybitReceipt=null,bybitSyncFailed=false)
    if(old!=null && (value.observed<old.observed || value.cutoffMs<old.cutoffMs ||
        value.saved<old.saved || value.attempted<old.attempted || value.skipped<old.skipped ||
        value.reserved<old.reserved || (value.observed==old.observed && value!=old) ||
        (old.campaign=="BLOCKED" && value.campaign!="BLOCKED")))return copy(bybitSyncFailed=true)
    return copy(bybitReceipt=value,bybitSyncFailed=false)
}

internal fun RepiApiUi.withOfflineRead(value:RepiOfflineResearchStatus?,reason:String,signed:Boolean,now:Long):RepiApiUi{
    if(!signed)return RepiApiUi(configured,message="会话已失效，请重新认证")
    val accepted=value!=null&&(offlineStatus==null||value.observed>=offlineStatus.observed)
    val failure=if(value!=null)"STALE_RESPONSE" else reason
    return if(accepted)copy(busy=false,offlineStatus=value,offlineCheckedAt=now,offlineError=null,costStress=costStress?.takeIf{value!=null&&it.matches(value)},message="已读取离线研究回执")
    else copy(busy=false,offlineError=failure,message=if(failure=="HTTP_404")"主机尚未提供成果接口或快照" else "成果读取失败：$failure")
}
/** Keep a verified historical receipt on transient failure; never retain it across sessions. */
internal fun RepiApiUi.withCampaignRead(value:RepiCampaign?,reason:String,signed:Boolean,now:Long):RepiApiUi{
    if(!signed)return RepiApiUi(configured,message="会话已失效，请重新认证")
    val accepted=value!=null&&(campaign==null||value.observed>=campaign.observed)
    val failure=if(value!=null)"STALE_RESPONSE" else reason.takeIf{it.matches(Regex("[A-Z0-9_]{1,64}"))}?:"NETWORK_OR_RESPONSE_ERROR"
    return if(accepted)copy(busy=false,campaign=value,campaignCheckedAt=now,campaignError=null,message="已读取长期研究回执")
        else copy(busy=false,campaignError=failure,campaignCheckedAt=now,message="长期研究回执未确认：$failure")
}
internal class RepiApiFailure(val reason:String):Exception(reason)

/** A failed password step-up is not proof that the previously issued session was revoked. */
internal fun repiUnauthorizedReason(path:String,recent:Boolean):String = when {
    path=="/auth/password" -> "REPI_LOGIN_REJECTED"
    path.startsWith("/auth/android-passkey/") -> "REPI_PASSKEY_REJECTED"
    path.startsWith("/auth/native/") -> "REPI_NATIVE_TRUST_REJECTED"
    recent -> "RECENT_OWNER_VERIFICATION_REQUIRED"
    else -> "AUTH_REQUIRED"
}

/** Fixed first-party HTTPS origin, in-memory independent session; no browser cookies, redirects,
 * account endpoints, persisted passwords, automatic retries or trading credentials. */
internal class RepiNativeApi(configuredOrigin:String) {
    val origin=validateOrigin(configuredOrigin)
    private var cookie:String?=null
    private var generation=0L
    private val activeCalls=mutableSetOf<Call>()
    @Synchronized fun epoch()=generation
    @Synchronized fun clear(){generation++;cookie=null;activeCalls.forEach{it.cancel()}}
    @Synchronized fun cancelPending(){generation++;activeCalls.forEach{it.cancel()}}
    @Synchronized fun signedIn()=cookie!=null
    @Synchronized private fun ticket(expected:Long):Pair<Long,String?>{
        if(generation!=expected)throw RepiApiFailure("SESSION_CANCELLED")
        return generation to cookie
    }
    @Synchronized private fun register(expected:Long,call:Call){
        ticket(expected)
        activeCalls.add(call)
    }
    @Synchronized private fun install(expected:Long,value:String){
        if(generation!=expected)throw RepiApiFailure("SESSION_CANCELLED")
        cookie=value
    }
    @Synchronized private fun reject(expected:Long){if(generation==expected){generation++;cookie=null}}
    private data class Response(val json:JSONObject,val session:String?,val ceremony:String?)
    private fun call(path:String,body:JSONObject?,token:String?,expected:Long,raw:ByteArray?=null,ceremony:String?=null):Response{
        require(ceremony==null||(path=="/auth/android-passkey/login/verify"&&token==null&&ceremony.matches(Regex("[A-Za-z0-9_-]{43}"))))
        require(raw==null||(body==null&&path=="/api/cpu-datasets"&&raw.size in 1..384*1024))
        require(path in setOf("/auth/password","/auth/logout","/auth/android-passkey/capabilities","/auth/android-passkey/login/options","/auth/android-passkey/login/verify","/auth/android-passkey/register/options","/auth/android-passkey/register/verify","/auth/native/enroll/options","/auth/native/enroll/verify","/auth/native/login/options","/auth/native/login/verify","/auth/native/revoke","/api/quota","/api/research","/api/sec","/api/cpu-results","/api/cpu-jobs","/api/cpu-jobs/cancel","/api/cpu-jobs/history","/api/cpu-jobs/read","/api/cpu-datasets","/api/cpu-auto","/api/research/campaign","/api/research/history-budget","/api/research/offline-status","/api/research/cost-stress"))
        ticket(expected)
        val endpoint=origin?:throw RepiApiFailure("PRIVATE_ORIGIN_NOT_CONFIGURED")
        val req=Request.Builder().url(endpoint+path).header("Accept","application/json")
            .header("Cache-Control","no-store")
        if(token!=null && path=="/api/research/offline-status")req.header("X-Repi-Results","bybit-v1").header("X-Repi-Forward","paired-v1")
        if(token!=null)req.header("Cookie","__Host-repi_session=$token")
        if(ceremony!=null)req.header("Cookie","__Host-repi_ceremony=$ceremony")
        if(raw!=null)req.header("Origin",endpoint).post(raw.toRequestBody("application/json".toMediaType()))
        else if(body!=null)req.header("Origin",endpoint).post(body.toString().toRequestBody("application/json".toMediaType()))
        else req.get()
        val networkCall=client.newCall(req.build())
        register(expected,networkCall)
        try{networkCall.execute().use{r->
            val status=r.code
            if(status==401){
                val recent=if(token!=null && r.header("Content-Type").orEmpty().substringBefore(';').trim().equals("application/json",true)){
                    runCatching{
                        val bytes=ByteArray(1025)
                        val input=r.body?.byteStream()?:return@runCatching false
                        var size=0
                        while(size<bytes.size){val n=input.read(bytes,size,bytes.size-size);if(n<0)break;if(n==0)continue;size+=n}
                        size in 1..1024 && JSONObject(String(bytes,0,size,Charsets.UTF_8)).optString("error")=="RECENT_OWNER_VERIFICATION_REQUIRED"
                    }.getOrDefault(false)
                }else false
                ticket(expected)
                val reason=repiUnauthorizedReason(path,recent)
                if(reason=="AUTH_REQUIRED")reject(expected)
                throw RepiApiFailure(reason)
            }
            if(status !in 200..299)throw RepiApiFailure("HTTP_$status")
            if(!r.header("Content-Type").orEmpty().substringBefore(';').trim().equals("application/json",true))
                throw RepiApiFailure("UNEXPECTED_CONTENT_TYPE")
            val text=(r.body?:throw RepiApiFailure("EMPTY_RESPONSE")).byteStream().use{input->
                val out=ByteArrayOutputStream();val buf=ByteArray(8192)
                while(true){val n=input.read(buf);if(n<0)break;if(n==0)continue
                    if(out.size()+n>384*1024)throw RepiApiFailure("RESPONSE_TOO_LARGE")
                    out.write(buf,0,n)
                }
                out.toByteArray().toString(Charsets.UTF_8)
            }
            fun cookieValue(name:String)=r.headers("Set-Cookie").mapNotNull{h->
                val parts=h.split(';').map{it.trim()}
                val first=parts.firstOrNull().orEmpty()
                val value=first.removePrefix("$name=")
                if(first.startsWith("$name=")&&value.matches(Regex("[A-Za-z0-9_-]{43}"))&&
                    parts.any{it.equals("Secure",true)}&&parts.any{it.equals("HttpOnly",true)}&&
                    parts.any{it.equals("Path=/",true)}&&parts.any{it.equals("SameSite=Strict",true)}&&
                    parts.none{it.startsWith("Domain=",true)})value else null
            }.singleOrNull()
            ticket(expected)
            return Response(JSONObject(text),cookieValue("__Host-repi_session"),cookieValue("__Host-repi_ceremony"))
        }}finally{synchronized(this){activeCalls.remove(networkCall)}}
    }
    private val client=OkHttpClient.Builder().cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(12,TimeUnit.SECONDS).readTimeout(100,TimeUnit.SECONDS)
        .callTimeout(115,TimeUnit.SECONDS).build()

    fun login(password:String,totp:String,expected:Long=epoch()){
        require(password.length in 1..1024&&totp.matches(Regex("[0-9]{6}")))
        val (g,existing)=ticket(expected)
        val r=call("/auth/password",JSONObject().put("password",password).put("totp",totp),existing,g)
        if(!r.json.optBoolean("ok")||r.session==null)throw RepiApiFailure("AUTH_RESPONSE_INVALID")
        install(g,r.session)
    }
    data class PasskeyRequest(val challenge:NativeAdminPasskeyGateway.Challenge,val ceremony:String?,val registration:Boolean,val epoch:Long)
    fun passkeyOptions(registration:Boolean,installedCert:(JSONObject)->Boolean,expected:Long=epoch()):PasskeyRequest{
        val (g,t)=ticket(expected)
        require(registration==(t!=null))
        val cap=call("/auth/android-passkey/capabilities",null,null,g).json
        if(cap.opt("enabled")!=true||cap.optString("protocol")!="webauthn-v1"||cap.optString("rp_id")!="repi.kango99w.de"||cap.optString("android_package")!="de.kango99w.orbitadmin"||cap.optString("release_cert_sha256")!="6e3e5b0837be9708238fec5b20bd80cf51a2aa63b244f1946257401f3aee0491"||!installedCert(cap))
            throw RepiApiFailure("PASSKEY_CAPABILITY_UNCONFIRMED")
        val path=if(registration)"register" else "login"
        val response=call("/auth/android-passkey/$path/options",JSONObject(),t,g)
        val j=response.json;val id=j.getString("challenge_id");val options=j.getJSONObject("options")
        require(id.matches(Regex("[A-Za-z0-9_-]{43}"))&&options.getString("challenge").matches(Regex("[A-Za-z0-9_-]{22,2048}")))
        if(registration){
            require(options.getJSONObject("rp").getString("id")=="repi.kango99w.de")
            val selection=options.getJSONObject("authenticatorSelection")
            require(selection.getString("userVerification")=="required"&&selection.getString("residentKey")=="required")
        }else{
            require(options.getString("rpId")=="repi.kango99w.de"&&options.getString("userVerification")=="required"&&response.ceremony!=null&&!options.has("rp")&&!options.has("user"))
        }
        return PasskeyRequest(NativeAdminPasskeyGateway.Challenge(id,options.toString()),response.ceremony,registration,g)
    }
    fun passkeyVerify(request:PasskeyRequest,proof:JSONObject){
        val (g,t)=ticket(request.epoch)
        require(request.registration==(t!=null)&&proof.getString("request_id")==request.challenge.id)
        val path=if(request.registration)"register" else "login"
        val response=call("/auth/android-passkey/$path/verify",JSONObject().put("challenge_id",request.challenge.id).put("credential",proof.getJSONObject("credential")),t,g,ceremony=if(request.registration)null else request.ceremony)
        if(response.json.opt("ok")!=true)throw RepiApiFailure("PASSKEY_UNCONFIRMED")
        if(!request.registration)install(g,response.session?:throw RepiApiFailure("AUTH_RESPONSE_INVALID"))
    }
    fun enrollTrust(store:RepiTrustedDeviceStore,expected:Long=epoch()):Long {
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        if(store.current()!=null)throw RepiApiFailure("TRUST_ALREADY_REGISTERED")
        val opts=call("/auth/native/enroll/options",JSONObject(),t,g).json
        val challenge=RepiTrustChallenge.parse(opts,requireNotNull(origin),"enroll",null)
        val key=store.prepare()
        try {
            val r=call("/auth/native/enroll/verify",JSONObject().put("challenge_id",challenge.id)
                .put("public_key",key.publicKey).put("signature",store.sign(key.alias,challenge.payload))
                .put("label","Orbit REPI Android"),t,g).json
            val id=r.opt("id") as? String?:throw RepiApiFailure("TRUST_RECEIPT_INVALID")
            val expiry=(r.opt("expires") as? Number)?.toLong()?:throw RepiApiFailure("TRUST_RECEIPT_INVALID")
            synchronized(this){
                ticket(g)
                if(r.opt("ok")!=true||!store.save(key.alias,id,expiry))throw RepiApiFailure("TRUST_RECEIPT_INVALID")
            }
            return expiry
        }catch(e:Exception){store.discard(key.alias);throw e}
    }
    fun loginTrusted(store:RepiTrustedDeviceStore,expected:Long=epoch()){
        val (g,existing)=ticket(expected)
        if(existing!=null)throw RepiApiFailure("ALREADY_SIGNED_IN")
        val device=store.current()?:throw RepiApiFailure("TRUST_NOT_REGISTERED")
        val opts=call("/auth/native/login/options",JSONObject().put("device_id",device.id),null,g).json
        val ch=RepiTrustChallenge.parse(opts,requireNotNull(origin),"login",device.id)
        val r=call("/auth/native/login/verify",JSONObject().put("device_id",device.id)
            .put("challenge_id",ch.id).put("signature",store.sign(device.alias,ch.payload)),null,g)
        if(r.json.opt("ok")!=true||r.session==null)throw RepiApiFailure("AUTH_RESPONSE_INVALID")
        install(g,r.session)
    }
    fun revokeTrust(store:RepiTrustedDeviceStore,expected:Long=epoch()){
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val device=store.current()?:throw RepiApiFailure("TRUST_NOT_REGISTERED")
        val r=call("/auth/native/revoke",JSONObject().put("device_id",device.id),t,g)
        if(r.json.opt("ok")!=true)throw RepiApiFailure("TRUST_REVOKE_UNCONFIRMED")
        synchronized(this){ticket(g);store.clear()}
    }
    fun quota(expected:Long=epoch()):RepiQuota {
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val j=call("/api/quota",null,t,g).json
        if(j.optString("scope")!="LOCAL_ESTIMATE_NOT_PROVIDER_USAGE")throw RepiApiFailure("QUOTA_UNAVAILABLE")
        val m=j.optInt("minute_reserved",-1);val ml=j.optInt("minute_budget",-1)
        val d=j.optInt("day_reserved",-1);val dl=j.optInt("day_budget",-1)
        if(m<0||ml !in 1..100||d<0||dl !in 1..10000||!j.has("cooldown_active"))
            throw RepiApiFailure("QUOTA_UNAVAILABLE")
        return RepiQuota(m,ml,d,dl,j.optBoolean("cooldown_active",true))
    }
    fun research(symbols:List<String>,interval:Int,expected:Long=epoch()):Pair<RepiReport,RepiQuota?>{
        require(symbols.isNotEmpty()&&symbols.size<=8&&symbols.distinct().size==symbols.size&&symbols.all{it in SYMBOLS})
        require(interval in listOf(1,5,15,30,60))
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val before=quota(g)
        if(ticket(g)!= (g to t))throw RepiApiFailure("SESSION_CANCELLED")
        if(!before.allows(symbols.size))throw RepiApiFailure("QUOTA_LIMIT_OR_COOLDOWN")
        // The service performs the authoritative quota reservation and policy checks.
        val r=call("/api/research",JSONObject().put("source","equity").put("symbols",JSONArray(symbols)).put("interval",interval).put("include_tape",true),t,g)
        if(ticket(g)!= (g to t))throw RepiApiFailure("SESSION_CANCELLED")
        val report=RepiNativeParser.parse(r.json.toString())
        // The last read is a local estimate, not another provider request. Do not retry research if it fails.
        val after=runCatching{quota(g)}.getOrNull()
        return report to after
    }
    /** Separate public spot source; never substitutes equity prices or spends Twelve Data credits. */
    fun tokenResearch(interval:Int,expected:Long=epoch()):Pair<RepiReport,RepiQuota?> {
        require(interval in listOf(5,15,30,60,240))
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val r=call("/api/research",JSONObject().put("source","token").put("interval",interval).put("include_tape",true),t,g)
        if(ticket(g)!=(g to t))throw RepiApiFailure("SESSION_CANCELLED")
        val report=RepiNativeParser.parse(r.json.toString())
        if(report.mode!="PUBLIC_SNAPSHOT"||!report.source.startsWith("Bybit V5 public spot API"))
            throw RepiApiFailure("TOKEN_SOURCE_MISMATCH")
        return report to runCatching{quota(g)}.getOrNull()
    }
    fun secResearch(expected:Long=epoch()):Pair<RepiReport,RepiQuota?>{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val r=call("/api/sec",null,t,g)
        val report=RepiNativeParser.parse(r.json.toString())
        if(report.mode!="SEC_ONLY")throw RepiApiFailure("SEC_SOURCE_MISMATCH")
        return report to null
    }
    fun cpuResults(expected:Long=epoch()):Pair<RepiReport,RepiQuota?>{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val r=call("/api/cpu-results",null,t,g)
        return RepiCpuResultParser.parse(r.json) to null
    }
    fun cpuJob(mode:String?=null,cancelId:String?=null,expected:Long=epoch(),datasetId:String?=null,costs:RepiSimulationCosts?=null):RepiCpuJob{
        require(costs==null||mode=="HISTORY")
        require(datasetId==null||(mode=="HISTORY"&&datasetId.matches(Regex("[a-f0-9]{64}"))))
        require(mode==null||mode in setOf("SMOKE","HISTORY"))
        require(cancelId==null||cancelId.matches(Regex("[a-f0-9]{32}")))
        require(mode==null||cancelId==null)
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val payload=when{
            cancelId!=null->JSONObject().put("id",cancelId)
            mode!=null->JSONObject().put("id",java.util.UUID.randomUUID().toString().replace("-","")).put("mode",mode)
            else->null
        }
        if(datasetId!=null)requireNotNull(payload).put("dataset_id",datasetId)
        if(costs!=null)requireNotNull(payload).put("costs",costs.json())
        val path=if(cancelId!=null)"/api/cpu-jobs/cancel" else "/api/cpu-jobs"
        val job=RepiCpuJob.parse(call(path,payload,t,g).json)
        if(costs!=null&&job.costs!=costs)throw RepiApiFailure("COST_RECEIPT_MISMATCH")
        if(datasetId!=null&&job.datasetId!=datasetId)throw RepiApiFailure("DATASET_RECEIPT_MISMATCH")
        return job
    }
    fun uploadDataset(raw:ByteArray,expected:Long=epoch()):RepiDatasetReceipt{
        require(raw.size in 1..384*1024)
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw).joinToString(""){String.format(java.util.Locale.ROOT,"%02x",it.toInt() and 255)}
        return RepiDatasetReceipt.parse(call("/api/cpu-datasets",null,t,g,raw).json,digest)
    }
    fun offlineStatus(expected:Long=epoch()):RepiOfflineSync{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val reply=call("/api/research/offline-status",null,t,g).json
        val extension=reply.remove("bybit_status")
        val bybit=if(extension is JSONObject)runCatching{BybitResearchSnapshot.parse(extension)}.getOrNull() else null
        val paired=reply.remove("forward_status")
        val forward=if(paired is JSONObject)runCatching{BybitForward.parse(paired)}.getOrNull() else null
        return RepiOfflineSync(RepiOfflineResearchStatus.parse(reply),bybit,extension!=null&&bybit==null,
            forward,paired!=null&&forward==null)
    }
    fun stressStatus(expected:Long=epoch()):RepiStressStatus{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        return RepiStressStatus.parse(call("/api/research/cost-stress",null,t,g).json)
    }
    fun historyBudget(expected:Long=epoch()):RepiHistoryBudget{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        return RepiHistoryBudget.parse(call("/api/research/history-budget",null,t,g).json)
    }
    fun campaign(expected:Long=epoch()):RepiCampaign{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        return RepiCampaign.parse(call("/api/research/campaign",null,t,g).json)
    }
    fun cpuAuto(enabled:Boolean?=null,expected:Long=epoch()):RepiAutoStatus{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val payload=enabled?.let{JSONObject().put("enabled",it)}
        val result=RepiAutoStatus.parse(call("/api/cpu-auto",payload,t,g).json)
        if(enabled!=null&&result.enabled!=enabled)throw RepiApiFailure("AUTO_RECEIPT_MISMATCH")
        return result
    }
    fun cpuJobHistory(expected:Long=epoch()):List<RepiCpuJobSummary>{
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        return RepiCpuJobSummary.parseList(call("/api/cpu-jobs/history",null,t,g).json)
    }
    fun cpuJobReport(id:String,expected:Long=epoch()):RepiReport{
        require(id.matches(Regex("[a-f0-9]{32}")))
        val (g,t)=ticket(expected);if(t==null)throw RepiApiFailure("AUTH_REQUIRED")
        val job=RepiCpuJob.parse(call("/api/cpu-jobs/read",JSONObject().put("id",id),t,g).json)
        if(job.id!=id||job.state!="SUCCEEDED"||job.mode!="HISTORY")throw RepiApiFailure("NO_HISTORICAL_REPORT")
        return job.report?:throw RepiApiFailure("NO_HISTORICAL_REPORT")
    }
    fun logout(expected:Long=epoch()){
        val (next,t)=synchronized(this){
            val (_,old)=ticket(expected)
            clear()
            generation to old
        }
        if(t!=null)call("/auth/logout",JSONObject(),t,next)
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
