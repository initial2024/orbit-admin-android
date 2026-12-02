package de.kango99w.orbitadmin

import android.graphics.Bitmap
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class NativeMailQrDecoderInstrumentedTest {
    private fun imageUri(value:String,format:Bitmap.CompressFormat,mime:String):String {
        val matrix=QRCodeWriter().encode(value,BarcodeFormat.QR_CODE,256,256)
        val pixels=IntArray(256*256){i->if(matrix.get(i%256,i/256)) 0xff000000.toInt() else -1}
        val bitmap=Bitmap.createBitmap(pixels,256,256,Bitmap.Config.ARGB_8888)
        val buffer=ByteArrayOutputStream()
        try { assertTrue(bitmap.compress(format,95,buffer)) } finally { bitmap.recycle() }
        return "data:image/$mime;base64,"+Base64.encodeToString(buffer.toByteArray(),Base64.NO_WRAP)
    }
    private fun entries(vararg values:String)=JSONArray().apply{
        values.forEach{put(JSONObject().put("data_uri",it))}
    }
    @Test fun decodesActualPngAndJpegAndDeduplicates() {
        val value="https://example.test/confirm?code=012345"
        val png=imageUri(value,Bitmap.CompressFormat.PNG,"png")
        val jpeg=imageUri(value,Bitmap.CompressFormat.JPEG,"jpeg")
        assertEquals(listOf(value),NativeMailQrDecoder.decode(entries(png,jpeg,png)))
    }
    @Test fun rejectsRemoteMalformedAndMismatchedImages() {
        val png=imageUri("fixture",Bitmap.CompressFormat.PNG,"png")
        assertTrue(NativeMailQrDecoder.decode(entries("https://example.test/qr.png","data:image/png;base64,AA==",png.replace("image/png","image/jpeg"))).isEmpty())
    }
    @Test fun honorsImageCountBound() {
        val png=imageUri("fixture",Bitmap.CompressFormat.PNG,"png")
        assertTrue(NativeMailQrDecoder.decode(entries("bad","bad","bad",png)).isEmpty())
    }
}
