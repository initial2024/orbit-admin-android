package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class RepiValuationCorrelationTest {
    @Test fun peScenariosUseExplicitPositiveEpsAndOrderedMultiples(){
        val r=RepiValuationMath.pe(100.0,5.0,listOf(10.0,20.0,30.0))
        assertEquals(listOf(50.0,100.0,150.0),r.map{it.price})
        assertEquals(listOf(-50.0,0.0,50.0),r.map{it.change})
        assertTrue(runCatching{RepiValuationMath.pe(100.0,-5.0,listOf(10.0,20.0,30.0))}.isFailure)
        assertTrue(runCatching{RepiValuationMath.pe(100.0,5.0,listOf(20.0,10.0,30.0))}.isFailure)
        assertTrue(runCatching{RepiValuationMath.pe(Double.NaN,5.0,listOf(10.0,20.0,30.0))}.isFailure)
    }
    @Test fun splitExitIncludesAllRemainingQuantityAndFees(){
        val r=RepiValuationMath.exits(2.0,200.0,listOf(105.0,115.0),listOf(0.5,1.5),0.2)
        assertEquals(225.0,r.gross,1e-9)
        assertEquals(0.45,r.fees,1e-9)
        assertEquals(24.55,r.net,1e-9)
        assertEquals(112.5,r.average,1e-9)
        assertTrue(runCatching{RepiValuationMath.exits(2.0,200.0,listOf(105.0,115.0),listOf(1.0,2.0),0.2)}.isFailure)
        assertTrue(runCatching{RepiValuationMath.exits(2.0,200.0,listOf(105.0,115.0),listOf(1.0,0.5),0.2)}.isFailure)
    }
    @Test fun matrixRejectsAmbiguousDuplicatesAndInvalidSampleCounts(){
        val a=RepiCorrelation("A","B",0.0,20)
        val b=RepiCorrelation("B","A",0.2,20)
        val c=RepiCorrelation("A","C",-1.0,60)
        val d=RepiCorrelation("A","D",0.7,19)
        assertEquals(mapOf(("A" to "B") to a),RepiCorrelationMath.unique(listOf(a)))
        assertEquals(mapOf(("A" to "C") to c),RepiCorrelationMath.unique(listOf(a,b,c,d)))
        assertEquals("A" to "C",RepiCorrelationMath.key("C","A"))
        assertTrue(RepiCorrelationMath.unique(listOf(RepiCorrelation("A","A",1.0,30))).isEmpty())
        assertTrue(RepiCorrelationMath.unique(listOf(RepiCorrelation("A","B",Double.NaN,30))).isEmpty())
    }
}
