package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BybitResearchSnapshotTest {
    private val now=1797043000L
    private fun fixture():JSONObject{
        fun group(n:Int,f:Int,o:Int):JSONObject{
            val scenarios=JSONArray()
            for((name,fee,slip) in listOf(Triple("LOW",5,2),Triple("MID",15,5),Triple("HIGH",30,10))){
                scenarios.put(JSONObject().put("scenario",name).put("assumed_fee_bps_per_side",fee).put("assumed_slippage_bps_per_side",slip).put("equal_asset_mean_model_bps_per_observation",-7.0).put("equal_asset_mean_always_long_bps_per_observation",-20.0).put("assets_positive_after_assumed_friction",0))
            }
            return JSONObject().put("eligible_assets",n).put("assessment_folds",f).put("assessment_observations",o).put("scenarios",scenarios)
        }
        return JSONObject().put("schema",BybitResearchSnapshot.SCHEMA).put("execution","DISABLED").put("scope","ASSIST_ONLY").put("observed_unix",now).put("cutoff_ms",1797037200000L).put("campaign_status","BLOCKED").put("candidate_count",51).put("attempted",22).put("saved",21).put("skipped",0).put("reserved_requests",82).put("request_ceiling",142).put("verified_datasets",21).put("training_status","EXPLORATORY").put("network_requests",0).put("new_independent_windows",0).put("private_account_data_used",false).put("groups",JSONObject().put("spot",group(3,9,1038)).put("linear",group(18,54,6228)))
    }
    @Test fun syncIsMonotonicAndBoundToSession(){
        val snap=BybitResearchSnapshot.parse(fixture(),now)
        val good=RepiApiUi(true,signedIn=true).withBybitRead(snap,false)
        assertEquals(snap,good.bybitReceipt)
        for(v in listOf(snap.copy(observed=now-1),snap.copy(saved=1),snap.copy(observed=now+1,campaign="READY"))){
            val guarded=good.withBybitRead(v,false)
            assertTrue(guarded.bybitSyncFailed)
            assertEquals(snap,guarded.bybitReceipt)
        }
        assertTrue(good.withBybitRead(null,true).bybitSyncFailed)
        assertNull(good.withBybitRead(null,false).bybitReceipt)
        assertNull(good.copy(signedIn=false).withBybitRead(snap,false).bybitReceipt)
    }
    @Test fun blockedAcquisitionCanHaveValidResearch(){
        val r=BybitResearchSnapshot.parse(fixture(),now)
        assertEquals(21,r.saved);assertEquals(63,r.groups.sumOf{it.folds});assertEquals(7266,r.groups.sumOf{it.observations})
    }
    @Test fun rejectsUnknownFieldOrEnabledExecution(){
        assertTrue(runCatching{BybitResearchSnapshot.parse(fixture().put("signal","BUY"),now)}.isFailure)
        assertTrue(runCatching{BybitResearchSnapshot.parse(fixture().put("execution","ENABLED"),now)}.isFailure)
    }
    @Test fun rejectsMismatchedCountersAndFuture(){
        for((k,v) in listOf("verified_datasets" to 20,"reserved_requests" to 83,"saved" to 22,"new_independent_windows" to 1)){
            assertTrue(k,runCatching{BybitResearchSnapshot.parse(fixture().put(k,v),now)}.isFailure)
        }
        assertTrue(runCatching{BybitResearchSnapshot.parse(fixture(),now-61)}.isFailure)
    }
    @Test fun rejectsCostScenarioChange(){
        val j=fixture();j.getJSONObject("groups").getJSONObject("spot").getJSONArray("scenarios").getJSONObject(0).put("assumed_fee_bps_per_side",15)
        assertTrue(runCatching{BybitResearchSnapshot.parse(j,now)}.isFailure)
    }
    @Test fun importedReportsMergeWithoutRemovingOtherSchema(){
        val r=BybitResearchSnapshot.parse(fixture(),now)
        val other=RepiOfflineResearchStatus(now,0,0,0,0,0,0,0,0,emptyList())
        assertEquals(RepiImportedReports(other,r),RepiImportedReports(offline=other).merge(RepiImportedReports(bybit=r)))
        assertEquals(RepiImportedReports(other,r),RepiImportedReports(bybit=r).merge(RepiImportedReports(offline=other)))
    }
    @Test fun unknownOrOversizeImportRejected(){
        assertTrue(runCatching{RepiImportedReports.read("""{"schema":"invalid"}""".byteInputStream())}.isFailure)
        assertTrue(runCatching{RepiImportedReports.read(ByteArray(256*1024+1){32}.inputStream())}.isFailure)
    }
}
