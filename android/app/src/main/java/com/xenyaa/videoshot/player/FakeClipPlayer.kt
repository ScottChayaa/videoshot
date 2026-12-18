package com.xenyaa.videoshot.player

import kotlinx.coroutines.awaitCancellation

/**
 * 測試用的片段播放器：不碰網路、立刻回應。放在 main 的理由同 [FakePlayer]。
 *
 * 播放中（預載）每讀一次 [status]，目前秒數前進 0.1 秒。
 */
class FakeClipPlayer : ClipPlayer {

    /**
     * 依序記錄每一個呼叫，例如 `load:v1`、`cue:30.0`、`hold:30.0`、`pause`。
     */
    val calls: MutableList<String> = mutableListOf()

    /** false：[cue] 之後 readyState 停在 0，模擬網路慢、一直沒緩衝好。 */
    var readyAfterCue: Boolean = true

    /** 非 null：[cue] 之後秒數停在這裡（模擬 YouTube 自己跳回片頭），直到下一次 [cue]。 */
    var cueLandsAt: Double? = null

    /** [frame] 回的圖；null＝截不到。 */
    var frameJpeg: ByteArray? = null

    private var time = 0.0
    private var ready = 0
    private var paused = true

    override suspend fun load(videoId: String, playableInEmbed: Boolean) {
        calls += "load:$videoId"
        ready = 0
        paused = true
    }

    override suspend fun cue(startSec: Double) {
        calls += "cue:$startSec"
        time = cueLandsAt ?: startSec
        cueLandsAt = null
        ready = if (readyAfterCue) 4 else 0
        paused = false
    }

    override suspend fun hold(startSec: Double) {
        calls += "hold:$startSec"
        time = startSec
        paused = true
    }

    override suspend fun pause() {
        calls += "pause"
        paused = true
    }

    /** 測試中途讓它緩衝好。 */
    fun becomeReady() { ready = 4 }

    override suspend fun status(): ClipStatus {
        if (!paused && ready > 0) time += 0.1
        return ClipStatus(time, ready)
    }

    override suspend fun frame(onSwitching: suspend (ByteArray) -> Unit): ByteArray? {
        calls += "frame"
        if (hangs) awaitCancellation()
        return frameJpeg
    }

    /** [grab] 回的圖；null＝截不到。 */
    var grabJpeg: ByteArray? = null

    /** 有值就先依序取（null＝那一次截不到），取完才回 [grabJpeg] */
    val grabResults: ArrayDeque<ByteArray?> = ArrayDeque()

    /** true：[frame]、[grab] 一直不回，模擬 WebView 被銷毀後 JavaScript 不再回應 */
    var hangs: Boolean = false

    override suspend fun limitTo720() {
        calls += "limit720"
    }

    override suspend fun grab(): ByteArray? {
        calls += "grab"
        if (hangs) awaitCancellation()
        return if (grabResults.isNotEmpty()) grabResults.removeFirst() else grabJpeg
    }
}
