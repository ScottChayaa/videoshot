package com.xenyaa.videoshot.hd

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.xenyaa.videoshot.capture.encodeManualWebp
import com.xenyaa.videoshot.core.hd.meanAbsDiff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** 720p 大圖的短邊上限（規格第七節「720p 大圖」） */
private const val HD_SHORT_SIDE = 720

/** 720p 大圖的 WebP 品質 */
private const val HD_WEBP_QUALITY = 75

/**
 * 截到的一格轉出來的兩張圖。[diff] 是跟照片自己的小圖比的平均差；沒有自己的小圖（頂著用別格的）是 null
 */
class HdImages(val hdWebp: ByteArray, val smallWebp: ByteArray, val diff: Double?)

/** 把截到的 JPEG 轉成 720p 與小圖，順便跟當初挑的那張比像不像 */
interface HdCodec {
    /** 解不開、編不出來回 null */
    suspend fun process(jpeg: ByteArray, ownSmall: File?): HdImages?
}

class BitmapHdCodec : HdCodec {
    override suspend fun process(jpeg: ByteArray, ownSmall: File?): HdImages? = withContext(Dispatchers.Default) {
        val src = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return@withContext null
        val hd = limitShortSide(src)
        try {
            val hdWebp = webp(hd, HD_WEBP_QUALITY) ?: return@withContext null
            val small = encodeManualWebp(src) ?: return@withContext null
            HdImages(hdWebp, small, ownSmall?.let { diffWith(it, hd) })
        } finally {
            if (hd !== src) hd.recycle()
            src.recycle()
        }
    }

    private fun limitShortSide(src: Bitmap): Bitmap {
        val short = minOf(src.width, src.height)
        if (short <= HD_SHORT_SIDE) return src
        return Bitmap.createScaledBitmap(
            src,
            (src.width.toLong() * HD_SHORT_SIDE / short).toInt(),
            (src.height.toLong() * HD_SHORT_SIDE / short).toInt(),
            true,
        )
    }

    /** 兩張轉灰階、720p 縮成小圖的尺寸再比；小圖解不開就不比 */
    private fun diffWith(ownSmall: File, hd: Bitmap): Double? {
        val small = BitmapFactory.decodeFile(ownSmall.path) ?: return null
        val shrunk = Bitmap.createScaledBitmap(hd, small.width, small.height, true)
        return try {
            meanAbsDiff(gray(small), gray(shrunk))
        } finally {
            if (shrunk !== hd) shrunk.recycle()
            small.recycle()
        }
    }

    private fun gray(b: Bitmap): IntArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        for (i in px.indices) {
            val c = px[i]
            px[i] = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }
        return px
    }

    private fun webp(b: Bitmap, quality: Int): ByteArray? {
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        val out = ByteArrayOutputStream()
        return if (b.compress(format, quality, out)) out.toByteArray() else null
    }
}
