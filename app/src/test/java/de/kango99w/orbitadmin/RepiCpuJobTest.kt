package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class RepiCpuJobTest{
    @Test fun idleAndSmoke(){
        assertEquals("IDLE",RepiCpuJob.parse(JSONObject("""{"state":"IDLE","execution":"DISABLED"}""")).state)
        val j=JSONObject("""{"id":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","mode":"SMOKE","state":"SUCCEEDED","phase":"DONE","execution":"DISABLED","result":{"bars":360,"folds":3,"elapsed_ms":42,"data_kind":"SYNTHETIC"}}""")
        val r=RepiCpuJob.parse(j);assertNull(r.report);assertEquals(3,r.folds)
        j.put("execution","ENABLED")
        assertTrue(runCatching{RepiCpuJob.parse(j)}.isFailure)
    }
    @Test fun activeCannotContainResult(){
        val j=JSONObject("""{"id":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","mode":"SMOKE","state":"RUNNING","phase":"EVALUATING","execution":"DISABLED","result":{}}""")
        assertTrue(runCatching{RepiCpuJob.parse(j)}.isFailure)
    }
}
