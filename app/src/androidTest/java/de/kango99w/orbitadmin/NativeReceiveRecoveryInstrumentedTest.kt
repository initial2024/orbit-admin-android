package de.kango99w.orbitadmin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import org.json.JSONObject
import org.json.JSONArray
import java.security.MessageDigest
import java.util.Base64

@RunWith(AndroidJUnit4::class)
class NativeReceiveRecoveryInstrumentedTest {
 @Test fun ambiguousCommitRetainsOriginalLeaseAndNeverOpensPlaintextUntilConfirmed(){
    val context=ApplicationProvider.getApplicationContext<Context>()
    val store=NativeTransferCheckpointStore(context,receiving=true)
    val key=ByteArray(32){3}
    val link=NativeLargeDropReceiver.Link("q".repeat(32),key)
    val owner=NativeLargeDropReceiver.recoveryOwner(link)
    val token="b".repeat(43)
    val plain=byteArrayOf(6,7,8)
    val hash=Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(plain))
    val manifest=JSONObject().put("v",2).put("name","fixture.bin").put("size",plain.size)
        .put("chunk_size",NativeLargeDropReceiver.CHUNK).put("chunk_count",1).put("chunk_plain_sha256",JSONArray().put(hash))
    val packet=NativeLargeDropUploader.encrypt(plain,link.id,key,"chunk",0,1)
    val mp=NativeLargeDropUploader.encrypt(manifest.toString().toByteArray(),link.id,key,"manifest")
    assertTrue(store.clearAll())
    try{
        assertTrue(store.begin(owner,plain.size.toLong()))
        store.seal(owner,NativeTransferCheckpointStore.Record(link.id,token,key,System.currentTimeMillis()+600000,
            plain.size.toLong(),listOf(store.writePacket(owner,0,packet)),store.writePacket(owner,13,mp)))
        fun prepare()=NativeLargeDropReceiver.prepare(NativeLargeDropReceiver.Link(link.id,key.copyOf()),{true},store)
        var calls=0
        var outputs=0
        assertFalse(NativeLargeDropReceiver.saveRecoverable(prepare(),store,{true},{_,_->},
            {outputs++;ByteArrayOutputStream()},{id,t->
                assertEquals(link.id,id);assertEquals(token,t);calls++
                throw java.io.IOException("simulated lost response")
            }))
        assertEquals(0,outputs)
        val uncertain=requireNotNull(store.load(owner))
        assertTrue(uncertain.finalizing);assertFalse(uncertain.committed);uncertain.wipe()
        val out=ByteArrayOutputStream()
        assertTrue(NativeLargeDropReceiver.saveRecoverable(prepare(),store,{true},{_,_->},
            {outputs++;out},{id,t->assertEquals(link.id,id);assertEquals(token,t);calls++;true}))
        assertEquals(2,calls);assertEquals(1,outputs);assertArrayEquals(plain,out.toByteArray())
        assertFalse(store.hasAny())
    }finally{store.clearAll();key.fill(0);packet.fill(0);mp.fill(0)}
 }
 @Test fun countedDownloadCanBeSavedFromEncryptedCheckpointAfterStoreReopenWithoutNetwork(){
    val context=ApplicationProvider.getApplicationContext<Context>()
    val store=NativeTransferCheckpointStore(context,receiving=true)
    val key=ByteArray(32){9}
    val link=NativeLargeDropReceiver.Link("z".repeat(32),key)
    val owner=NativeLargeDropReceiver.recoveryOwner(link)
    val token="a".repeat(43)
    val plain=byteArrayOf(1,2,3,4,5)
    val hash=Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(plain))
    val manifest=JSONObject().put("v",2).put("name","fixture.bin").put("size",plain.size)
        .put("chunk_size",NativeLargeDropReceiver.CHUNK).put("chunk_count",1).put("chunk_plain_sha256",JSONArray().put(hash))
    val packet=NativeLargeDropUploader.encrypt(plain,link.id,key,"chunk",0,1)
    val mp=NativeLargeDropUploader.encrypt(manifest.toString().toByteArray(),link.id,key,"manifest")
    assertTrue(store.clearAll())
    try{
        assertTrue(store.begin(owner,plain.size.toLong()))
        val r=NativeTransferCheckpointStore.Record(link.id,token,key,System.currentTimeMillis()+600000,
            plain.size.toLong(),listOf(store.writePacket(owner,0,packet)),store.writePacket(owner,13,mp),true,true)
        store.seal(owner,r)
        val reopened=NativeTransferCheckpointStore(context,receiving=true)
        val wrong=NativeLargeDropReceiver.Link(link.id,ByteArray(32){8})
        assertNull(reopened.load(NativeLargeDropReceiver.recoveryOwner(wrong)))
        assertNull(NativeTransferCheckpointStore(context).load(owner))
        val parsed=NativeLargeDropReceiver.prepare(NativeLargeDropReceiver.Link(link.id,key.copyOf()),{true},reopened)
        assertTrue(parsed.resumed)
        // Force output failure after the locally persisted counted state.
        assertFalse(NativeLargeDropReceiver.saveRecoverable(parsed,reopened,{true},{_,_->},{null}))
        val retained=requireNotNull(reopened.load(owner))
        assertTrue(retained.committed);retained.wipe()
        val retry=NativeLargeDropReceiver.prepare(NativeLargeDropReceiver.Link(link.id,key.copyOf()),{true},reopened)
        val out=ByteArrayOutputStream()
        assertTrue(NativeLargeDropReceiver.saveRecoverable(retry,reopened,{true},{_,_->},{out}))
        assertArrayEquals(plain,out.toByteArray())
        assertFalse(reopened.hasAny())
    }finally{store.clearAll();key.fill(0);packet.fill(0);mp.fill(0)}
 }
}
