package de.kango99w.orbitadmin

import org.json.JSONObject

internal data class RepiOfflineExperiment(val id:String,val symbol:String,val bars:Int,val folds:Int,val net:Double,val ema:Double,val hold:Double,val drawdown:Double,val positive:Int)
internal data class RepiOfflineResearchStatus(val observed:Long,val planned:Int,val completed:Int,val pending:Int,val assetFolds:Int,val distinctBlocks:Int,val windows:Int,val review:Int,val bars:Int,val items:List<RepiOfflineExperiment>){
    companion object{
        const val MAX_LOCAL_BYTES=256*1024
        fun readLocal(input:java.io.InputStream,checkActive:()->Unit={}):RepiOfflineResearchStatus{
            val raw=ByteArray(MAX_LOCAL_BYTES+1)
            try{
                var used=0
                while(true){
                    checkActive()
                    val n=input.read(raw,used,minOf(8192,raw.size-used))
                    if(n<0)break
                    require(n>0);used+=n;require(used<=MAX_LOCAL_BYTES)
                }
                checkActive()
                val text=Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw,0,used)).toString()
                val tokens=org.json.JSONTokener(text)
                val obj=tokens.nextValue() as? JSONObject?:throw IllegalArgumentException("OBJECT_REQUIRED")
                require(tokens.nextClean()=='\u0000')
                return parse(obj)
            }finally{raw.fill(0)}
        }
        fun parse(j:JSONObject):RepiOfflineResearchStatus{
            require(j.getString("schema")=="repi.offline.research.status.v1"&&j.getString("execution")=="DISABLED"&&j.getString("scope")=="LOCAL_HISTORICAL_EXPLORATION")
            require(j.getString("worker_state")=="UNKNOWN"&&j.get("adjustment_verified")==false&&j.get("point_in_time_verified")==false)
            fun number(o:JSONObject,k:String,range:IntRange):Int{
                val v=o.get(k);require(v is Number)
                val d=v.toDouble();require(d.isFinite()&&d==d.toInt().toDouble()&&d.toInt() in range);return d.toInt()
            }
            fun metric(o:JSONObject,k:String,lo:Double,hi:Double):Double{
                val v=o.get(k);require(v is Number);return v.toDouble().also{require(it.isFinite()&&it in lo..hi)}
            }
            require(number(j,"independent_validation_windows",0..0)==0)
            val obs=j.get("observed_unix");require(obs is Number)
            val time=obs.toLong();require(obs.toDouble()==time.toDouble()&&time in 1..4102444800L)
            val planned=number(j,"planned",0..65);val completed=number(j,"completed",0..planned)
            val pending=number(j,"pending",0..planned);require(planned==completed+pending)
            val total=number(j,"completed_asset_folds",0..1300);val blocks=number(j,"distinct_completed_test_date_blocks",0..total)
            val windows=number(j,"inventory_verified_windows",0..161);val review=number(j,"inventory_review_required",0..161)
            val bars=number(j,"inventory_verified_bars",0..80500)
            require(windows+review<=161&&planned<=windows&&bars<=windows*500)
            val arr=j.getJSONArray("items");require(arr.length()==completed)
            val items=(0 until completed).map{i->
                val x=arr.getJSONObject(i);val id=x.getString("experiment_id");val symbol=x.getString("symbol")
                require(id.matches(Regex("[0-9a-f]{64}"))&&symbol.matches(Regex("[A-Z0-9-]{1,12}")))
                val n=number(x,"bars",240..500);val folds=number(x,"folds",1..20)
                require(folds==(n-240)/60+1)
                RepiOfflineExperiment(id,symbol,n,folds,metric(x,"mean_net_return_pct",-100.0,1e30),metric(x,"mean_ema_control_return_pct",-100.0,1e30),metric(x,"mean_buy_hold_return_pct",-100.0,1e30),metric(x,"worst_drawdown_pct",0.0,100.0),number(x,"positive_folds",0..folds))
            }
            require(items.map{it.id}.distinct().size==completed&&items.sumOf{it.folds}==total&&items.sumOf{it.bars}<=bars)
            require((total==0)==(blocks==0))
            return RepiOfflineResearchStatus(time,planned,completed,pending,total,blocks,windows,review,bars,items)
        }
    }
}

/** In-memory, session-scoped fetch metadata. Never substitutes file data for host data. */
internal data class RepiOfflineFetch(val attemptedMs:Long?=null,val successUnix:Long?=null,val error:String?=null){
    fun delayMs(nowMs:Long):Long {
        val interval=if(error!=null)300_000L else 60_000L
        return attemptedMs?.let{(interval-(nowMs-it).coerceAtLeast(0)).coerceAtLeast(0)}?:0L
    }
}
internal fun offlineFetchFailure(reason:String)=when(reason){
    "HTTP_404"->"主机接口尚未开放或尚无成果文件"
    "HTTP_429"->"主机限流"
    "HTTP_503"->"主机成果暂不可用"
    else->"连接或成果校验失败：$reason"
}
