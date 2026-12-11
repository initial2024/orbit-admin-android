package de.kango99w.orbitadmin

import org.json.JSONObject

internal data class RepiCampaignAttempt(val symbol:String,val state:String,val at:Long,val code:String)
internal data class RepiCampaignResult(val symbol:String,val bars:Int,val folds:Int,val returns:Map<String,Double>,val warning:Boolean)
internal data class RepiCampaign(val state:String,val active:Boolean,val completed:Int,val bars:Int,val observed:Long,val updated:Long?,val next:Long?,val deadline:Long?,val attempts:List<RepiCampaignAttempt>,val results:List<RepiCampaignResult>,val targetCap:Int=112,val intervalSeconds:Int=10800,val pending:Int?=null) {
    val failedAttempts:Int get()=attempts.count{it.state=="BLOCKED"}
    val finishedAttempts:Int get()=attempts.count{it.state!="ATTEMPTED"}
    val unresolvedAttempts:Int get()=attempts.count{it.state=="ATTEMPTED"}
    fun workerLabel(now:Long):String=when{
        !receiptFresh(now)->"当前进程未知（旧回执）"
        active->"读取时检测到进程锁"
        else->"读取时未检测到进程"
    }
    fun completionLabel():String="$completed/$targetCap · 失败 $failedAttempts"
    fun receiptAgeSeconds(now:Long):Long? = if(now>=observed)now-observed else null
    fun receiptFresh(now:Long):Boolean = receiptAgeSeconds(now)?.let{it<=120}==true
    fun updateAgeSeconds(now:Long):Long? = updated?.takeIf{it<=now}?.let{now-it}
    fun overdue(now:Long):Boolean = next?.let{now>it+300}==true&&state in setOf("READY","WAITING","RUNNING")
    fun statusLabel(now:Long):String {
        if(!receiptFresh(now))return "回执已过期或设备时间异常"
        if(state=="RUNNING"&&!active)return "运行状态未获进程确认"
        if(overdue(now))return "计划时刻已过，需核查主机"
        return when(state){
            "NOT_STARTED"->"尚未启动";"READY"->"准备就绪";"RUNNING"->"主机报告采集／回测中"
            "WAITING"->"等待下一时段";"PAUSED"->"暂停";"BLOCKED"->"阻断"
            "STOPPED"->"停止";"EXPIRED"->"到期";"COMPLETE"->"完成";else->"进程离线"
        }
    }
    companion object {
        fun parse(j:JSONObject):RepiCampaign {
            require(j.optString("schema")=="repi.campaign.dashboard.v1" && j.optString("execution")=="DISABLED")
            val state=j.getString("state")
            require(state in setOf("NOT_STARTED","READY","RUNNING","WAITING","PAUSED","BLOCKED","STOPPED","EXPIRED","COMPLETE","WORKER_OFFLINE"))
            require(j.get("worker_active") is Boolean)
            fun time(k:String):Long?=if(j.isNull(k))null else j.getLong(k).also{require(it in 0..4102444800L)}
            fun symbol(s:String)=s.also{require(it.matches(Regex("[A-Z0-9-]{1,12}")))}
            val a=j.getJSONArray("attempts");val r=j.getJSONArray("results")
            val cap=j.optInt("target_cap",112)
            val interval=j.optJSONObject("capacity")?.optInt("minimum_interval_seconds",10800)?:10800
            require(cap in listOf(112,280)&&interval==(if(cap==280)3600 else 10800))
            require(a.length()<=cap&&r.length()<=cap)
            val pending=if(j.has("pending_symbols")&&!j.isNull("pending_symbols"))j.getInt("pending_symbols").also{require(it==cap-a.length())}else null
            if(cap==280)require(pending!=null)
            val attempts=(0 until a.length()).map{ i->
                val x=a.getJSONObject(i);val s=x.getString("state");require(s in setOf("ATTEMPTED","SAVED","SKIPPED","BLOCKED","DISCARDED"))
                RepiCampaignAttempt(symbol(x.getString("symbol")),s,x.getLong("at_unix").also{require(it in 0..4102444800L)},x.optString("code","").takeIf{it.matches(Regex("[A-Z0-9_]{1,64}"))}.orEmpty())
            }
            val results=(0 until r.length()).map{ i->
                val x=r.getJSONObject(i);val p=x.getJSONObject("policy_returns");require(p.length()<=5)
                val values=p.keys().asSequence().associateWith{k->require(k.matches(Regex("[A-Za-z0-9_]{1,32}")));p.getDouble(k).also{require(it.isFinite()&&it in -100.0..1e9)}}
                RepiCampaignResult(symbol(x.getString("symbol")),x.getInt("bars").also{require(it in 240..500)},x.getInt("folds").also{require(it in 1..20)},values,x.optBoolean("large_price_jump_warning"))
            }
            require(attempts.map{it.symbol}.distinct().size==attempts.size&&results.map{it.symbol}.distinct().size==results.size)
            require(attempts.filter{it.state=="SAVED"}.map{it.symbol}.toSet()==results.map{it.symbol}.toSet())
            require(j.getInt("completed_symbols")==results.size&&j.getInt("bars")==results.sumOf{it.bars})
            return RepiCampaign(state,j.getBoolean("worker_active"),results.size,results.sumOf{it.bars},time("observed_unix")!!,time("updated_unix"),time("next_unix"),time("deadline_unix"),attempts,results,cap,interval,pending)
        }
    }
}
