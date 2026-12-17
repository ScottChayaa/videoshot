package com.xenyaa.videoshot.hd

import androidx.compose.ui.graphics.ImageBitmap
import com.xenyaa.videoshot.core.hd.HdState
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.HdThumbs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File

/** 記憶體裡最多留幾張解好的 720p：一張約 3.5 MB，上下滑回前幾張不必重解 */
private const val HD_MEMORY_MAX = 5

/**
 * 讀 720p 大圖給 Lightbox（規格第七節「720p 大圖」）：先查記憶體，再讀硬碟。
 * 檔案被系統清掉或壞了，狀態改回「沒有」，下次點開再截
 */
class HdLoader(
    private val thumbs: HdThumbs,
    private val cache: CacheRepo,
    private val nowSec: () -> Long,
    private val io: CoroutineDispatcher,
    private val decode: (File) -> ImageBitmap?,
) {
    private val memory = object : LinkedHashMap<Long, ImageBitmap>(HD_MEMORY_MAX + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ImageBitmap>) = size > HD_MEMORY_MAX
    }

    /** 只查記憶體，不讀檔：給畫面第一幀用 */
    fun peek(shotId: Long): ImageBitmap? = synchronized(memory) { memory[shotId] }

    fun evict(shotId: Long) {
        synchronized(memory) { memory.remove(shotId) }
    }

    /**
     * 先讀進記憶體，給前後的頁滑過來時用：不算看過，最後看過時間與修改時間都不動；
     * 檔案不在或解不開就算了，停下來看時 [load] 會處理
     */
    suspend fun preload(shot: ShotRow) {
        if (peek(shot.id) != null) return
        val file = thumbs.hdFileOf(shot.videoId, shot.id)
        val image = withContext(io) { if (file.exists()) decode(file) else null } ?: return
        synchronized(memory) { memory[shot.id] = image }
    }

    suspend fun load(shot: ShotRow): ImageBitmap? {
        peek(shot.id)?.let { return it }
        val file = thumbs.hdFileOf(shot.videoId, shot.id)
        val image = withContext(io) { if (file.exists()) decode(file) else null }
        if (image != null) {
            val now = nowSec()
            cache.touchHdSeen(shot.id, now)
            // 修改時間也改成現在：系統清快取資料夾時先刪修改時間最舊的，順序就跟「先刪最久沒看過的」一致
            withContext(io) { file.setLastModified(now * 1000) }
            synchronized(memory) { memory[shot.id] = image }
            return image
        }
        val row = cache.thumbState(shot.id)
        if (row?.hdState == HdState.OK.db) {
            withContext(io) { file.delete() }
            cache.setHd(row, HdState.NONE.db, null, 0)
        }
        return null
    }
}
