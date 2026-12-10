package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class RepiPaperEngineTest {
    private fun bars(prices:List<Double>)=prices.mapIndexed{i,p->
        RepiCandle(Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i*60L),p,p,p,p,100.0)
    }
    private fun config(minimum:Double=0.0,fee:Double=0.1,slip:Double=0.1)=
        RepiPaperEngine.Config(initial=10.0,feePct=fee,slippagePct=slip,minimumNotional=minimum)
    @Test fun tenUnitBudgetNeverBorrowsAndAccountsForFees(){
        val r=RepiPaperEngine.run(bars(List(40){100.0+it}),config())
        assertTrue(r.fills.isNotEmpty())
        assertEquals("BUY",r.fills.first().side)
        val buy=r.fills.first()
        assertEquals(10.0,buy.price*buy.quantity+buy.fee,1e-9)
        assertTrue(r.fills.all{it.cashAfter>=0.0})
        assertTrue(r.cash>=0.0&&r.quantity>=0.0&&r.fees>0)
        assertTrue(r.mark>0.0)
    }
    @Test fun minimumNotionalDoesNotCreateFakeFills(){
        val r=RepiPaperEngine.run(bars(List(40){100.0+it}),config(minimum=10.0))
        assertTrue(r.fills.isEmpty())
        assertTrue(r.minimumBlocked>0)
        assertEquals(10.0,r.cash,0.0)
        assertEquals(10.0,r.mark,0.0)
    }
    @Test fun drawdownHaltIsLatchedAndGapCanExceedBudget(){
        val p=List(20){100.0+it}+List(8){50.0}+List(40){60.0+it*3}
        val r=RepiPaperEngine.run(bars(p),config())
        assertTrue(r.halted)
        assertTrue(r.maxDrawdownPct>20.0)
        assertEquals(1,r.fills.count{it.side=="BUY"})
        assertEquals(1,r.fills.count{it.side=="SELL"})
        assertEquals(0.0,r.quantity,0.0)
        assertTrue(r.cash>=0&&r.cash<8)
    }
    @Test fun openingFillDoesNotUseImmediatelyPrecedingClose(){
        val p=List(40){100.0+it}
        val normal=RepiPaperEngine.run(bars(p),config())
        val t=normal.fills.first().barEnd
        val altered=bars(p).mapIndexed{i,b->if(i==14)b.copy(close=1.0,low=1.0)else b}
        val changed=RepiPaperEngine.run(altered,config())
        assertEquals(t,changed.fills.first().barEnd)
        assertEquals(normal.fills.first().price,changed.fills.first().price,0.0)
    }
    @Test fun failedMinimumExitLeavesResidualInsteadOfInventingCash(){
        val r=RepiPaperEngine.run(bars(List(20){100.0+it}+List(12){10.0}),config(minimum=5.0))
        assertTrue(r.halted)
        assertTrue(r.quantity>0)
        assertEquals(0.0,r.cash,0.0)
        assertTrue(r.minimumBlocked>0)
        assertTrue(r.fills.none{it.side=="SELL"})
    }
    @Test fun invalidCostsAndGapsFailClosed(){
        val b=bars(List(40){100.0+it})
        assertTrue(runCatching{RepiPaperEngine.run(b,config(fee=-1.0))}.isFailure)
        assertTrue(runCatching{RepiPaperEngine.run(b.filterIndexed{i,_->i!=20},config())}.isFailure)
        assertTrue(runCatching{RepiPaperEngine.run(b.take(18),config())}.isFailure)
    }
}
