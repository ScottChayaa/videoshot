package com.xenyaa.videoshot.thumbs

import com.xenyaa.videoshot.data.repo.model.ShotRow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File

/**
 * @param root 縮圖根目錄，正式環境是 `filesDir/thumbs`（**不可用 cacheDir**，規格第四節）
 * @param useOf 這張照片用的縮圖格與是否已判定 lost（`thumb_state`）。傳函式而不是整個 repo，
 *        是為了讓 thumbs 只依賴它真正需要的那一件事，測試也不必準備資料庫。
 *        預留圖跟沙漏都是「檔案還不存在」，差別在於前者已經確定抓不回來、後者還在排隊
 */
class FileThumbs(
    private val root: File,
    private val io: CoroutineDispatcher,
    private val useOf: suspend (shotId: Long) -> ThumbUse? = { null },
) : Thumbs {

    override fun fileOf(key: ThumbKey): File = File(root, key.relativePath())

    override fun exists(key: ThumbKey): Boolean = fileOf(key).exists()

    override fun manualFileOf(videoId: String, shotId: Long): File = File(root, manualRelativePath(videoId, shotId))

    /** 依序找：自己的檔、頂著用的那一格、lost 的預留圖、沙漏 */
    override suspend fun thumbFor(shot: ShotRow): ThumbSource = withContext(io) {
        val own = if (shot.source == "manual") {
            manualFileOf(shot.videoId, shot.id)
        } else {
            val level = shot.sbLevel
            val frameIndex = shot.frameIndex
            // storyboard 來源卻缺了推導路徑必要的欄位 —— 資料不一致，但不該當機
            if (level == null || frameIndex == null) return@withContext ThumbSource.Placeholder
            fileOf(ThumbKey(shot.videoId, level, frameIndex))
        }
        if (own.exists()) return@withContext ThumbSource.LocalFile(own)
        val use = useOf(shot.id)
        val borrowed = if (use?.level != null && use.frameIndex != null) fileOf(ThumbKey(shot.videoId, use.level, use.frameIndex)) else null
        when {
            borrowed != null && borrowed.exists() -> ThumbSource.LocalFile(borrowed)
            use?.lost == true -> ThumbSource.Placeholder
            else -> ThumbSource.Pending
        }
    }

    override suspend fun delete(key: ThumbKey): Unit = withContext(io) {
        fileOf(key).delete()
        Unit
    }

    override suspend fun deleteVideo(videoId: String): Unit = withContext(io) {
        File(root, videoId).deleteRecursively()
        Unit
    }

    override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: File): Boolean = withContext(io) {
        if (!draftFile.exists()) return@withContext false
        val target = manualFileOf(videoId, shotId)
        target.parentFile?.mkdirs()
        // 草稿與縮圖都在 filesDir 底下，改名就搬好了；不行才複製
        draftFile.renameTo(target) || runCatching { draftFile.copyTo(target, overwrite = true); draftFile.delete() }.isSuccess
    }

    override suspend fun deleteManual(videoId: String, shotId: Long): Unit = withContext(io) {
        manualFileOf(videoId, shotId).delete()
        Unit
    }

    override suspend fun clearManual(): Unit = withContext(io) {
        root.listFiles()?.forEach { dir ->
            dir.listFiles { f -> f.isFile && f.name.startsWith("S") }?.forEach { it.delete() }
        }
        Unit
    }
}
