package com.xenyaa.videoshot.core.backfill

import com.xenyaa.videoshot.core.storyboard.Storyboard
import com.xenyaa.videoshot.core.storyboard.StoryboardLevel
import com.xenyaa.videoshot.core.storyboard.StoryboardSpec

/** 回填要抓的那一格 */
data class BackfillFrame(val level: StoryboardLevel, val frameIndex: Int)

/**
 * 這張照片回填時要抓哪一格（規格第十一節）：自己的層級還在就用自己的格；
 * 層級不見了、或手動補圖（[ownLevel] 是 null），在挑到的層級取最接近 [atSec] 的那一格頂著（最多差半格）。
 * 只剩沒計時的層級時換算不到秒數，回 null
 */
fun backfillFrame(spec: StoryboardSpec, ownLevel: Int?, ownFrame: Int?, atSec: Double): BackfillFrame? {
    val picked = Storyboard.pickLevel(spec, preferred = ownLevel ?: 3) ?: return null
    if (picked.level == ownLevel && ownFrame != null) return BackfillFrame(picked, ownFrame)
    if (picked.intervalMs == 0) return null
    return BackfillFrame(picked, Storyboard.frameAt(picked, atSec).frameIndex)
}
