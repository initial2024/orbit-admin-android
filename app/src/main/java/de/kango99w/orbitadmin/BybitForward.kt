package de.kango99w.orbitadmin

import org.json.JSONObject

internal data class ForwardComparison(val day:Int,val market:String,val observations:Int,val baseline:Double,val ridge:Double)

internal data class BybitForward(val observed:Long,val start:Long,val reserved:Int,val state:String,val results:List<ForwardComparison>){
    companion object {
        fun parse(j:JSONObject,now:Long=System.currentTimeMillis()/1000):BybitForward {
            fun exact(o:JSONObject,vararg keys:String)=require(o.keys().asSequence().toSet()==keys.toSet())
            fun integer(o:JSONObject,key:String):Long {
                val n=o.get(key)
                require(n is Long || n is Int)
                return (n as Number).toLong()
            }
            fun metric(o:JSONObject,key:String):Double {
                val n=o.get(key)
                require(n is Number)
                return n.toDouble().also { require(it.isFinite() && kotlin.math.abs(it)<=1e12) }
            }
            exact(j,"schema","execution","observed","start","reserved","state","results","basis")
            require(j.get("schema")=="repi.forward.summary.v1" && j.get("execution")=="DISABLED")
            require(j.get("basis")=="MID_ORIGINAL_BP_NO_FUNDING")
            val observed=integer(j,"observed")
            val start=integer(j,"start")
            require(start in 1600000000L..4102444800L && start%86400L==0L)
            require(observed in (start-86400L)..minOf(now+60,4102444800L))
            val reserved=integer(j,"reserved")
            require(reserved in 0L..54L && reserved%2L==0L)
            val state=j.getString("state")
            require(state in setOf("WAITING","REVIEW","COMPLETE"))
            val rows=j.getJSONArray("results")
            require(rows.length() in setOf(0,2,4,6))
            val done=rows.length()/2
            require((state=="COMPLETE")==(done==3))
            require(reserved in (18L*done)..(18L*(done+1)))
            if(state!="REVIEW")require(reserved==18L*done)
            require(observed>=start+done*432000L || done==0)
            val results=List(rows.length()){i->
                val o=rows.getJSONObject(i)
                exact(o,"day","market","observations","baseline","ridge")
                val day=5*(1+i/2)
                val market=if(i%2==0)"spot" else "linear"
                require(integer(o,"day")==day.toLong() && o.get("market")==market)
                val n=integer(o,"observations")
                require(n in 3L..360L)
                ForwardComparison(day,market,n.toInt(),metric(o,"baseline"),metric(o,"ridge"))
            }
            return BybitForward(observed,start,reserved.toInt(),state,results)
        }
    }
}

internal fun RepiApiUi.withForward(value:BybitForward?,failed:Boolean):RepiApiUi {
    if(!signedIn)return copy(forward=null,forwardFailed=false)
    val old=forward
    if(failed || old!=null && value!=null && (old.start!=value.start || old.observed>value.observed ||
        old.reserved>value.reserved || old.results!=value.results.take(old.results.size) ||
        old.observed==value.observed && old!=value))return copy(forwardFailed=true)
    return copy(forward=value,forwardFailed=false)
}
