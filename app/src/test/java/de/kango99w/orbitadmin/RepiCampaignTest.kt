package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class RepiCampaignTest {
    @Test fun staleAndInconsistentReceiptsNeverClaimLiveExecution(){
        val s=RepiCampaign("RUNNING",true,0,0,1000,null,null,null,emptyList(),emptyList())
        assertTrue(s.receiptFresh(1120))
        assertFalse(s.receiptFresh(1121))
        assertFalse(s.receiptFresh(999))
        assertEquals("回执已过期或设备时间异常",s.statusLabel(1121))
        assertEquals("运行状态未获进程确认",s.copy(active=false).statusLabel(1000))
        assertEquals("等待下一时段",s.copy(state="WAITING").statusLabel(1000))
    }
    @Test fun parseActualReceiptShape(){
        val raw="""{"schema":"repi.campaign.dashboard.v1","execution":"DISABLED","state":"WAITING","worker_active":true,"completed_symbols":1,"bars":479,"observed_unix":1767225600,"attempts":[{"symbol":"AAPL","state":"SAVED","at_unix":1767225590}],"results":[{"symbol":"AAPL","bars":479,"folds":4,"policy_returns":{"CASH":0,"TREND_FILTER":-2}}]}"""
        val j=JSONObject(raw);val s=RepiCampaign.parse(j)
        assertEquals(1,s.completed);assertTrue(s.active);assertEquals(479,s.bars)
        assertEquals(-2.0,s.results.single().returns["TREND_FILTER"]!!,0.0)
        assertTrue(runCatching{RepiCampaign.parse(j.put("bars",480))}.isFailure)
        assertTrue(runCatching{RepiCampaign.parse(JSONObject(raw).put("execution","ENABLED"))}.isFailure)
    }
}
