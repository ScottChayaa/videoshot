package com.xenyaa.videoshot.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import com.xenyaa.videoshot.VideoshotApp
import com.xenyaa.videoshot.player.seekAndHold
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 開發測試版專用：階段 26 的閘門。叫藏起來的播放器截一張 720p，印出尺寸與花了多久（logcat `VsHd`）。
 * 不寫任何檔案、不改圖庫
 *
 * adb shell am broadcast -a com.xenyaa.videoshot.debug.HD_PROBE -n com.xenyaa.videoshot/.debug.HdProbeReceiver --es videoId <id> --ef sec <秒>
 */
class HdProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val videoId = intent.getStringExtra("videoId") ?: return Log.w(TAG, "probe failed 沒有 videoId").let { }
        val sec = intent.getFloatExtra("sec", 0f).toDouble()
        val container = (context.applicationContext as VideoshotApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            val t0 = SystemClock.elapsedRealtime()
            try {
                val meta = container.wizardData.watchPage(videoId).meta
                if (meta == null) { Log.w(TAG, "probe failed watchpage"); return@launch }
                container.hdPlayerSlot.use { p ->
                    p.load(videoId, meta.playableInEmbed)
                    val tLoaded = SystemClock.elapsedRealtime()
                    if (intent.getBooleanExtra("trace", false)) {
                        p.cue(sec)
                        repeat(20) { kotlinx.coroutines.delay(500); Log.i(TAG, "trace ${p.status()}") }
                    }
                    if (p.seekAndHold(sec, meta.durationSec) == null) { Log.w(TAG, "probe failed seek ${p.status()}"); p.pause(); return@use }
                    p.limitTo720()
                    val jpeg = p.grab()
                    if (jpeg == null) { Log.w(TAG, "probe failed grab"); return@use }
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
                    val now = SystemClock.elapsedRealtime()
                    Log.i(TAG, "probe w=${o.outWidth} h=${o.outHeight} ms=${now - t0} loadMs=${tLoaded - t0} bytes=${jpeg.size}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "probe failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "VsHd"
    }
}
