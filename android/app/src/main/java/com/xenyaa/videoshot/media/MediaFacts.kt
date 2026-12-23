package com.xenyaa.videoshot.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.xenyaa.videoshot.core.clipinfo.parseIso6709
import com.xenyaa.videoshot.core.timeline.ClipSource
import com.xenyaa.videoshot.core.timeline.SourceKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 一段素材在手機裡的資訊：所在資料夾（`DCIM/Camera/` 這種相對路徑）、檔名、拍攝位置（緯度到經度）。
 * 讀不到的欄位是 null。
 */
data class RawSourceFacts(
    val sourceId: Long,
    val relativePath: String?,
    val displayName: String?,
    val latLng: Pair<Double, Double>?,
)

/** 讀素材資訊（導出的標籤建議用，規格第十九節「導出」）。 */
fun interface MediaFactsReader {
    /**
     * 依 [sources] 的順序回傳讀得到的那些；查不到的（已刪除、沒權限）不在結果裡，不丟例外。
     * [withLocation] 是 false（沒有照片位置權限）時照片不讀位置、`latLng` 是 null；
     * 影片照樣用一般網址讀（官方文件說讀影片位置不需要另外的權限，但 Android 17 實機沒有這個權限時影片也讀不到位置）。
     */
    suspend fun read(sources: List<ClipSource>, withLocation: Boolean): List<RawSourceFacts>
}

/** 以 MediaStore 實作的 [MediaFactsReader]：資料夾與檔名查 MediaStore，照片位置讀 EXIF，影片位置讀 `MediaMetadataRetriever`。 */
class AndroidMediaFactsReader(
    private val context: Context,
    private val io: CoroutineDispatcher,
) : MediaFactsReader {

    override suspend fun read(sources: List<ClipSource>, withLocation: Boolean): List<RawSourceFacts> = withContext(io) {
        sources.mapNotNull { source ->
            ensureActive()
            val uri = Uri.parse(source.uri)
            val (relativePath, displayName) = names(uri) ?: return@mapNotNull null
            val latLng = if (withLocation || source.kind == SourceKind.VIDEO) location(uri, source.kind, withLocation) else null
            RawSourceFacts(source.id, relativePath, displayName, latLng)
        }
    }

    /** 資料夾與檔名；查不到這一筆或查詢出錯回 null。 */
    @Suppress("DEPRECATION") // DATA 與 getExternalStorageDirectory 只在 Android 9 用（沒有 RELATIVE_PATH）
    private fun names(uri: Uri): Pair<String?, String?>? {
        val newApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val pathColumn = if (newApi) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        return try {
            context.contentResolver.query(uri, arrayOf(pathColumn, MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (!c.moveToFirst()) return null
                    val path = c.getString(0)
                    val relativePath = if (newApi) path else path?.let(::relativeFolderOf)
                    relativePath to c.getString(1)
                }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 沒權限（部分允許時沒被選的那些）、提供者出錯：當作查不到
            null
        }
    }

    /** `/storage/emulated/0/DCIM/Camera/a.jpg` → `DCIM/Camera/`（跟 `RELATIVE_PATH` 同格式）。 */
    @Suppress("DEPRECATION")
    private fun relativeFolderOf(absolutePath: String): String {
        val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        return absolutePath.removePrefix(root).substringBeforeLast('/', missingDelimiterValue = "") + "/"
    }

    /**
     * 拍攝位置；沒有或讀取出錯回 null。有權限（[requireOriginal]）時 Android 10 起先換成原檔網址
     * （需要 `ACCESS_MEDIA_LOCATION`），不然系統會把照片的位置拿掉。
     */
    private fun location(uri: Uri, kind: SourceKind, requireOriginal: Boolean): Pair<Double, Double>? = try {
        val original =
            if (requireOriginal && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.setRequireOriginal(uri) else uri
        when (kind) {
            SourceKind.PHOTO -> context.contentResolver.openInputStream(original)?.use { stream ->
                ExifInterface(stream).latLong
                    ?.takeUnless { (lat, lng) -> lat == 0.0 && lng == 0.0 }
                    ?.let { (lat, lng) -> lat to lng }
            }
            SourceKind.VIDEO -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, original)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let(::parseIso6709)
                } finally {
                    retriever.release()
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // 沒有權限（setRequireOriginal 的網址會丟 UnsupportedOperationException）、檔案壞了：這一筆沒有位置
        null
    }
}
