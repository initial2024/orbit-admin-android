package de.kango99w.orbitadmin

import org.json.JSONObject

/** Bounded protocol, never evaluates commands or accepts remote paths. */
internal data class RepiCpuJob(val id:String,val mode:String,val state:String,val phase:String,
    val bars:Int=0,val folds:Int=0,val elapsedMs:Long=0,val report:RepiReport?=null,val done:Int=0,val total:Int=0,val error:String="",val costs:RepiSimulationCosts?=null,val datasetId:String?=null){
    val active get()=state in setOf("QUEUED","RUNNING","CANCELLING")
    companion object{
        fun parse(j:JSONObject):RepiCpuJob{
            require(j.getString("execution")=="DISABLED")
            val state=j.getString("state")
            if(state=="IDLE")return RepiCpuJob("","","IDLE","")
            require(state in setOf("QUEUED","RUNNING","CANCELLING","CANCELLED","FAILED","SUCCEEDED"))
            val id=j.getString("id");val mode=j.getString("mode");val phase=j.getString("phase")
            require(id.matches(Regex("[a-f0-9]{32}"))&&mode in setOf("SMOKE","HISTORY"))
            require(phase in setOf("WAITING","VALIDATING_INPUT","EVALUATING","CANCEL_REQUESTED","DONE"))
            val done=j.optInt("folds_done",0);val total=j.optInt("folds_total",0)
            require(total in 0..20&&done in 0..total)
            val error=j.optString("error","").takeIf{it.matches(Regex("[A-Z_]{1,64}"))}.orEmpty()
            val costs=j.optJSONObject("costs")?.let{RepiSimulationCosts.parse(it)}
            val datasetId=if(j.has("dataset_id"))j.getString("dataset_id").also{require(mode=="HISTORY"&&it.matches(Regex("[a-f0-9]{64}")))}else null
            if(state!="SUCCEEDED"){
                require(!j.has("result"))
                return RepiCpuJob(id,mode,state,phase,done=done,total=total,error=error,costs=costs,datasetId=datasetId)
            }
            val r=j.getJSONObject("result")
            val bars=r.getInt("bars");val folds=r.getInt("folds");val ms=r.getLong("elapsed_ms")
            require(bars in 240..5000&&folds in 1..20&&ms in 0..120000)
            val report=if(mode=="SMOKE"){
                require(r.getString("data_kind")=="SYNTHETIC"&&!r.has("report"));null
            }else{
                require(r.getString("data_kind")=="RETROSPECTIVE_HISTORY")
                RepiCpuResultParser.parse(r.getJSONObject("report"))
            }
            require(total==0||(done==total&&total==folds))
            return RepiCpuJob(id,mode,state,phase,bars,folds,ms,report,done,total,error,costs,datasetId)
        }
    }
}

internal data class RepiCpuJobSummary(val id:String,val mode:String,val state:String,val createdAt:Long){
    companion object{
        fun parseList(root:JSONObject):List<RepiCpuJobSummary>{
            require(root.getString("execution")=="DISABLED")
            val rows=root.getJSONArray("jobs");require(rows.length()<=20)
            val seen=mutableSetOf<String>()
            return (0 until rows.length()).map{i->
                val j=rows.getJSONObject(i)
                val id=j.getString("id");val mode=j.getString("mode");val state=j.getString("state");val at=j.getLong("created_at")
                require(j.getString("execution")=="DISABLED"&&!j.has("result")&&id.matches(Regex("[a-f0-9]{32}"))&&seen.add(id))
                require(mode in setOf("SMOKE","HISTORY")&&state in setOf("QUEUED","RUNNING","CANCELLING","CANCELLED","FAILED","SUCCEEDED")&&at in 0L..4102444800L)
                RepiCpuJobSummary(id,mode,state,at)
            }
        }
    }
}

/** Exact integer assumptions, not live exchange fee settings. */
internal data class RepiSimulationCosts(val feeBps:Int=20,val slippageBps:Int=10,val minimumCents:Int=100){
    init{require(feeBps in 0..1000&&slippageBps in 0..1000&&minimumCents in 0..1000)}
    fun json()=JSONObject().put("fee_bps",feeBps).put("slippage_bps",slippageBps).put("minimum_cents",minimumCents)
    fun display()="单边费用 ${feeBps/100.0}% · 滑点 ${slippageBps/100.0}% · 最小额 ${minimumCents/100.0} USDT"
    companion object{
        fun parse(j:JSONObject):RepiSimulationCosts{
            require(j.keys().asSequence().toSet()==setOf("fee_bps","slippage_bps","minimum_cents"))
            fun int(k:String):Int{val v=j.get(k);require(v is Int||v is Long);val n=(v as Number).toLong();require(n in 0L..1000L);return n.toInt()}
            return RepiSimulationCosts(int("fee_bps"),int("slippage_bps"),int("minimum_cents"))
        }
    }
}

/** Owner-controlled automatic research policy; never a live trading mode. */
internal data class RepiAutoQueue(val state:String,val datasets:Int,val pending:Int,val succeeded:Int,val failed:Int,val cancelled:Int,val nextEligibleAt:Long?){
    companion object{
        fun parse(j:JSONObject):RepiAutoQueue{
            val state=j.getString("state")
            require(state in setOf("UNAVAILABLE","PAUSED","COLLECTING","BUSY","HISTORY_FULL","WAITING_DATA","COOLDOWN","READY"))
            fun count(key:String,max:Int):Int{
                val raw=j.get(key);require(raw is Int||raw is Long)
                val n=(raw as Number).toLong();require(n in 0L..max.toLong());return n.toInt()
            }
            val datasets=count("datasets",128);val pending=count("pending",datasets)
            val ok=count("auto_succeeded",512);val failed=count("auto_failed",512);val cancelled=count("auto_cancelled",512)
            require(ok+failed+cancelled<=512)
            require(j.has("next_eligible_at"))
            val at=if(j.isNull("next_eligible_at"))null else j.getLong("next_eligible_at").also{require(it in 0L..4102444800L)}
            require((state in setOf("READY","COOLDOWN"))==(at!=null))
            return RepiAutoQueue(state,datasets,pending,ok,failed,cancelled,at)
        }
    }
}
internal data class RepiAutoStatus(val available:Boolean,val enabled:Boolean,val lastStartedAt:Long?,val costs:RepiSimulationCosts,val intervalSeconds:Int,val dailyLimit:Int,val startedLast24h:Int,val queue:RepiAutoQueue?=null){
    companion object{
        fun parse(j:JSONObject):RepiAutoStatus{
            require(j.getString("execution")=="DISABLED")
            val interval=j.getInt("interval_seconds")
            require(interval in setOf(3600,86400))
            val limit=j.optInt("daily_limit",if(interval==86400)1 else -1)
            val count=j.optInt("started_last_24h",if(interval==86400)0 else -1)
            require(limit==86400/interval&&count in 0..limit)
            val available=j.get("available");val enabled=j.get("enabled")
            require(available is Boolean&&enabled is Boolean&&(!enabled||available))
            require(j.has("last_started_at"))
            val at=if(j.isNull("last_started_at"))null else j.getLong("last_started_at").also{require(it in 0L..4102444800L)}
            val queue=if(j.has("queue")&&!j.isNull("queue"))RepiAutoQueue.parse(j.getJSONObject("queue")) else null
            return RepiAutoStatus(available,enabled,at,RepiSimulationCosts.parse(j.getJSONObject("costs")),interval,limit,count,queue)
        }
    }
}
