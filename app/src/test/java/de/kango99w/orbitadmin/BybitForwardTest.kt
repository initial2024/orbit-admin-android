package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BybitForwardTest {
    private val start=1797120000L
    private fun doc(done:Int=0):JSONObject {
        val rows=JSONArray()
        repeat(done){i->
            for(m in listOf("spot","linear")){
                rows.put(JSONObject().put("market",m).put("day",5*(i+1)).put("observations",360)
                    .put("baseline",-2.0).put("ridge",1.0))
            }
        }
        return JSONObject().put("schema","repi.forward.summary.v1").put("execution","DISABLED")
            .put("observed",start+done*432000L).put("start",start).put("reserved",done*18)
            .put("state",if(done==3)"COMPLETE" else "WAITING").put("results",rows).put("basis","MID_ORIGINAL_BP_NO_FUNDING")
    }
    private fun parse(obj:JSONObject)=BybitForward.parse(obj,start+1500000)
    @Test fun onlyCompletedPairs(){
        for(i in 0..3)assertEquals(i*2,parse(doc(i)).results.size)
        assertTrue(parse(doc().put("observed",start-60000)).results.isEmpty())
        assertEquals("REVIEW",parse(doc().put("state","REVIEW").put("reserved",2)).state)
    }
    @Test fun failClosed(){
        for(j in listOf(doc().put("account","unexpected"),doc().put("execution","ENABLED"),
            doc(1).put("observed",start),doc(2).put("reserved",0),doc(3).put("state","WAITING"),
            doc().put("reserved",54),doc(1).put("results",JSONArray()),
            doc(1).apply{getJSONArray("results").getJSONObject(1).put("market","spot")},
            doc(1).apply{getJSONArray("results").getJSONObject(0).put("ridge","1.2")})){
            assertTrue(runCatching{parse(j)}.isFailure)
        }
    }
    @Test fun preservesPastResultsAndClearsOnSessionLoss(){
        val old=parse(doc(1))
        val ui=RepiApiUi(true,true).withForward(old,false)
        val altered=parse(doc(2).apply{getJSONArray("results").getJSONObject(0).put("ridge",0)})
        for(stale in listOf(parse(doc()),altered)){
            val guarded=ui.withForward(stale,false)
            assertTrue(guarded.forwardFailed)
            assertEquals(old,guarded.forward)
        }
        assertEquals(4,ui.withForward(parse(doc(2)),false).forward!!.results.size)
        assertNull(ui.copy(signedIn=false).withForward(old,true).forward)
        assertNull(ui.withForward(null,false).forward)
    }
}
