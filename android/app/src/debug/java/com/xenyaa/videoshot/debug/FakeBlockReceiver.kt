package com.xenyaa.videoshot.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.xenyaa.videoshot.VideoshotApp

/**
 * 開發測試版專用：假裝被 YouTube 擋住（階段 28），截圖工作抓 watch page 時一律回「被限制」，
 * 走真的路徑（冷卻會真的寫進設定）。只在記憶體，app 重開就恢復
 * `adb shell am broadcast -a com.xenyaa.videoshot.debug.FAKE_BLOCK --ez on true -n com.xenyaa.videoshot/.debug.FakeBlockReceiver`
 *
 * 規格要求正式程式不寫 log；這支只在開發測試版，驗收靠 `VsFakeBlock` 這行確認收到，所以例外
 */
class FakeBlockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val on = intent.getBooleanExtra("on", true)
        (context.applicationContext as VideoshotApp).container.fakeYoutubeBlocked = on
        Log.i("VsFakeBlock", "on=$on")
    }
}
