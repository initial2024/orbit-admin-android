package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import org.json.JSONObject

class RepiPaperControlTest {
    private fun fixture(n:Int=100):RepiPaperRun{
        val bars=List(n){i->
            val p=100.0+i*0.1+kotlin.math.sin(i/6.0)*5
            RepiCandle(Instant.EPOCH.plusSeconds(i*60L),p,p,p,p,100.0)
        }
        val cfg=RepiPaperEngine.Config(feePct=0.1,slippagePct=0.1,minimumNotional=0.0)
        return RepiPaperRun("SYNTHETIC","fixture","DEMO","VIRTUAL",bars,cfg,RepiPaperEngine.run(bars,cfg))
    }
    @Test fun insufficientSamplesAndRepeatedHoldoutAreRejected(){
        val c=RepiPaperControl()
        assertTrue(runCatching{c.review(fixture(40))}.isFailure)
        val r=fixture()
        val reviewed=c.review(r)
        assertEquals(1,reviewed.reviews.size)
        assertEquals(1,reviewed.active.id)
        assertTrue(runCatching{reviewed.review(r)}.isFailure)
        assertTrue(runCatching{c.promote()}.isFailure)
    }
    @Test fun confirmedPromotionAndRollbackAppendWithoutRewritingHistory(){
        val c=RepiPaperControl(reviews=listOf(RepiPaperReview(1,"fixture","SYNTHETIC",5,1.0,0.5,0.0,true,"fixture")))
        val next=c.promote()
        assertEquals(5,next.active.fast)
        assertEquals(7,next.revisions.first().fast)
        assertTrue(runCatching{next.promote()}.isFailure)
        val back=next.rollback(1)
        assertEquals(3,back.active.id)
        assertEquals(7,back.active.fast)
        assertEquals("ROLLBACK_TO:1",back.active.reason)
        assertEquals(next.reviews,back.reviews)
        assertEquals(3,back.json().getJSONArray("revisions").length())
    }
    @Test fun failedCandidateAndVersionCapCannotPromote(){
        val bad=RepiPaperReview(1,"fixture","SYNTHETIC",5,1.0,-0.1,0.0,false,"rejected")
        assertTrue(runCatching{RepiPaperControl(reviews=listOf(bad)).promote()}.isFailure)
        val full=RepiPaperControl(revisions=List(12){i->RepiPaperRevision(i+1,null,7,"fixture")})
        assertTrue(runCatching{full.rollback(1)}.isFailure)
    }
    @Test fun exportContainsAutomaticSummaryAndVersionHistory(){
        val r=fixture()
        val c=RepiPaperControl().review(r)
        val doc=JSONObject(RepiPaperRun.bundle(listOf(r),c))
        assertEquals("DISABLED",doc.getString("execution"))
        assertEquals(1,doc.getJSONObject("governance").getJSONArray("reviews").length())
        assertTrue(doc.getJSONArray("runs").getJSONObject(0).getJSONArray("auto_summary").length()>1)
        assertTrue(RepiPaperSummary.summarize(r).any{it.contains("合成")})
    }
    @Test fun checkpointExportAndRestoreOnlyImportSafeConfiguration(){
        val control=RepiPaperControl(reviews=listOf(RepiPaperReview(1,"fixture","SYNTHETIC",5,1.0,0.5,0.0,true,"fixture"))).promote()
        val checkpoints=RepiPaperCheckpointParser.parse(control.checkpointBundle())
        assertEquals(2,checkpoints.size)
        val restored=RepiPaperControl().restore(checkpoints.last())
        assertEquals(5,restored.active.fast)
        assertTrue(restored.reviews.isEmpty())
        assertTrue(runCatching{restored.promote()}.isFailure)
        assertTrue(runCatching{RepiPaperCheckpointParser.parse(control.checkpointBundle().replace("DISABLED","ENABLED"))}.isFailure)
        assertTrue(runCatching{RepiPaperCheckpointParser.parse(control.checkpointBundle().replace("\"fast\":5","\"fast\":100"))}.isFailure)
        assertTrue(runCatching{RepiPaperControl().review(fixture().copy(revision=2))}.isFailure)
    }
}
