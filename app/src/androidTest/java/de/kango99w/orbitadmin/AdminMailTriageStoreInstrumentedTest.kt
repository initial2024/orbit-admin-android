package de.kango99w.orbitadmin

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import android.content.Context

@RunWith(AndroidJUnit4::class)
class AdminMailTriageStoreInstrumentedTest {
    @Test fun encryptedRulesSurviveReopenAndRemainOwnerScoped(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val store=AdminMailTriageStore(context)
        val owner="triage-test-a"
        val other="triage-test-b"
        val box="aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val id="cccccccc-bbbb-cccc-dddd-eeeeeeeeeeee"
        try{
            assertTrue(store.clearAll())
            val epoch=store.epoch()
            val initial=store.load(owner,epoch)!!
            val next=initial.mark(box,id,true)!!.block("sender@example.com",true)!!
            assertTrue(store.save(owner,epoch,next,initial))
            assertFalse(store.save(owner,epoch,initial,initial))
            assertEquals(next,AdminMailTriageStore(context).load(owner,0L))
            assertEquals(AdminMailTriage(),store.load(other,epoch))
            store.invalidate()
            assertNull(store.load(owner,epoch))
            assertFalse(store.save(owner,epoch,initial,next))
            val updated=store.load(owner,store.epoch())!!.block("sender@example.com",false)!!
            assertTrue(store.save(owner,store.epoch(),updated,next))
            assertTrue(updated.isSpam(box,id,"sender@example.com"))
            assertFalse(updated.isSpam(box,"dddddddd-bbbb-cccc-dddd-eeeeeeeeeeee","sender@example.com"))
        }finally{store.clearAll()}
    }
}
