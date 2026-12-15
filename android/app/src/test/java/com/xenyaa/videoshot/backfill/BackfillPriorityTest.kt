package com.xenyaa.videoshot.backfill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackfillPriorityTest {
    private val dates = mapOf(
        "dec" to "2026-12-01", "oct" to "2026-10-01", "aug" to "2026-08-01",
        "jun" to "2026-06-01", "mar" to "2026-03-01",
    )

    private fun order(visible: Set<String>, anchor: String?): List<String> {
        val left = dates.keys.toMutableList()
        val picked = mutableListOf<String>()
        while (left.isNotEmpty()) pickNextVideo(left, dates, BackfillPriority.Seen(visible, anchor)).also { picked += it; left -= it }
        return picked
    }

    @Test
    fun 沒看過縮圖牆時由新到舊() {
        assertEquals(listOf("dec", "oct", "aug", "jun", "mar"), order(emptySet(), null))
    }

    /** scott 停在 8 月：畫面上的先，再往舊的，最後才補比 8 月新的（離畫面近的先） */
    @Test
    fun 畫面上的先_再往舊_最後補比畫面新的() {
        assertEquals(listOf("aug", "jun", "mar", "oct", "dec"), order(setOf("aug"), "2026-08-01"))
    }

    @Test
    fun 畫面上有兩支時新的先() {
        assertEquals(listOf("oct", "aug", "jun", "mar", "dec"), order(setOf("aug", "oct"), "2026-10-01"))
    }

    @Test
    fun 格子都離開後仍記得畫面日期() {
        val p = BackfillPriority()
        val a = p.show("aug", "2026-08-01")
        val b = p.show("aug", "2026-08-03")
        assertEquals(BackfillPriority.Seen(setOf("aug"), "2026-08-03"), p.seen())
        a(); a() // 重複呼叫只算一次
        assertEquals(setOf("aug"), p.seen().visible)
        b()
        assertEquals(BackfillPriority.Seen(emptySet(), "2026-08-03"), p.seen())
    }

    @Test
    fun 還沒登記過時沒有畫面日期() {
        assertNull(BackfillPriority().seen().anchor)
    }
}
