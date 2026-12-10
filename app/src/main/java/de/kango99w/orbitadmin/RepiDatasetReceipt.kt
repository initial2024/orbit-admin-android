package de.kango99w.orbitadmin
import org.json.JSONObject
internal data class RepiDatasetReceipt(val id:String,val bars:Int,val period:Int,val source:String){
    companion object{
        fun parse(j:JSONObject,digest:String):RepiDatasetReceipt{
            require(j.getString("execution")=="DISABLED"&&j.getString("provenance")=="USER_SUPPLIED_UNVERIFIED")
            val id=j.getString("dataset_id");val bars=j.getInt("bars");val period=j.getInt("period_seconds");val source=j.getString("source")
            require(id==digest&&id.matches(Regex("[a-f0-9]{64}"))&&bars in 240..5000&&period in setOf(60,300,900,1800,3600,14400,86400))
            require(j.getString("symbol")=="NVDAXUSDT"&&source.isNotBlank()&&source.length<=300)
            return RepiDatasetReceipt(id,bars,period,source)
        }
    }
}
