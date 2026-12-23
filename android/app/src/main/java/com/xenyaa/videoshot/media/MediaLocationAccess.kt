package com.xenyaa.videoshot.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * 還需要向使用者要照片位置權限（`ACCESS_MEDIA_LOCATION`）嗎：Android 10 起、尚未授權才是 true。
 * 沒有這個權限時系統會把照片的 GPS 拿掉，導出抽屜就沒有拍攝地點的建議（規格第十九節「導出」）。
 */
fun mediaLocationPermissionNeeded(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED
