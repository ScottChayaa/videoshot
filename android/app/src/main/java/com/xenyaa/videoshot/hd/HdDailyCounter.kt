package com.xenyaa.videoshot.hd

/** 背景補圖今天換過幾支影片（規格第七節：每天最多 100 支）；`today` 是 `YYYY-MM-DD` */
interface HdDailyCounter {
    suspend fun today(today: String): Int

    /** 又換了一支影片 */
    suspend fun add(today: String)
}
