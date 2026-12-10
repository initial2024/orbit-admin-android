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
    @Test fun progressAndInterruptedHistory(){
        val j=JSONObject("""{"id":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","mode":"SMOKE","state":"RUNNING","phase":"EVALUATING","execution":"DISABLED","folds_done":2,"folds_total":3}""")
        assertEquals(2,RepiCpuJob.parse(j).done)
        j.put("folds_done",4)
        assertTrue(runCatching{RepiCpuJob.parse(j)}.isFailure)
        val list=JSONObject("""{"execution":"DISABLED","jobs":[{"id":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","mode":"HISTORY","state":"FAILED","execution":"DISABLED","created_at":1}]}""")
        assertEquals("FAILED",RepiCpuJobSummary.parseList(list).single().state)
        list.getJSONArray("jobs").put(list.getJSONArray("jobs").getJSONObject(0))
        assertTrue(runCatching{RepiCpuJobSummary.parseList(list)}.isFailure)
    }
    @Test fun exactSimulationCostProtocol(){
        val c=RepiSimulationCosts(15,8,100)
        assertEquals(c,RepiSimulationCosts.parse(c.json()))
        assertTrue(runCatching{RepiSimulationCosts.parse(c.json().put("fee_bps",true))}.isFailure)
        assertTrue(runCatching{RepiSimulationCosts(1001,0,0)}.isFailure)
    }
    @Test fun inventoryQueueIsBoundedAndOptional(){
        val j=JSONObject().put("state","READY").put("datasets",12).put("pending",4).put("auto_succeeded",8).put("auto_failed",0).put("auto_cancelled",0).put("next_eligible_at",1796860800L)
        assertEquals(4,RepiAutoQueue.parse(j).pending)
        assertTrue(runCatching{RepiAutoQueue.parse(JSONObject(j.toString()).put("pending",13))}.isFailure)
        assertTrue(runCatching{RepiAutoQueue.parse(JSONObject(j.toString()).put("datasets",129))}.isFailure)
        assertTrue(runCatching{RepiAutoQueue.parse(JSONObject(j.toString()).put("pending","4"))}.isFailure)
        assertTrue(runCatching{RepiAutoQueue.parse(JSONObject(j.toString()).put("next_eligible_at",JSONObject.NULL))}.isFailure)
        val legacy=JSONObject().put("execution","DISABLED").put("available",true).put("enabled",true).put("interval_seconds",86400).put("last_started_at",JSONObject.NULL).put("costs",RepiSimulationCosts().json())
        assertNull(RepiAutoStatus.parse(legacy).queue)
        assertEquals(12,RepiAutoStatus.parse(legacy.put("queue",j)).queue?.datasets)
    }
    @Test fun automaticResearchStatus(){
        val j=JSONObject().put("execution","DISABLED").put("available",true).put("enabled",true).put("interval_seconds",86400).put("last_started_at",JSONObject.NULL).put("costs",RepiSimulationCosts().json())
        assertTrue(RepiAutoStatus.parse(j).enabled)
        j.put("interval_seconds",3600).put("daily_limit",24).put("started_last_24h",3)
        assertEquals(24,RepiAutoStatus.parse(j).dailyLimit)
        assertEquals(3,RepiAutoStatus.parse(j).startedLast24h)
        j.put("started_last_24h",25)
        assertTrue(runCatching{RepiAutoStatus.parse(j)}.isFailure)
        j.put("started_last_24h",3)
        j.put("available",false)
        assertTrue(runCatching{RepiAutoStatus.parse(j)}.isFailure)
    }
}
