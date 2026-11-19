package com.xenyaa.videoshot.capture

import android.graphics.Bitmap
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** 手動圖的長邊，跟 storyboard 的 L3 單格（320×180）一樣大。 */
const val MANUAL_LONG_SIDE = 320

/**
 * 把截到的畫面照原比例縮到長邊 320 的 WebP（規格第四節 `shot_image`：約 6 KB）：
 * 橫式 320×180、直式 180×320。不能硬縮成 320×180 —— 直式的畫面會被壓扁。
 *
 * @return 編碼失敗回 null —— 呼叫端當成一種失敗型態處理，不要拋例外
 */
fun encodeManualWebp(source: Bitmap): ByteArray? {
    val (w, h) = manualSize(source.width, source.height)
    val scaled = Bitmap.createScaledBitmap(source, w, h, true)
    val out = ByteArrayOutputStream()
    @Suppress("DEPRECATION")
    val format =
        if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    val ok = scaled.compress(format, 75, out)
    // createScaledBitmap 在尺寸剛好相同時會回原物件 —— 那就不是我們造的，不能回收
    if (scaled !== source) scaled.recycle()
    return if (ok) out.toByteArray() else null
}

/** 長邊縮到 [MANUAL_LONG_SIDE]、短邊照比例（至少 1）。 */
internal fun manualSize(width: Int, height: Int): Pair<Int, Int> =
    if (width >= height) {
        MANUAL_LONG_SIDE to (height * MANUAL_LONG_SIDE / width).coerceAtLeast(1)
    } else {
        (width * MANUAL_LONG_SIDE / height).coerceAtLeast(1) to MANUAL_LONG_SIDE
    }

/**
 * 草稿期間的手動圖存放處：`drafts/{videoId}/manual/{uuid}.webp`（規格第四節）。
 *
 * **不可用 `cacheDir`** —— 系統或使用者的「清除快取」會把還沒入庫的補圖清掉。
 * 精靈完成或捨棄草稿時整個 `drafts/{videoId}/` 一起刪，所以這裡只需要 [clear]。
 */
class ManualImageStore(private val dir: File) {

    /** @return 寫好的檔案。目錄建不出來或寫不進去時往上拋，由呼叫端降級。 */
    fun save(webp: ByteArray): File {
        dir.mkdirs()
        val file = File(dir, "${UUID.randomUUID()}.webp")
        file.writeBytes(webp)
        return file
    }

    fun clear() {
        dir.deleteRecursively()
    }

    /** 還原草稿用：依檔名取回。檔案不在就回 null —— 少一張補圖不該讓整份草稿報廢。 */
    fun fileNamed(name: String): File? = File(dir, name).takeIf { it.exists() }
}
