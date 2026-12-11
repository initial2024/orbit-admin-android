package de.kango99w.orbitadmin
import org.junit.Test
import org.junit.Assert.*

class RepiCostEvidenceTest {
    private val p=mapOf("entry" to "124.3","exit" to "124.4","margin" to "5","leverage" to "1","openFee" to ".15","closeFee" to ".15","openSlip" to "0","closeSlip" to "0","extra" to "0","stop" to "123.8")
    private fun run(v:Map<String,String> = p,side:String="long",product:String="spot",ts:List<String> = listOf("125","125.5","126"),confirmed:Boolean=true)=RepiCostEvidence.scenario(v,ts,side,product,"DEMO/USD","DEMO","USD",confirmed)
    @Test fun longCost(){
        val v=run();val r=v.getJSONObject("result")
        assertEquals("repi.assistant.cost.v1",v.getString("schema"))
        assertEquals("DISABLED",v.getString("execution"))
        assertEquals("USER_ENTERED",v.getJSONObject("metadata").getString("source"))
        assertEquals(124.3*1.0015/.9985,r.getDouble("breakEven"),1e-9)
        assertTrue(r.getDouble("net")<0)
        assertTrue(r.isNull("ratio"))
    }
    @Test fun shortAsymmetric(){
        val s=p+mapOf("exit" to "123","leverage" to "2","stop" to "125","openSlip" to ".1","closeSlip" to ".2","extra" to ".02")
        val ts=listOf("123","122","121")
        val r=run(s,"short","linear",ts).getJSONObject("result")
        val flat=run(s+("exit" to r.getDouble("breakEven").toString()),"short","linear",ts).getJSONObject("result")
        assertEquals(0.0,flat.getDouble("net"),1e-8)
        assertEquals(10.0,r.getDouble("notional"),1e-9)
        assertTrue(r.getDouble("ratio")>0)
    }
    @Test fun rejectMissingOrInconsistent(){
        for(x in listOf(p- "openFee",p+("leverage" to "2"),p+("stop" to "125"),p+("extra" to "NaN"))){
            assertTrue(runCatching{run(x)}.isFailure)
        }
        assertTrue(runCatching{run(side="short")}.isFailure)
        assertTrue(runCatching{run(confirmed=false)}.isFailure)
        assertTrue(runCatching{run(ts=listOf("126","125","124"))}.isFailure)
    }
}
