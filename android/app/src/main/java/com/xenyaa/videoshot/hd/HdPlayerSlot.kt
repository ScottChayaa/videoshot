package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.player.ClipPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 沒有工作這麼久就釋放藏起來的播放器（規格第七節「截圖工作」） */
const val HD_PLAYER_IDLE_MS: Long = 20_000L

/**
 * 全 app 一個藏起來的播放器（規格第七節「截圖工作」）：有工作才建，空了 [idleReleaseMs] 就釋放，
 * 不讓一個載著 YouTube 的 WebView 一直佔著記憶體。
 *
 * 播放器本身由 [HdPlayerHost] 掛在 app 最底層：[wanted] 變 true 它就建 WebView 並 [attach]，變 false 就拿掉。
 * 只在主執行緒呼叫
 */
class HdPlayerSlot(
    private val scope: CoroutineScope,
    private val idleReleaseMs: Long = HD_PLAYER_IDLE_MS,
) {
    private val _wanted = MutableStateFlow(false)

    /** 要不要掛播放器 */
    val wanted: StateFlow<Boolean> = _wanted

    private val player = MutableStateFlow<ClipPlayer?>(null)
    private var users = 0
    private var release: Job? = null

    /** WebView 建好給播放器；被拿掉時給 null */
    fun attach(p: ClipPlayer?) {
        player.value = p
    }

    /** 拿播放器做一件事；還沒建就等它建好。做完沒人在用時開始倒數釋放 */
    suspend fun <T> use(block: suspend (ClipPlayer) -> T): T {
        release?.cancel()
        release = null
        users++
        _wanted.value = true
        try {
            return block(player.filterNotNull().first())
        } finally {
            users--
            if (users == 0) {
                release = scope.launch {
                    delay(idleReleaseMs)
                    // 播放器等 WebView 真的拆掉時才收回（attach(null)）：同一幀又有人要用的話，
                    // Compose 只看得到 wanted 還是 true、不會重建，先收回會讓 use() 永遠等不到
                    _wanted.value = false
                }
            }
        }
    }
}
