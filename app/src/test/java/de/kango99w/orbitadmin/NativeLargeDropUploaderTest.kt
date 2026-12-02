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
 @Test fun cancellationStopsRetryBeforeAnotherNetworkRequest(){
    var allowed=true;var calls=0
    assertThrows(java.io.IOException::class.java){
        NativeTransferChunkRetry.run({allowed},{allowed=false}){calls++;throw java.net.SocketTimeoutException()}
    }
    assertEquals(1,calls)
 }
}
