package com.xenyaa.videoshot.backfill

import com.xenyaa.videoshot.data.repo.model.ShotRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackfillPriorityTest {
    private val dates = mapOf(
        "dec" to "2026-12-01", "oct" to "2026-10-01", "aug" to "2026-08-01",
        "jun" to "2026-06-01", "mar" to "2026-03-01",
    )

    private fun shot(id: Long, videoId: String, date: String) =
        ShotRow(id, videoId, 0.0, "storyboard", 0, 3, date, null, null)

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
        val a = p.show(shot(1, "aug", "2026-08-01"))
        val b = p.show(shot(2, "aug", "2026-08-03"))
        assertEquals(setOf("aug"), p.seen().visible)
        assertEquals("2026-08-03", p.seen().anchor)
        a(); a() // 重複呼叫只算一次
        assertEquals(setOf("aug"), p.seen().visible)
        b()
        assertEquals(emptySet<String>(), p.seen().visible)
        assertEquals("2026-08-03", p.seen().anchor)
    }

    /** 回填據此把畫面上在等的照片也排進去，不只最新的那一千張 */
    @Test
    fun 畫面上在等的照片離開後就不在清單裡() {
        val p = BackfillPriority()
        val a = p.show(shot(1, "aug", "2026-08-01"))
        val b = p.show(shot(2, "jun", "2026-06-01"))
        assertEquals(listOf(1L, 2L), p.seen().shots.map { it.id }.sorted())
        a()
        assertEquals(listOf(2L), p.seen().shots.map { it.id })
        b()
        assertEquals(emptyList<ShotRow>(), p.seen().shots)
    }

    @Test
    fun 還沒登記過時沒有畫面日期() {
        assertNull(BackfillPriority().seen().anchor)
    }

    /** 回填停著（補完或冷卻完都不會自己醒）時，捲到舊月份要叫醒；同一支影片只叫一次 */
    @Test
    fun 同一支影片第二格出現不再叫醒() {
        val woke = mutableListOf<String>()
        val p = BackfillPriority(onNewVideo = { woke += it })
        p.show(shot(1, "aug", "2026-08-01"))
        p.show(shot(2, "aug", "2026-08-03"))
        p.show(shot(1, "aug", "2026-08-01"))
        assertEquals(listOf("aug"), woke)
    }

    @Test
    fun 那支的格子都離開後再出現又叫醒一次() {
        val woke = mutableListOf<String>()
        val p = BackfillPriority(onNewVideo = { woke += it })
        val a = p.show(shot(1, "aug", "2026-08-01"))
        val b = p.show(shot(2, "aug", "2026-08-03"))
        a()
        val c = p.show(shot(3, "aug", "2026-08-05"))
        assertEquals(listOf("aug"), woke)
        b()
        c()
        p.show(shot(1, "aug", "2026-08-01"))
        assertEquals(listOf("aug", "aug"), woke)
    }
}
