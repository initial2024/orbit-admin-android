package de.kango99w.orbitadmin

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class RepiHistoricalTapeTest {
    private fun dataset(count:Int=100):JSONObject=JSONObject().apply{
        put("mode","HISTORICAL");put("source","fixture");put("execution","DISABLED")
        put("product","STOCK_TOKEN_SPOT");put("currency","USDT");put("period_seconds",60)
        put("provenance","USER_SUPPLIED_UNVERIFIED");put("availability_basis","USER_SUPPLIED_EXPLICIT")
        put("universe",JSONObject().put("NVDAXUSDT","Technology"))
        put("bars",JSONArray().apply{repeat(count){i->
            val t=Instant.EPOCH.plusSeconds(i*60L);val price=100.0+i
            put(JSONObject().put("symbol","NVDAXUSDT").put("end",t.toString()).put("available_at",t.plusSeconds(1).toString())
                .put("open",price).put("high",price).put("low",price).put("close",price).put("volume",100))
        }})
    }
    @Test fun standaloneRetainsFullTapeAndOnlyFortyChartBars(){
        val r=RepiNativeParser.parse(dataset().toString())
        assertEquals(100,r.rows.single().paperBars.size)
        assertEquals(40,r.rows.single().candles.size)
        assertEquals("STOCK_TOKEN_SPOT · USDT",r.rows.single().instrument)
        assertNotNull(r.rows.single().paperBars.last().availableAt)
        assertEquals("—",r.score)
    }
    @Test fun badChronologyAndDuplicateBarsFailClosed(){
        val d=dataset()
        d.getJSONArray("bars").getJSONObject(0).put("available_at","1969-12-31T23:59:00Z")
        assertTrue(runCatching{RepiNativeParser.parse(d.toString())}.isFailure)
        val dup=dataset()
        dup.getJSONArray("bars").put(dup.getJSONArray("bars").getJSONObject(0))
        assertTrue(runCatching{RepiNativeParser.parse(dup.toString())}.isFailure)
    }
    @Test fun suffixMutationCannotChangeEarlierSignalsFillsOrEquity(){
        val bars=RepiNativeParser.parse(dataset().toString()).rows.single().paperBars
        val cfg=RepiPaperEngine.Config(feePct=0.1,slippagePct=0.1,minimumNotional=0.0)
        val first=RepiPaperEngine.run(bars,cfg)
        val cut=bars[75].end
        val changed=bars.mapIndexed{i,b->if(i>75)b.copy(open=1.0,high=1.0,low=1.0,close=1.0)else b}
        val second=RepiPaperEngine.run(changed,cfg)
        val prefix=RepiPaperEngine.run(bars.take(76),cfg)
        assertEquals(first.curve.filter{it.barEnd<=cut},second.curve.filter{it.barEnd<=cut})
        assertEquals(first.curve.filter{it.barEnd<=cut},prefix.curve)
        assertEquals(first.fills.filter{it.barEnd<=cut},prefix.fills)
        assertTrue(first.curve.all{it.windowCount<=60&&it.observedThrough<it.barEnd})
        assertTrue(first.curve.any{it.windowCount==60})
    }
}
