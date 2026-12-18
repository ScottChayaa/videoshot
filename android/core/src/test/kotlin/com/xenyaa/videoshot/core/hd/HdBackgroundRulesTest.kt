package com.xenyaa.videoshot.core.hd

import org.junit.Assert.assertEquals
import org.junit.Test

class HdBackgroundRulesTest {

    private fun row(id: Long, seen: Long?, bytes: Long) = HdCacheRow(id, "v", seen, bytes)

    @Test
    fun 換影片間隔5到10秒() {
        assertEquals(5_000L, hdVideoGapMs(0.0))
        assertEquals(10_000L, hdVideoGapMs(1.0))
        assertEquals(10_000L, hdVideoGapMs(7.0))
    }

    @Test
    fun 每天計數換日歸零() {
        assertEquals(0, null.countOn("2026-12-18"))
        assertEquals(37, HdDaily("2026-12-18", 37).countOn("2026-12-18"))
        assertEquals(0, HdDaily("2026-12-17", 99).countOn("2026-12-18"))
    }

    @Test
    fun 結果分類() {
        assertEquals(HdStep(cooldown = false, toBack = false), hdStep(HdOutcome.WRITTEN))
        assertEquals(HdStep(false, false), hdStep(HdOutcome.RECORDED))
        assertEquals(HdStep(false, false), hdStep(HdOutcome.NOT_WANTED))
        assertEquals(HdStep(cooldown = false, toBack = true), hdStep(HdOutcome.NO_PAGE))
        assertEquals(HdStep(cooldown = true, toBack = false), hdStep(HdOutcome.BLOCKED))
        assertEquals(HdStep(cooldown = true, toBack = true), hdStep(HdOutcome.FAILED))
    }

    @Test
    fun 沒超過上限不刪() {
        assertEquals(emptyList<HdCacheRow>(), hdEvictions(listOf(row(1, seen = 5, bytes = 10)), keep = emptySet(), limitBytes = 10))
    }

    @Test
    fun 超過上限從最久沒看過的刪_沒看過的最先() {
        val rows = listOf(row(1, seen = 50, bytes = 10), row(2, seen = null, bytes = 10), row(3, seen = 20, bytes = 10), row(4, seen = 90, bytes = 10))
        assertEquals(listOf(2L, 3L), hdEvictions(rows, keep = emptySet(), limitBytes = 20).map { it.shotId })
    }

    @Test
    fun 最新的不刪_刪到只剩它們也停() {
        val rows = listOf(row(1, seen = null, bytes = 30), row(2, seen = 10, bytes = 10))
        assertEquals(listOf(2L), hdEvictions(rows, keep = setOf(1L), limitBytes = 20).map { it.shotId })
    }
}
