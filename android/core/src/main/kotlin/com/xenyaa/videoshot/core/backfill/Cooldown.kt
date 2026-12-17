package com.xenyaa.videoshot.core.backfill

import java.time.Instant
import java.time.ZoneId

/**
 * 被 YouTube 擋住時停到幾點（規格第七節「背景補圖的節奏與停下」）：
 * 第 1 次停 1 小時、第 2 次 4 小時、第 3 次起停到隔天 0 點（手機時區）
 *
 * @param stopCount 這次算第幾次停，從 1 起；成功補完一支影片時歸零
 */
fun cooldownUntil(nowSec: Long, stopCount: Int, zone: ZoneId): Long = when (stopCount) {
    1 -> nowSec + 3_600
    2 -> nowSec + 14_400
    else -> Instant.ofEpochSecond(nowSec).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toEpochSecond()
}
