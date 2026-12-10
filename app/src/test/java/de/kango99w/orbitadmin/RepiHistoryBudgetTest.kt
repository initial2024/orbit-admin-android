package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class RepiHistoryBudgetTest {
    @Test fun verifiesMonthlyReceipt(){
        val raw="""{"schema":"repi.history.budget.monitor.v1","execution":"DISABLED","state":"READY","month":"2026-12","monthly_limit":200000,"daily_limit":16000,"free_reserve":50000,"target_windows":159,"monthly_reserved":2000,"daily_reserved":2000,"last_reported_free_bars":248800,"completed_windows":2,"bars":506,"remaining_plan_max_bars":78500}"""
        val x=RepiHistoryBudget.parse(JSONObject(raw))
        assertNull(x.observedAt)
        assertEquals(1796860800L,RepiHistoryBudget.parse(JSONObject(raw).put("observed_unix",1796860800L)).observedAt)
        assertTrue(runCatching{RepiHistoryBudget.parse(JSONObject(raw).put("observed_unix",-1))}.isFailure)
        assertEquals(2000,x.reserved);assertEquals(248800,x.free);assertEquals(78500,x.pendingBudget)
        assertTrue(runCatching{RepiHistoryBudget.parse(JSONObject(raw).put("remaining_plan_max_bars",80000))}.isFailure)
        assertTrue(runCatching{RepiHistoryBudget.parse(JSONObject(raw).put("execution","ENABLED"))}.isFailure)
        assertTrue(runCatching{RepiHistoryBudget.parse(JSONObject(raw).put("monthly_reserved",200001))}.isFailure)
    }
}
