package com.xenyaa.videoshot.hd

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.xenyaa.videoshot.player.ClipPlayerSurface

/**
 * 藏起來的播放器（規格第七節「截圖工作」）：放在 app 最底層、所有畫面下面。
 * 播放器要掛在畫面上才截得到；被上面的畫面整個蓋住也截得到（截的是影片元素的畫面）。
 * 觸控、焦點、無障礙朗讀都由 [ClipPlayerSurface] 擋掉
 */
@Composable
fun HdPlayerHost(slot: HdPlayerSlot, modifier: Modifier = Modifier) {
    val wanted by slot.wanted.collectAsState()
    if (wanted) ClipPlayerSurface(alpha = 1f, onPlayer = slot::attach, modifier = modifier.fillMaxSize())
}
