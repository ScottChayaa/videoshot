package com.xenyaa.videoshot.player

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** 預載與等畫面出來時讀 [ClipPlayer.status] 的間隔。 */
const val CLIP_POLL_MS: Long = 100L

/** 跳到那一秒、緩衝好、停住，整段最多等這麼久（規格第七節：載入超過 15 秒算「載入特別慢」） */
const val HD_LOAD_TIMEOUT_MS: Long = 15_000L

/** 預載時秒數落在起點前面超過這麼多，當成 YouTube 自己跳回片頭，再跳一次。 */
private const val CUE_DRIFT_SEC = 1.0

/** 預載後 `readyState` 一直是 0（封面沒點到）這麼久，就再 cue 一次。 */
private const val CUE_RETRY_MS = 1_500L

/**
 * 頁面已經載好時，靜音跳到 [atSec]、緩衝好、停住，等那一格解出來才回來，回傳停在哪一秒
 * （超過 [durationSec] 時停在片尾）。[HD_LOAD_TIMEOUT_MS] 內沒好回 null
 */
suspend fun ClipPlayer.seekAndHold(atSec: Double, durationSec: Int): Double? = withTimeoutOrNull(HD_LOAD_TIMEOUT_MS) {
    val startSec = atSec.coerceAtLeast(0.0)
        .let { if (durationSec > 0) it.coerceAtMost(durationSec.toDouble()) else it }
    cueUntilReady(startSec)
    hold(startSec)
    // hold 跳回起點要重新解碼那一格：有畫面（readyState ≥ 2）才算好
    while (status().readyState < 2) delay(CLIP_POLL_MS)
    startSec
}

private suspend fun ClipPlayer.cueUntilReady(startSec: Double) {
    cue(startSec)
    var sinceCue = 0L
    while (true) {
        val s = status()
        if (s.readyState >= 3 && s.currentSec >= startSec) return
        val drifted = s.readyState >= 1 && s.currentSec < startSec - CUE_DRIFT_SEC
        // 頁面剛載完封面還沒出現時點不到，cue 只能回 'play'／'none'，readyState 會一直是 0
        val stuck = s.readyState == 0 && sinceCue >= CUE_RETRY_MS
        if (drifted || stuck) {
            cue(startSec)
            sinceCue = 0
        }
        delay(CLIP_POLL_MS)
        sinceCue += CLIP_POLL_MS
    }
}
