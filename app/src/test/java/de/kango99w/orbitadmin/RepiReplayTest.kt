package de.kango99w.orbitadmin

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class RepiReplayTest {
    private val start=Instant.parse("2026-12-09T10:00:00Z")
    private fun bars(period:Long,count:Int,offset:Long=0)=List(count){i->
        val close=100.0+i
        RepiCandle(start.plusSeconds(offset+i*period),close,close+1,close-1,close,100.0)
    }
    private fun report(candles:List<RepiCandle>,source:String="Bybit V5 public spot API fixture",
        symbol:String="NVDAXUSDT",mode:String="PUBLIC_SNAPSHOT")=RepiReport(mode,source,
        candles.last().end.toString(),"COLLECTED","UNKNOWN","—","—",
        listOf(RepiRow(symbol,"Technology","—",emptyList(),emptyList(),candles,"",emptyList(),emptyList())),
        emptyList(),emptyList(),emptyList(),emptyList(),emptyList())

    @Test fun prefixExcludesFuturePricesAndEmaUsesOnlyPrefix(){
        val all=bars(60,20)
        val known=RepiReplayMath.prefix(all,10)
        assertEquals(10,known.size)
        assertEquals(all[9].end,known.last().end)
        assertEquals(106.0,RepiReplayMath.ema(known,7)!!,1e-9)
        assertNull(RepiReplayMath.ema(known,14))
        val changed=all.mapIndexed{i,c->if(i>=10)c.copy(close=9999.0)else c}
        assertEquals(known,RepiReplayMath.prefix(changed,10))
    }
    @Test fun compareRequiresMatchingSourceSymbolAndCommonCutoff(){
        val a=report(bars(60,40))
        val b=report(bars(300,8))
        val wrong=report(bars(900,4),"other source")
        val wrongSymbol=report(bars(900,4),symbol="TSLAXUSDT")
        val rows=RepiReplayMath.compare(listOf(a,b,wrong,wrongSymbol),a,"NVDAXUSDT")
        assertEquals(listOf(60L,300L),rows.map{it.period})
        assertTrue(rows.all{it.cutoff==b.rows.single().candles.last().end})
        assertTrue(rows.all{r->r.candles.all{it.end<=r.cutoff}})
        assertEquals(36,rows.first().candles.size)
        assertTrue(RepiReplayMath.compare(listOf(a,wrong,wrongSymbol),a,"NVDAXUSDT").isEmpty())
    }
    @Test fun disjointOrIrregularCandlesAreNotCompared(){
        val a=report(bars(60,40))
        val b=report(bars(300,8,86400))
        assertTrue(RepiReplayMath.compare(listOf(a,b),a,"NVDAXUSDT").isEmpty())
        val irregular=bars(60,4).toMutableList()
        irregular[3]=irregular[3].copy(end=irregular[3].end.plusSeconds(1))
        assertNull(RepiReplayMath.period(irregular))
        assertTrue(runCatching{RepiReplayMath.prefix(irregular,2)}.isFailure)
    }
}
