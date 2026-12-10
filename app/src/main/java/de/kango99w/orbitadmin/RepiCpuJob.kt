package de.kango99w.orbitadmin

import org.json.JSONObject

/** Bounded protocol, never evaluates commands or accepts remote paths. */
internal data class RepiCpuJob(val id:String,val mode:String,val state:String,val phase:String,
    val bars:Int=0,val folds:Int=0,val elapsedMs:Long=0,val report:RepiReport?=null,val done:Int=0,val total:Int=0,val error:String=""){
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
            if(state!="SUCCEEDED"){
                require(!j.has("result"))
                return RepiCpuJob(id,mode,state,phase,done=done,total=total,error=error)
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
            return RepiCpuJob(id,mode,state,phase,bars,folds,ms,report,done,total,error)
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
