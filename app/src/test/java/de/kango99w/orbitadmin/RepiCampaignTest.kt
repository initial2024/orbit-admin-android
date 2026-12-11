package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class RepiCampaignTest {
    @Test fun failedOrOlderReadRetainsVerifiedReceiptWithoutClaimingCurrentStatus(){
        val s=RepiCampaign("WAITING",true,0,0,1000,990,4600,87400,emptyList(),emptyList(),280,3600,280)
        val state=RepiApiUi(configured=true,signedIn=true,busy=true,campaign=s)
        val failed=state.withCampaignRead(null,"HTTP_503",true,1010)
        assertEquals(s,failed.campaign)
        assertEquals("HTTP_503",failed.campaignError)
        assertEquals(1010L,failed.campaignCheckedAt)
        assertFalse(failed.busy)
        val older=failed.withCampaignRead(s.copy(observed=999),"",true,1020)
        assertEquals(s,older.campaign)
        assertEquals("STALE_RESPONSE",older.campaignError)
        val recovered=older.withCampaignRead(s.copy(observed=1030),"",true,1030)
        assertEquals(1030L,recovered.campaign?.observed)
        assertNull(recovered.campaignError)
        val lost=recovered.withCampaignRead(s,"AUTH_REQUIRED",false,1040)
        assertFalse(lost.signedIn)
        assertNull(lost.campaign)
        assertNull(lost.campaignError)
        assertNull(lost.campaignCheckedAt)
        assertEquals("NETWORK_OR_RESPONSE_ERROR",state.withCampaignRead(null,"untrusted text",true,1010).campaignError)
    }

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
    @Test fun hourlyMonitorBeyondLegacyLimit(){
        val a=org.json.JSONArray();val r=org.json.JSONArray()
        for(i in 0 until 113){
            a.put(JSONObject().put("symbol","S"+i).put("state","SAVED").put("at_unix",1000+i))
            r.put(JSONObject().put("symbol","S"+i).put("bars",479).put("folds",4).put("policy_returns",JSONObject().put("CASH",0)))
        }
        val j=JSONObject().put("schema","repi.campaign.dashboard.v1").put("execution","DISABLED").put("state","WAITING")
            .put("worker_active",true).put("completed_symbols",113).put("bars",113*479).put("observed_unix",1200)
            .put("updated_unix",1100).put("next_unix",800).put("target_cap",280).put("pending_symbols",167)
            .put("capacity",JSONObject().put("minimum_interval_seconds",3600)).put("attempts",a).put("results",r)
        val s=RepiCampaign.parse(j)
        assertEquals(280,s.targetCap);assertEquals(113,s.completed);assertEquals(167,s.pending)
        assertEquals(3600,s.intervalSeconds);assertEquals(100L,s.updateAgeSeconds(1200));assertTrue(s.overdue(1200))
        assertTrue(s.receiptFresh(1200))
        assertTrue(runCatching{RepiCampaign.parse(j.put("pending_symbols",168))}.isFailure)
    }
    @Test fun progressCountsSeparateFailuresAndUnknownCurrentWorker(){
        val attempts=listOf(RepiCampaignAttempt("AAPL","SAVED",900,""),
            RepiCampaignAttempt("MU","BLOCKED",910,"TIMEOUT"),
            RepiCampaignAttempt("QQQ","ATTEMPTED",920,""))
        val s=RepiCampaign("WAITING",true,1,479,1000,990,1500,3000,attempts,emptyList(),280,3600,277)
        assertEquals(1,s.failedAttempts)
        assertEquals(2,s.finishedAttempts)
        assertEquals(1,s.unresolvedAttempts)
        assertEquals("1/280 · 失败 1",s.completionLabel())
        assertEquals("读取时检测到进程锁",s.workerLabel(1000))
        assertEquals("当前进程未知（旧回执）",s.workerLabel(1121))
        assertEquals("当前进程未知（旧回执）",s.workerLabel(999))
    }
}
