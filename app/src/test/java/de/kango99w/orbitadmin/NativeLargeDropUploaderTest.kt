package de.kango99w.orbitadmin
import org.junit.Assert.*
import org.junit.Test
class NativeLargeDropUploaderTest {
 @Test fun encryptionCompatibleWithReceiverAndBoundToIdentity(){
    val id="a".repeat(32);val key=ByteArray(32){7};val data=byteArrayOf(1,2,3)
    val packet=NativeLargeDropUploader.encrypt(data,id,key,"chunk",0,1)
    assertArrayEquals(data,NativeLargeDropReceiver.decrypt(packet,NativeLargeDropReceiver.Link(id,key),"chunk",0,1))
    assertThrows(Exception::class.java){NativeLargeDropReceiver.decrypt(packet,NativeLargeDropReceiver.Link(id,key),"chunk",1,1)}
 }
 @Test fun boundedSelectionRejectsUnknownSize(){
    fun src(n:Long)=NativeLargeDropUploader.Source("file",n){null}
    assertNull(NativeLargeDropUploader.total(listOf(src(-1))))
    assertNull(NativeLargeDropUploader.total(listOf(src(100L*1048576),src(1))))
    assertEquals(5L,NativeLargeDropUploader.total(listOf(src(2),src(3))))
    assertEquals(".._x",NativeLargeDropUploader.safeName("../x"))
 }
 @Test fun chunkRetryIsBoundedAndDoesNotRetryAuthorizationOrIntegrityFailures(){
    var calls=0
    val result=NativeTransferChunkRetry.run({true},{}) {
        calls++
        if(calls<3)throw java.net.SocketTimeoutException()
        204
    }
    assertEquals(204,result);assertEquals(3,calls)
    for(status in listOf(401,403,404,409,413,429)){
        calls=0
        assertThrows(NativeTransferChunkRetry.HttpFailure::class.java){
            NativeTransferChunkRetry.run({true},{}){calls++;throw NativeTransferChunkRetry.HttpFailure(status)}
        }
        assertEquals(1,calls)
    }
    calls=0
    assertThrows(java.io.IOException::class.java){
        NativeTransferChunkRetry.run({true},{}){calls++;throw java.io.IOException("TRANSFER_HASH")}
    }
    assertEquals(1,calls)
    calls=0
    assertThrows(NativeTransferChunkRetry.HttpFailure::class.java){
        NativeTransferChunkRetry.run({true},{}){calls++;throw NativeTransferChunkRetry.HttpFailure(503)}
    }
    assertEquals(3,calls)
 }
 @Test fun uploadedStatusRequiresExactBoundedUniqueIndexes(){
    fun status(vararg indexes:Any)=org.json.JSONObject().put("status","uploading").put("expires_at",123456L)
        .put("chunk_count",3).put("uploaded",org.json.JSONArray(indexes.toList()))
    assertEquals(setOf(0,2),NativeLargeDropUploader.uploadedIndexes(status(0,2),123456L,3))
    assertEquals(emptySet<Int>(),NativeLargeDropUploader.uploadedIndexes(status(),123456L,3))
    for(invalid in listOf(status(0,0),status(3),status(-1),status(0.5),status("1"),status(0,1,2,3),
       status(0).put("expires_at",123457L),status(0).put("chunk_count",4),status(0).put("status","ready"))){
        assertThrows(java.io.IOException::class.java){NativeLargeDropUploader.uploadedIndexes(invalid,123456L,3)}
    }
 }
 @Test fun finalizingCheckpointOnlyRecoversConfirmedMatchingReadyFile(){
    val now=100000L
    val id="a".repeat(32)
    val r=NativeTransferCheckpointStore.Record(id,"b".repeat(43),ByteArray(32),now+60000,
        10L,listOf("c".repeat(43)),"d".repeat(43),true)
    val ready=OwnedTransfer(id,now-1000,r.expires,"ready",r.total,1,1,1)
    fun decide(record:NativeTransferCheckpointStore.Record,row:OwnedTransfer?,at:Long=now)=
        NativeLargeDropUploader.recoveryAction(record,row,at)
    assertEquals(NativeLargeDropUploader.RecoveryAction.RECOVER_LINK,decide(r,ready))
    assertEquals(NativeLargeDropUploader.RecoveryAction.WAIT,decide(r,ready.copy(status="uploading")))
    assertEquals(NativeLargeDropUploader.RecoveryAction.RESUME,decide(r.copy(finalizing=false),ready.copy(status="uploading")))
    assertEquals(NativeLargeDropUploader.RecoveryAction.DENY,decide(r.copy(finalizing=false),ready))
    for(row in listOf(null,ready.copy(id="x".repeat(32)),ready.copy(size=11),ready.copy(expires=r.expires+1),
        ready.copy(chunks=2),ready.copy(uploaded=0),ready.copy(downloads=0),ready.copy(status="unknown"))){
        assertEquals(NativeLargeDropUploader.RecoveryAction.DENY,decide(r,row))
    }
    assertEquals(NativeLargeDropUploader.RecoveryAction.DENY,decide(r,ready,r.expires))
    r.wipe()
 }
 @Test fun cancellationStopsRetryBeforeAnotherNetworkRequest(){
    var allowed=true;var calls=0
    assertThrows(java.io.IOException::class.java){
        NativeTransferChunkRetry.run({allowed},{allowed=false}){calls++;throw java.net.SocketTimeoutException()}
    }
    assertEquals(1,calls)
 }
}
