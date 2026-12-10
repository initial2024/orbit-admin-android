package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.time.Instant

class RepiPaperRunTest {
    private fun run(fee:Double=0.1,source:String="fixture",change:Double=0.0):RepiPaperRun{
        val bars=List(24){i->
            val p=100.0+i+if(i==23)change else 0.0
            RepiCandle(Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i*60L),p,p,p,p,100.0)
        }
        val cfg=RepiPaperEngine.Config(feePct=fee,slippagePct=0.1,minimumNotional=0.0)
        return RepiPaperRun("SYNTHETIC",source,"DEMO","VIRTUAL",bars,cfg,RepiPaperEngine.run(bars,cfg))
    }
    @Test fun comparisonRequiresIdenticalInputNotSameSymbolOnly(){
        val a=run()
        assertTrue(a.comparable(run(fee=0.2)))
        assertFalse(a.comparable(run(source="another")))
        assertFalse(a.comparable(run(change=1.0)))
        assertEquals(64,a.dataId.length)
    }
    @Test fun exportContainsReproducibleInputsAndNoLiveExecution(){
        val a=run()
        val doc=JSONObject(RepiPaperRun.bundle(listOf(a)))
        assertEquals("DISABLED",doc.getString("execution"))
        val r=doc.getJSONArray("runs").getJSONObject(0)
        assertEquals(a.dataId,r.getString("dataset_sha256"))
        assertEquals(24,r.getJSONArray("bars").length())
        assertEquals(a.result.mark,r.getJSONObject("summary").getDouble("mark_equity"),1e-9)
        assertEquals(a.result.fills.size,r.getJSONArray("fills").length())
        assertTrue(runCatching{RepiPaperRun.bundle(emptyList())}.isFailure)
        assertTrue(runCatching{RepiPaperRun.bundle(List(7){a})}.isFailure)
    }
}
