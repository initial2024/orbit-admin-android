package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RepiStressStatusTest {
    private val id="a".repeat(64)
    private fun fixture():JSONObject {
        val scenarios=JSONArray()
        listOf(1.0,1.5,2.0).forEach{f->scenarios.put(JSONObject().put("factor",f).put("net",2.0-f).put("ema",2.0).put("hold",3.0).put("drawdown",4.0).put("beats_all",0))}
        val item=JSONObject().put("experiment_id",id).put("symbol","AAPL").put("folds",1)
            .put("stress_revision","b".repeat(64)).put("replay_revision","c".repeat(64)).put("scenarios",scenarios)
        return JSONObject().put("schema","repi.offline.stress.status.v1").put("execution","DISABLED")
            .put("qualification","EXPLORATORY_NOT_VALIDATED").put("independent_validation_windows",0)
            .put("baseline_observed_unix",1000).put("observed_unix",1001).put("eligible",1).put("completed",1)
            .put("items",JSONArray().put(item))
    }
    private fun baseline()=RepiOfflineResearchStatus(1000,1,1,0,1,1,1,0,252,
        listOf(RepiOfflineExperiment(id,"AAPL",252,1,1.0,2.0,3.0,4.0,1)))
    @Test fun acceptsExactBaselineAndCosts(){
        val s=RepiStressStatus.parse(fixture())
        assertTrue(s.matches(baseline()))
        assertEquals(listOf(1.0,0.5,0.0),s.items.single().scenarios.map{it.net})
        assertFalse(s.matches(baseline().copy(observed=1002)))
        assertFalse(s.matches(baseline().copy(items=listOf(baseline().items.single().copy(net=5.0)))))
    }
    @Test fun rejectsTradingAndFalseIndependence(){
        for((k,v) in listOf("execution" to "ENABLED","independent_validation_windows" to 1,"completed" to 2)){
            assertTrue(runCatching{RepiStressStatus.parse(fixture().put(k,v))}.isFailure)
        }
    }
    @Test fun rejectsWrongCostFactor(){
        val j=fixture()
        j.getJSONArray("items").getJSONObject(0).getJSONArray("scenarios").getJSONObject(1).put("factor",1.25)
        assertTrue(runCatching{RepiStressStatus.parse(j)}.isFailure)
    }
}
