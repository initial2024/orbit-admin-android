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
}
