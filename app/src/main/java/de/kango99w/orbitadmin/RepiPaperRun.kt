package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant

/** Immutable reproducible paper-only result; never includes account credentials or balances. */
internal data class RepiPaperRun(
    val mode:String,val source:String,val symbol:String,val currency:String,
    val bars:List<RepiCandle>,val config:RepiPaperEngine.Config,
    val result:RepiPaperEngine.Result,val created:Instant=Instant.now(),val revision:Int=1
){
    val dataId:String by lazy{
        val canonical=buildString{
            append(mode).append('\n').append(source).append('\n').append(symbol).append('\n').append(currency).append('\n')
            bars.forEach{b->
                append(b.end).append('|').append(b.availableAt ?: "UNKNOWN")
                listOf(b.open,b.high,b.low,b.close,b.volume).forEach{append('|').append(java.lang.Double.toHexString(it))}
                append('\n')
            }
        }
        MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
    }
    fun comparable(other:RepiPaperRun):Boolean=dataId==other.dataId&&config.initial==other.config.initial
    fun toJson():JSONObject=JSONObject().apply{
        put("mode",mode);put("source",source);put("symbol",symbol);put("quote_currency",currency)
        put("created_at",created.toString());put("dataset_sha256",dataId)
        put("strategy","EMA_WINDOW_DELAY_1_BAR_V2");put("revision",revision);put("execution","DISABLED")
        put("auto_summary",JSONArray(RepiPaperSummary.summarize(this@RepiPaperRun)))
        put("config",JSONObject().apply{
            put("initial",config.initial);put("fast",config.fast);put("slow",config.slow)
            put("fee_pct",config.feePct);put("slippage_pct",config.slippagePct)
            put("minimum_notional",config.minimumNotional);put("drawdown_limit_pct",config.drawdownLimitPct);put("window_bars",config.windowBars)
        })
        put("bars",JSONArray().apply{bars.forEach{b->put(JSONObject().apply{
            put("end",b.end.toString());put("available_at",b.availableAt?.toString()?:JSONObject.NULL);put("open",b.open);put("high",b.high);put("low",b.low);put("close",b.close);put("volume",b.volume)
        })}})
        put("summary",JSONObject().apply{
            put("mark_equity",result.mark);put("cash",result.cash);put("residual_quantity",result.quantity)
            put("max_close_drawdown_pct",result.maxDrawdownPct);put("halted",result.halted)
            put("fees",result.fees);put("minimum_blocked",result.minimumBlocked)
            put("baseline_mark",result.curve.last().baseline)
        })
        put("fills",JSONArray().apply{result.fills.forEach{f->put(JSONObject().apply{
            put("bar_end",f.barEnd.toString());put("execution_time_basis","BAR_OPEN");put("side",f.side)
            put("price",f.price);put("quantity",f.quantity);put("fee",f.fee);put("cash_after",f.cashAfter);put("reason",f.reason)
        })}})
        put("curve",JSONArray().apply{result.curve.forEach{p->put(JSONObject().apply{
            put("bar_end",p.barEnd.toString());put("equity",p.equity);put("baseline",p.baseline)
            put("observed_through",p.observedThrough.toString());put("window_count",p.windowCount);put("signal",p.signal)
        })}})
    }
    companion object{
        fun bundle(runs:List<RepiPaperRun>,control:RepiPaperControl=RepiPaperControl()):String{
            require(runs.size in 1..6)
            return JSONObject().put("schema","repi.paper.audit.v1").put("execution","DISABLED")
                .put("note","Retrospective bar-close simulation; available_at is provenance only, not proof of historical availability. Strategy sees at most configured window and never future candles. Residual positions marked, not forced sold.")
                .put("governance",control.json()).put("runs",JSONArray().apply{runs.forEach{put(it.toJson())}}).toString().also{
                    require(it.toByteArray(Charsets.UTF_8).size<=768*1024)
                }
        }
    }
}
