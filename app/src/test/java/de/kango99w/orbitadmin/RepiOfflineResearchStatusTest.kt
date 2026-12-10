package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class RepiOfflineResearchStatusTest{
    private fun fixture()=JSONObject("""{"schema":"repi.offline.research.status.v1","execution":"DISABLED","scope":"LOCAL_HISTORICAL_EXPLORATION","worker_state":"UNKNOWN","adjustment_verified":false,"point_in_time_verified":false,"independent_validation_windows":0,"observed_unix":1796900238,"planned":1,"completed":1,"pending":0,"completed_asset_folds":1,"distinct_completed_test_date_blocks":1,"inventory_verified_windows":1,"inventory_review_required":0,"inventory_verified_bars":252,"items":[{"experiment_id":"6741ee7ad5f5730308da9d581edc3311dbeeb33924eaad06c498f31d28f587bb","symbol":"AAPL","bars":252,"folds":1,"mean_net_return_pct":18.48,"mean_ema_control_return_pct":21.48,"mean_buy_hold_return_pct":21.48,"worst_drawdown_pct":3.78,"positive_folds":1}]}""")
    @Test fun overviewComparesEachExperimentNotPortfolioReturn(){
        val base=RepiOfflineResearchStatus.parse(fixture()).items.single()
        val rows=listOf(base,base.copy(net=-1.73,ema=-3.86,hold=8.56,drawdown=9.08),base.copy(net=1.09,ema=-.86,hold=10.49,drawdown=10.51))
        val v=offlineResearchOverview(rows)
        assertEquals(2,v.positive);assertEquals(2,v.beatsEma);assertEquals(0,v.beatsHold)
        assertEquals(10.51,v.worstDrawdown,0.0)
        assertEquals(0,offlineResearchOverview(emptyList()).positive)
    }
    @Test fun localImportRejectsOversizeTrailingAndWrongScope(){
        fun read(s:String)=RepiOfflineResearchStatus.readLocal(s.byteInputStream())
        val raw=fixture().toString()
        assertEquals(1,read(raw).completed)
        assertTrue(runCatching{read(raw+" {}")}.isFailure)
        assertTrue(runCatching{read(raw+" ".repeat(RepiOfflineResearchStatus.MAX_LOCAL_BYTES))}.isFailure)
        assertTrue(runCatching{read(fixture().put("execution","ENABLED").toString())}.isFailure)
        assertTrue(runCatching{RepiOfflineResearchStatus.readLocal(raw.byteInputStream()){error("CANCELLED")}}.isFailure)
    }
    @Test fun authenticatedRefreshRetainsLastReceiptOnlyOnTransientFailure(){
        val snap=RepiOfflineResearchStatus.parse(fixture())
        val start=RepiApiUi(true,signedIn=true,busy=true)
        val good=start.withOfflineRead(snap,"",true,1796902332)
        assertEquals(snap,good.offlineStatus);assertEquals(1796902332L,good.offlineCheckedAt);assertNull(good.offlineError)
        val failed=good.withOfflineRead(null,"HTTP_404",true,1796902400)
        assertEquals(snap,failed.offlineStatus);assertEquals(good.offlineCheckedAt,failed.offlineCheckedAt);assertEquals("HTTP_404",failed.offlineError)
        val old=good.withOfflineRead(snap.copy(observed=snap.observed-1),"",true,1796902400)
        assertEquals(snap,old.offlineStatus);assertEquals("STALE_RESPONSE",old.offlineError)
        val cleared=failed.withOfflineRead(null,"AUTH_REQUIRED",false,1796902500)
        assertNull(cleared.offlineStatus);assertNull(cleared.offlineCheckedAt);assertFalse(cleared.signedIn)
    }
    @Test fun parseReadOnlyReceipt(){
        val s=RepiOfflineResearchStatus.parse(fixture())
        assertEquals(1,s.completed);assertEquals(18.48,s.items.single().net,0.0)
    }
    @Test fun rejectFalseExecutionAndInconsistentCounts(){
        for(j in listOf(fixture().put("execution","ENABLED"),fixture().put("pending",1),fixture().put("worker_state","RUNNING"),fixture().put("independent_validation_windows",1))){
            assertTrue(runCatching{RepiOfflineResearchStatus.parse(j)}.isFailure)
        }
        val j=fixture();j.getJSONArray("items").getJSONObject(0).put("worst_drawdown_pct",-1)
        assertTrue(runCatching{RepiOfflineResearchStatus.parse(j)}.isFailure)
    }
}
