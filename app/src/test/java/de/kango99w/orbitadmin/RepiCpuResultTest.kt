package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class RepiCpuResultTest{
    private fun fixture()=JSONObject("""{"schema":"repi.cpu.result-summary.v1","execution":"DISABLED","file":"run-001.json","result_sha256":"${"a".repeat(64)}","provenance":{"symbol":"NVDA","currency":"USD","product":"US_EQUITY","mode":"HISTORICAL","source":"fixture","input_sha256":"${"b".repeat(64)}","availability":"RETROSPECTIVE_CLOSE_TIME_ONLY"},"costs":{"fee_pct":0.1,"slippage_pct":0.1,"minimum_notional":1},"folds":[{"test_start":"2026-01-01T00:00:00+00:00","test_end":"2026-01-01T01:00:00+00:00","candidate":"LOGISTIC_V1","equity":11,"control":10,"hold":12,"drawdown_pct":5,"fees":0.1,"halted":false}],"summary":{"folds":1,"strictly_better":1,"mean_test_delta":1,"worst_test_drawdown_pct":5}}""")
    @Test fun resultIsSeparateAndRecomputesStatistics(){
        val r=RepiNativeParser.parse(fixture().toString())
        assertEquals("CPU_ONLY",r.mode)
        assertTrue(r.rows.isEmpty())
        assertEquals(1.0,r.cpuResult!!.delta,1e-9)
    }
    @Test fun incorrectSummaryAndOverlapsRejected(){
        val f=fixture()
        f.getJSONObject("summary").put("mean_test_delta",100)
        assertTrue(runCatching{RepiCpuResultParser.parse(f)}.isFailure)
        val g=fixture();g.getJSONArray("folds").put(g.getJSONArray("folds").getJSONObject(0))
        assertTrue(runCatching{RepiCpuResultParser.parse(g)}.isFailure)
        assertTrue(runCatching{RepiCpuResultParser.parse(fixture().put("execution","ENABLED"))}.isFailure)
    }
}
