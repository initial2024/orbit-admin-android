package de.kango99w.orbitadmin
import org.json.JSONObject

internal data class RepiHistoryBudget(val state:String,val month:String,val reserved:Int?,val daily:Int?,val free:Int?,val receipt:Long?,val completed:Int?,val bars:Int?,val pendingBudget:Int?,val observedAt:Long?=null) {
    companion object {
        fun parse(j:JSONObject):RepiHistoryBudget {
            require(j.getString("schema")=="repi.history.budget.monitor.v1"&&j.getString("execution")=="DISABLED")
            require(j.getInt("monthly_limit")==200000&&j.getInt("daily_limit")==16000&&j.getInt("free_reserve")==50000&&j.getInt("target_windows")==159)
            val state=j.getString("state");require(state in setOf("NO_RECEIPT","BLOCKED","READY","STOPPED","PAUSED","COMPLETE"))
            val month=j.getString("month");require(month.matches(Regex("[0-9]{4}-(0[1-9]|1[0-2])")))
            fun count(k:String,cap:Int):Int?=if(j.isNull(k))null else j.getInt(k).also{require(it in 0..cap)}
            val completed=count("completed_windows",159)
            val bars=count("bars",79500)
            val pending=count("remaining_plan_max_bars",79500)
            if(completed!=null)require(bars!=null&&bars in completed..completed*500&&pending==(159-completed)*500)
            val receipt=if(j.isNull("receipt_unix"))null else j.getLong("receipt_unix").also{require(it in 0..4102444800L)}
            val observed=if(j.isNull("observed_unix"))null else j.getLong("observed_unix").also{require(it in 0..4102444800L)}
            return RepiHistoryBudget(state,month,count("monthly_reserved",200000),count("daily_reserved",16000),count("last_reported_free_bars",1000000000),receipt,completed,bars,pending,observed)
        }
    }
}
