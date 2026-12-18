package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.core.hd.HD_CACHE_LIMIT_BYTES
import com.xenyaa.videoshot.core.hd.HdState
import com.xenyaa.videoshot.core.hd.hdEvictions
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.HdThumbs

/**
 * 720p 的容量與存放（規格第七節「容量與存放」）：系統清快取資料夾不會通知 app，預取開始前整理一次
 */
class HdCacheKeeper(
    private val cache: CacheRepo,
    private val thumbs: HdThumbs,
    /** 最新的那批（照片牆順序）：不刪，修改時間改成現在 */
    private val newest: suspend () -> List<ShotRow>,
    private val nowSec: () -> Long,
    private val limitBytes: Long = HD_CACHE_LIMIT_BYTES,
) {
    /** 對齊檔案、清暫存檔、改最新那批的修改時間、超過上限從最久沒看過的刪 */
    suspend fun tidy() {
        val rows = cache.hdOkRows()
        val (present, gone) = rows.partition { thumbs.hdFileOf(it.videoId, it.shotId).exists() }
        gone.forEach { forget(it.shotId) }
        thumbs.clearHdTemp()
        val keep = newest()
        val now = nowSec()
        keep.forEach { thumbs.touchHd(it.videoId, it.id, now) }
        hdEvictions(present, keep.map { it.id }.toSet(), limitBytes).forEach {
            thumbs.deleteHd(it.videoId, it.shotId)
            forget(it.shotId)
        }
    }

    /** 改回「沒有」、大小歸零 */
    private suspend fun forget(shotId: Long) {
        val row = cache.thumbState(shotId) ?: return
        cache.setHd(row, HdState.NONE.db, null, 0)
    }
}
