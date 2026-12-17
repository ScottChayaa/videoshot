package com.xenyaa.videoshot.core.backfill

import com.xenyaa.videoshot.core.storyboard.Storyboard
import com.xenyaa.videoshot.core.storyboard.StoryboardLevel
import com.xenyaa.videoshot.core.storyboard.StoryboardSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 回填時一張照片要抓哪一格：自己的格、或拿最接近收藏秒數的那一格頂著（規格第十一節） */
class StandInTest {

    private fun level(n: Int, intervalMs: Int) = StoryboardLevel(n, 160, 90, 100, 5, 5, intervalMs, "s$n")
    private val l2 = level(2, 2000)
    private val l3 = level(3, 1000)
    private fun spec(vararg levels: StoryboardLevel) = StoryboardSpec("https://x/\$L/\$N.jpg", "q", levels.toList())

    @Test fun 自己的層級還在就用自己的格() {
        assertEquals(BackfillFrame(l3, 42), backfillFrame(spec(l2, l3), ownLevel = 3, ownFrame = 42, atSec = 99.0))
    }

    @Test fun 層級不見了用最接近秒數的格() {
        val expected = Storyboard.frameAt(l2, 85.0).frameIndex
        assertEquals(BackfillFrame(l2, expected), backfillFrame(spec(l2), ownLevel = 3, ownFrame = 42, atSec = 85.0))
    }

    @Test fun 手動補圖用最高的計時層級() {
        val got = backfillFrame(spec(l2, l3), ownLevel = null, ownFrame = null, atSec = 10.0)!!
        assertEquals(BackfillFrame(l3, Storyboard.frameAt(l3, 10.0).frameIndex), got)
    }

    @Test fun 只剩沒計時的層級回null() {
        val l0 = level(0, 0).copy(name = "default")
        assertNull(backfillFrame(spec(l0), ownLevel = 3, ownFrame = 5, atSec = 10.0))
        assertNull(backfillFrame(spec(l0), ownLevel = null, ownFrame = null, atSec = 10.0))
    }
}
