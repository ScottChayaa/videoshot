package com.xenyaa.videoshot.backfill

/**
 * 被 YouTube 擋住時的冷卻：小圖回填與 720p 背景補圖共用一個（規格第七節），開始補之前都先看 [until]
 */
interface YoutubeCooldown {
    /** 停到幾點（epoch 秒）；沒停過是 0 */
    suspend fun until(): Long

    /** 又被擋一次：次數加一、算出並存下停到幾點，回傳它 */
    suspend fun stop(nowSec: Long): Long

    /** 成功補完一支影片：次數歸零（停到幾點不動，反正已經過了） */
    suspend fun reset()
}
