package de.kango99w.orbitadmin

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.*
import org.junit.Test

class NativeMailQrDecoderTest {
    @Test fun syntheticQrDecodesWithoutNetwork() {
        val expected="https://example.test/verify?code=012345"
        val matrix=QRCodeWriter().encode(expected,BarcodeFormat.QR_CODE,256,256)
        val pixels=IntArray(256*256) { i -> if(matrix.get(i%256,i/256)) 0xff000000.toInt() else -1 }
        assertEquals(expected,NativeMailQrDecoder.decodePixels(256,256,pixels))
    }
    @Test fun invertedQrDecodesWithoutNetwork() {
        val expected="https://example.test/verify?code=654321"
        val matrix=QRCodeWriter().encode(expected,BarcodeFormat.QR_CODE,256,256)
        val pixels=IntArray(256*256) { i -> if(matrix.get(i%256,i/256)) -1 else 0xff000000.toInt() }
        assertEquals(expected,NativeMailQrDecoder.decodePixels(256,256,pixels))
    }
    @Test fun rejectsInvalidDimensionsAndBlankImage() {
        assertNull(NativeMailQrDecoder.decodePixels(1601,1,IntArray(1601)))
        assertNull(NativeMailQrDecoder.decodePixels(10,10,IntArray(3)))
        assertNull(NativeMailQrDecoder.decodePixels(32,32,IntArray(1024){-1}))
    }
}
