package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class RepiAssistSummaryTest {
    private fun row(symbol:String,returns:Map<String,Double>,warning:Boolean=false)=RepiCampaignResult(symbol,480,4,returns,warning)
    @Test fun countsUseCashAndDoNotInventMissingValues(){
        val rows=listOf(row("A",mapOf("CASH" to 0.0,"EMA7_14" to 2.0)),row("B",mapOf("CASH" to 0.0,"EMA7_14" to -1.0)),row("C",mapOf("CASH" to 0.0,"EMA7_14" to 0.0)),row("D",mapOf("EMA7_14" to 100.0)),row("E",mapOf("CASH" to 0.0,"EMA7_14" to 99.0),true),row("F",mapOf("CASH" to 0.0)))
        val c=repiAssistCounts(rows).single()
        assertEquals(RepiAssistCount("EMA7_14",1,1,1),c)
        assertEquals(3,c.comparable)
    }
    @Test fun emptyOrNonfiniteEvidenceDoesNotCreateComparison(){
        assertTrue(repiAssistCounts(emptyList()).isEmpty())
        assertTrue(repiAssistCounts(listOf(row("A",mapOf("CASH" to 0.0,"EMA7_14" to Double.NaN)))).isEmpty())
        assertTrue(repiAssistCounts(listOf(row("B",mapOf("CASH" to Double.NaN,"EMA7_14" to 2.0)))).isEmpty())
    }
    @Test fun eachAssetUsesItsOwnCashReference(){
        val c=repiAssistCounts(listOf(row("A",mapOf("CASH" to 1.0,"EMA7_14" to 0.5)),row("B",mapOf("CASH" to -1.0,"EMA7_14" to -0.5)))).single()
        assertEquals(RepiAssistCount("EMA7_14",1,0,1),c)
    }
}
