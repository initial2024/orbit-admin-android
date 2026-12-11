package de.kango99w.orbitadmin
import org.junit.Test
import org.junit.Assert.*
class RepiClosedFillEvidenceTest{
    private fun calc(close:String=".3,125,.04",confirmed:Boolean=true)=RepiClosedFillEvidence.calculate(".1,124.3,.02\n.2,124.5,.03",close,"0","124.3","125.1","long","spot","DEMO/USD","DEMO","USD",confirmed)
    @Test fun exactQuantitiesAndNet(){
        val r=calc()
        assertEquals("CLOSED_FILLS",r.getString("kind"))
        assertEquals("DISABLED",r.getString("execution"))
        assertEquals(.08,r.getJSONObject("result").getDouble("net"),1e-12)
        assertEquals(.03,r.getJSONObject("result").getDouble("exitSlippage"),1e-12)
    }
    @Test fun rejectsPartialOrMissingCosts(){
        for(x in listOf(".300000000001,125,.04",".3,125,",".2,125,.04"))assertTrue(runCatching{calc(x)}.isFailure)
        assertTrue(runCatching{calc(confirmed=false)}.isFailure)
    }
}
