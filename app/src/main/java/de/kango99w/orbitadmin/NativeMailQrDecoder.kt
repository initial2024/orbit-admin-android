package de.kango99w.orbitadmin

import android.graphics.BitmapFactory
import android.util.Base64
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.json.JSONArray

/** Decode only bounded, embedded image bytes. No browser, remote fetch, or automatic navigation. */
object NativeMailQrDecoder {
    private const val MAX_BYTES = 256 * 1024
    private const val MAX_DIMENSION = 4096
    private const val MAX_DECODE_DIMENSION = 1600
    private val pngSignature = byteArrayOf(-119,80,78,71,13,10,26,10)
    private val uri = Regex("^data:image/(png|jpeg);base64,([A-Za-z0-9+/]+={0,2})$", RegexOption.IGNORE_CASE)

    fun decodePixels(width: Int, height: Int, pixels: IntArray): String? {
        if (width !in 1..MAX_DECODE_DIMENSION || height !in 1..MAX_DECODE_DIMENSION ||
            pixels.size != width * height) return null
        return try {
            val source = RGBLuminanceSource(width, height, pixels)
            val result = try {
                QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)))
            } catch (_: com.google.zxing.ReaderException) {
                // Dark-theme/inverted QR images use the same bounded pixel buffer.
                QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source.invert())))
            }
            result.text?.takeIf { it.isNotBlank() && it.length <= 4096 &&
                it.none { ch -> (ch.isISOControl() && ch != '\n' && ch != '\t') || Character.getType(ch) == Character.FORMAT.toInt() } }
        } catch (_: Exception) { null }
    }

    fun decode(images: JSONArray?): List<String> {
        if (images == null) return emptyList()
        val results = linkedSetOf<String>()
        for (i in 0 until minOf(images.length(),3)) {
            val entry = images.optJSONObject(i) ?: continue
            val raw = entry.optString("data_uri")
            if (raw.length > 349580) continue
            val match = uri.matchEntire(raw) ?: continue
            val bytes = try { Base64.decode(match.groupValues[2], Base64.NO_WRAP) }
                catch (_: IllegalArgumentException) { continue }
            if (bytes.isEmpty() || bytes.size > MAX_BYTES) continue
            val png = bytes.size >= pngSignature.size &&
                pngSignature.indices.all { bytes[it] == pngSignature[it] }
            val jpeg = bytes.size >= 4 && bytes[0] == (-1).toByte() &&
                bytes[1] == (-40).toByte() && bytes[2] == (-1).toByte()
            if (!(match.groupValues[1].equals("png",true) && png) &&
                !(match.groupValues[1].equals("jpeg",true) && jpeg)) continue
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            try {
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                if (bounds.outWidth !in 1..MAX_DIMENSION || bounds.outHeight !in 1..MAX_DIMENSION) continue
                var sample = 1
                while (maxOf(bounds.outWidth,bounds.outHeight)/sample > MAX_DECODE_DIMENSION) sample *= 2
                val bitmap = BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize=sample }) ?: continue
                try {
                    val w=bitmap.width
                    val h=bitmap.height
                    if (w !in 1..MAX_DECODE_DIMENSION || h !in 1..MAX_DECODE_DIMENSION) continue
                    val pixels=IntArray(w*h)
                    bitmap.getPixels(pixels,0,w,0,0,w,h)
                    decodePixels(w,h,pixels)?.let(results::add)
                } finally { bitmap.recycle() }
            } catch (_: Exception) { /* Invalid image is nonfatal. */ }
        }
        return results.toList()
    }
}
