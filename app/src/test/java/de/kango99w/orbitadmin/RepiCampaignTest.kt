package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class RepiCampaignTest {
    @Test fun parseActualReceiptShape(){
        val raw="""{"schema":"repi.campaign.dashboard.v1","execution":"DISABLED","state":"WAITING","worker_active":true,"completed_symbols":1,"bars":479,"observed_unix":1767225600,"attempts":[{"symbol":"AAPL","state":"SAVED","at_unix":1767225590}],"results":[{"symbol":"AAPL","bars":479,"folds":4,"policy_returns":{"CASH":0,"TREND_FILTER":-2}}]}"""
        val j=JSONObject(raw);val s=RepiCampaign.parse(j)
        assertEquals(1,s.completed);assertTrue(s.active);assertEquals(479,s.bars)
        assertEquals(-2.0,s.results.single().returns["TREND_FILTER"]!!,0.0)
        assertTrue(runCatching{RepiCampaign.parse(j.put("bars",480))}.isFailure)
        assertTrue(runCatching{RepiCampaign.parse(JSONObject(raw).put("execution","ENABLED"))}.isFailure)
    }
}
