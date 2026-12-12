package de.kango99w.orbitadmin

import org.json.JSONObject
import org.json.JSONTokener
import java.io.InputStream
import java.time.Instant

internal data class BybitResearchScenario(val name:String,val fee:Int,val slip:Int,val modelBp:Double,val longBp:Double,val positive:Int)
internal data class BybitResearchGroup(val market:String,val assets:Int,val folds:Int,val observations:Int,val scenarios:List<BybitResearchScenario>)
internal data class BybitResearchSnapshot(val observed:Long,val cutoffMs:Long,val campaign:String,val attempted:Int,val saved:Int,val skipped:Int,val reserved:Int,val training:String,val groups:List<BybitResearchGroup>){
    companion object{
        const val SCHEMA="repi.bybit.status.v1"
        fun parse(j:JSONObject,now:Long=Instant.now().epochSecond):BybitResearchSnapshot{
            fun exact(o:JSONObject,keys:Set<String>){require(o.keys().asSequence().toSet()==keys)}
            fun count(o:JSONObject,k:String,lo:Int,hi:Int):Int{
                val v=o.get(k);require(v is Number)
                val d=v.toDouble();require(d.isFinite()&&d==d.toInt().toDouble()&&d.toInt() in lo..hi);return d.toInt()
            }
            fun time(k:String,lo:Long,hi:Long):Long{
                val v=j.get(k);require(v is Number);val n=v.toLong()
                require(v.toDouble()==n.toDouble()&&n in lo..hi);return n
            }
            fun metric(o:JSONObject,k:String):Double{
                val v=o.get(k);require(v is Number);return v.toDouble().also{require(it.isFinite()&&kotlin.math.abs(it)<=1e12)}
            }
            exact(j,setOf("schema","execution","scope","observed_unix","cutoff_ms","campaign_status","candidate_count","attempted","saved","skipped","reserved_requests","request_ceiling","verified_datasets","training_status","network_requests","new_independent_windows","private_account_data_used","groups"))
            require(j.getString("schema")==SCHEMA&&j.getString("execution")=="DISABLED"&&j.getString("scope")=="ASSIST_ONLY"&&j.get("private_account_data_used")==false)
            count(j,"network_requests",0,0);count(j,"new_independent_windows",0,0)
            val observed=time("observed_unix",1,minOf(now+60,4102444800L))
            val cutoff=time("cutoff_ms",1600000000000L,observed*1000);require(cutoff%3600000==0L)
            count(j,"candidate_count",51,51);count(j,"request_ceiling",142,142)
            val attempted=count(j,"attempted",0,51);val saved=count(j,"saved",0,attempted)
            val skipped=count(j,"skipped",0,attempted-saved);val reserved=count(j,"reserved_requests",2*attempted,minOf(4*attempted,142));require(reserved%2==0)
            val campaign=j.getString("campaign_status");require(campaign in setOf("READY","PAUSED","BLOCKED","COMPLETE","COMPLETE_WITH_SKIPS"))
            require(attempted-saved-skipped==if(campaign=="BLOCKED")1 else 0)
            val complete=campaign in setOf("COMPLETE","COMPLETE_WITH_SKIPS")
            require((attempted==51&&attempted==saved+skipped)==complete)
            if(complete)require((campaign=="COMPLETE_WITH_SKIPS")== (skipped>0))
            count(j,"verified_datasets",saved,saved)
            val g=j.getJSONObject("groups");require(g.keys().asSequence().all{it in setOf("spot","linear")})
            val groups=listOf("spot","linear").filter{g.has(it)}.map{market->
                val v=g.getJSONObject(market);exact(v,setOf("eligible_assets","assessment_folds","assessment_observations","scenarios"))
                val n=count(v,"eligible_assets",1,if(market=="spot")31 else 20)
                val f=count(v,"assessment_folds",n,n*3);val o=count(v,"assessment_observations",f*15,n*720)
                val a=v.getJSONArray("scenarios");require(a.length()==3)
                val rows=listOf(Triple("LOW",5,2),Triple("MID",15,5),Triple("HIGH",30,10)).mapIndexed{i,c->
                    val s=a.getJSONObject(i);exact(s,setOf("scenario","assumed_fee_bps_per_side","assumed_slippage_bps_per_side","equal_asset_mean_model_bps_per_observation","equal_asset_mean_always_long_bps_per_observation","assets_positive_after_assumed_friction"))
                    require(s.getString("scenario")==c.first)
                    count(s,"assumed_fee_bps_per_side",c.second,c.second);count(s,"assumed_slippage_bps_per_side",c.third,c.third)
                    BybitResearchScenario(c.first,c.second,c.third,metric(s,"equal_asset_mean_model_bps_per_observation"),metric(s,"equal_asset_mean_always_long_bps_per_observation"),count(s,"assets_positive_after_assumed_friction",0,n))
                }
                BybitResearchGroup(market,n,f,o,rows)
            }
            val training=j.getString("training_status");require(training==if(groups.isEmpty())"NO_ELIGIBLE_DATA" else "EXPLORATORY")
            require(groups.sumOf{it.assets}<=saved)
            return BybitResearchSnapshot(observed,cutoff,campaign,attempted,saved,skipped,reserved,training,groups)
        }
    }
}

// Both imported reports remain separate. Neither is authenticated as a host response.
internal data class RepiImportedReports(val offline:RepiOfflineResearchStatus?=null,val bybit:BybitResearchSnapshot?=null){
    fun merge(new:RepiImportedReports)=RepiImportedReports(new.offline?:offline,new.bybit?:bybit)
    companion object{
        fun read(input:InputStream,checkActive:()->Unit={}):RepiImportedReports{
            val raw=ByteArray(RepiOfflineResearchStatus.MAX_LOCAL_BYTES+1)
            try{
                var n=0
                while(true){
                    checkActive()
                    val size=input.read(raw,n,minOf(8192,raw.size-n))
                    if(size<0)break
                    require(size>0);n+=size;require(n<=RepiOfflineResearchStatus.MAX_LOCAL_BYTES)
                }
                checkActive()
                val tok=JSONTokener(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw,0,n)).toString())
                val j=tok.nextValue() as? JSONObject?:throw IllegalArgumentException("OBJECT_REQUIRED")
                require(tok.nextClean().code==0)
                return when(j.getString("schema")){
                    BybitResearchSnapshot.SCHEMA->{require(n<=32768);RepiImportedReports(bybit=BybitResearchSnapshot.parse(j))}
                    "repi.offline.research.status.v1"->RepiImportedReports(offline=RepiOfflineResearchStatus.parse(j))
                    else->throw IllegalArgumentException("UNKNOWN_SCHEMA")
                }
            }finally{raw.fill(0)}
        }
    }
}
