package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class RepiRiskMathTest {
    @Test fun shortCostsReduceProfitsAndRalliesCauseLosses(){
        val r=RepiRiskMath.simulate(true,100.0,90.0,0.5,0.1,0.1,0.2)
        assertEquals(5.0,r.gross,1e-9)
        assertEquals(0.095,r.fees,1e-9)
        assertEquals(4.705,r.net,1e-9)
        val loss=RepiRiskMath.simulate(true,100.0,120.0,0.5,0.1,0.1,0.2)
        assertEquals(-10.31,loss.net,1e-9)
    }
    @Test fun breakevenIncludesBothFeesAndQuoteCosts(){
        for(short in listOf(false,true)){
            val r=RepiRiskMath.simulate(short,100.0,100.0,0.5,0.15,0.2,0.3)
            val b=RepiRiskMath.simulate(short,100.0,r.breakeven,0.5,0.15,0.2,0.3)
            assertEquals(0.0,b.net,1e-9)
        }
    }
    @Test fun excessiveCostsCanMakeShortBreakevenImpossible(){
        assertTrue(RepiRiskMath.simulate(true,100.0,80.0,0.1,0.1,0.1,11.0).breakeven<0)
    }
    @Test fun invalidInputsAreRejected(){
        for(price in listOf(0.0,-1.0,Double.NaN,Double.POSITIVE_INFINITY)){
            assertTrue(runCatching{RepiRiskMath.simulate(true,price,90.0,1.0,0.1,0.1,0.0)}.isFailure)
        }
        assertTrue(runCatching{RepiRiskMath.simulate(false,100.0,90.0,0.0,0.1,0.1,0.0)}.isFailure)
        assertTrue(runCatching{RepiRiskMath.simulate(true,100.0,90.0,1.0,0.1,0.1,-1.0)}.isFailure)
    }
}
