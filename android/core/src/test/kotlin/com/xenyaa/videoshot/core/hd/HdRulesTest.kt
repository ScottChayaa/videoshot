package com.xenyaa.videoshot.core.hd

import com.xenyaa.videoshot.core.youtube.FetchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class HdRulesTest {

    @Test
    fun 挑短邊不超過720的最高一級() {
        assertEquals("hd720", pickHdQuality(listOf("hd1080", "hd720", "large", "medium", "auto")))
        assertEquals("large", pickHdQuality(listOf("large", "medium", "small", "auto")))
        assertNull(pickHdQuality(listOf("auto")))
    }

    @Test
    fun watch_page判定() {
        assertEquals(HdPageDecision.UNPLAYABLE, hdPageDecision(FetchResult.VIDEO_UNAVAILABLE, null))
        assertEquals(HdPageDecision.SKIP, hdPageDecision(FetchResult.OK, false))
        assertEquals(HdPageDecision.CAPTURE, hdPageDecision(FetchResult.NO_STORYBOARD, true))
        listOf(FetchResult.RATE_LIMITED, FetchResult.PARSE_FAILED, FetchResult.FETCH_FAILED)
            .forEach { assertEquals(HdPageDecision.GIVE_UP, hdPageDecision(it, null)) }
    }

    @Test
    fun 像或不用比就是有() {
        assertEquals(HdState.OK, hdStateAfterCapture(HdState.NONE, 8.0))
        assertEquals(HdState.OK, hdStateAfterCapture(HdState.UNLIKE_ONCE, null))
    }

    @Test
    fun 不像給第二次機會() {
        assertEquals(HdState.UNLIKE_ONCE, hdStateAfterCapture(HdState.NONE, 15.0))
        assertEquals(HdState.SKIP, hdStateAfterCapture(HdState.UNLIKE_ONCE, 15.0))
        assertEquals(HdState.UNLIKE_ONCE, hdStateAfterCapture(HdState.UNPLAYABLE, 40.0))
    }

    @Test
    fun 門檻含12() = assertEquals(HdState.OK, hdStateAfterCapture(HdState.NONE, 12.0))

    @Test
    fun 平均絕對差() = assertEquals(5.0, meanAbsDiff(intArrayOf(0, 10), intArrayOf(10, 10)), 1e-9)

    @Test
    fun 認不得的狀態當沒有() {
        assertEquals(HdState.NONE, HdState.of("weird"))
        assertEquals(HdState.NONE, HdState.of(null))
        assertEquals(HdState.SKIP, HdState.of("skip"))
    }

    @Test
    fun 哪些狀態點開時要截() {
        assertTrue(HdState.NONE.wantsCapture())
        assertTrue(HdState.UNLIKE_ONCE.wantsCapture())
        assertTrue(HdState.UNPLAYABLE.wantsCapture())
        assertFalse(HdState.OK.wantsCapture())
        assertFalse(HdState.SKIP.wantsCapture())
    }

    @Test
    fun 縮小取每一格蓋到的平均() {
        // 4×2 → 2×1：左邊是 0、10、40、50 的平均，右邊是 20、30、60、70 的平均
        val gray = intArrayOf(0, 10, 20, 30, 40, 50, 60, 70)
        assertEquals(listOf(25, 45), shrinkGray(gray, 4, 2, 2, 1).toList())
    }

    @Test
    fun 縮小倍數不是整數也蓋得滿() {
        // 3×1 → 2×1：第一格蓋第 0 點，第二格蓋第 1、2 點
        assertEquals(listOf(9, 30), shrinkGray(intArrayOf(9, 20, 40), 3, 1, 2, 1).toList())
    }
}
