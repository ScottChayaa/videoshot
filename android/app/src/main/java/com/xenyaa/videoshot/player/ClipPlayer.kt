package com.xenyaa.videoshot.player

/** 預載要讀的值。讀不到（頁面還沒好、沒有 `<video>`）時是 [Unknown]。 */
data class ClipStatus(val currentSec: Double, val readyState: Int) {
    companion object {
        val Unknown = ClipStatus(0.0, 0)
    }
}

/**
 * 藏起來截圖用的播放器（規格第七節「截圖工作」）。比取圖第二步與原片播放的 [Player] 簡單：
 * 只要「靜音預載」然後停在那一格，不播放、不出聲。
 *
 * 呼叫順序：[load]（換影片才需要）→ [seekAndHold] →［[limitTo720] → [grab]］或 [frame]。
 */
interface ClipPlayer {
    /** 載入這支影片的頁面，**頁面載完才回來**。 */
    suspend fun load(videoId: String, playableInEmbed: Boolean)

    /** 停掉上一段的循環、靜音、跳到 [startSec]、開始播放讓它緩衝。可以重複呼叫。 */
    suspend fun cue(startSec: Double)

    /** 緩衝好了：暫停並跳回 [startSec]，仍然靜音。 */
    suspend fun hold(startSec: Double)

    suspend fun pause()

    suspend fun status(): ClipStatus

    /**
     * 目前停住的那一格，最高畫質的原尺寸 JPEG（Lightbox【截圖】）；截不到回 null。
     * 要換畫質時先把當下畫質的那一格交給 [onSwitching]（換的時候影片會黑一下，拿它蓋住）。
     */
    suspend fun frame(onSwitching: suspend (ByteArray) -> Unit = {}): ByteArray?

    /** 把畫質固定在短邊不超過 720 的最高一級，等那一格換好（最多 3 秒）；720p 大圖用（規格第七節） */
    suspend fun limitTo720()

    /** 目前停住的那一格，**當下畫質**的原尺寸 JPEG；截不到回 null */
    suspend fun grab(): ByteArray?
}
