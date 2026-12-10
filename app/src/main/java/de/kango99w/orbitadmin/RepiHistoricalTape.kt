package de.kango99w.orbitadmin

import org.json.JSONObject
import java.time.Instant

/** Local retrospective history. Publication timestamps are retained as supplied, never synthesized. */
internal object RepiHistoricalTape {
    private fun instant(s:String)=Instant.parse(s)
    private fun number(o:JSONObject,key:String)=o.getDouble(key).also{require(it.isFinite())}
    fun parse(ds:JSONObject,mode:String,source:String,cutoff:Instant?):Map<String,List<RepiCandle>>{
        require(cutoff!=null&&mode in listOf("HISTORICAL","PUBLIC_SNAPSHOT")&&source.isNotBlank()&&
            ds.getString("mode")==mode&&ds.getString("source")==source)
        val period=ds.getLong("period_seconds")
        require(period in listOf(60L,300L,900L,1800L,3600L,14400L,86400L))
        val universe=ds.getJSONObject("universe")
        require(universe.length() in 1..24)
        if(mode=="HISTORICAL"){
            require(ds.optString("execution")=="DISABLED")
            require(ds.optString("provenance")=="USER_SUPPLIED_UNVERIFIED"&&ds.optString("availability_basis")=="USER_SUPPLIED_EXPLICIT")
            require((ds.optString("product") to ds.optString("currency")) in setOf("US_EQUITY" to "USD","STOCK_TOKEN_SPOT" to "USDT"))
        }else require(source.startsWith("Bybit V5 public spot API")||source.startsWith("Twelve Data US equity OHLC"))
        val rows=ds.getJSONArray("bars")
        require(rows.length() in 0..1000)
        val groups=mutableMapOf<String,MutableList<RepiCandle>>()
        val seen=mutableSetOf<Pair<String,Instant>>()
        for(i in 0 until rows.length()){
            val b=rows.getJSONObject(i);val symbol=b.getString("symbol")
            require(symbol.matches(Regex("[A-Z0-9][A-Z0-9._-]{0,31}"))&&universe.has(symbol))
            val end=instant(b.getString("end"));val available=instant(b.getString("available_at"))
            require(end<=available&&available<=cutoff&&seen.add(symbol to end))
            val o=number(b,"open");val h=number(b,"high");val l=number(b,"low");val c=number(b,"close");val v=number(b,"volume")
            require(l in 1e-8..1e9&&o in l..h&&c in l..h&&h in l..1e9&&v>=0)
            groups.getOrPut(symbol){mutableListOf()}.add(RepiCandle(end,o,h,l,c,v,available))
        }
        return groups.mapValues{(_,bars)->bars.sortedBy{it.end}.also{require(it.size>=2&&RepiReplayMath.period(it)==period)}}
    }
    fun standalone(ds:JSONObject):RepiReport{
        val source=ds.getString("source")
        require(source.isNotBlank()&&source.length<=240)
        val rows=ds.getJSONArray("bars");require(rows.length() in 2..1000)
        val cutoff=(0 until rows.length()).maxOf{instant(rows.getJSONObject(it).getString("available_at"))}
        val groups=parse(ds,"HISTORICAL",source,cutoff)
        val identity=ds.getString("product")+" · "+ds.getString("currency")
        val universe=ds.getJSONObject("universe")
        val instruments=groups.entries.sortedBy{it.key}.map{(s,b)->
            RepiRow(s,universe.getString(s).take(100),"—",listOf("HISTORICAL_USER_SUPPLIED_UNVERIFIED"),
                emptyList(),b.takeLast(40),identity,emptyList(),emptyList(),tape=b)
        }
        return RepiReport("HISTORICAL",source,cutoff.toString(),"HISTORICAL_IMPORT","UNKNOWN","—","—",
            instruments,emptyList(),emptyList(),listOf("用户导入历史序列；无真实行情认证或当时新闻证据。"),emptyList(),emptyList())
    }
}
