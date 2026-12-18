package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.backfill.YoutubeCooldown
import com.xenyaa.videoshot.core.hd.HdOutcome
import com.xenyaa.videoshot.core.paging.ShotCursor
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.repo.FakeLibraryRepo
import com.xenyaa.videoshot.data.repo.model.Page
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.FileThumbs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

class HdBackgroundTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class Cooldown : YoutubeCooldown {
        var until = 0L
        var stops = 0
        var resets = 0
        override suspend fun until() = until
        override suspend fun stop(nowSec: Long): Long { stops++; until = nowSec + 3_600; return until }
        override suspend fun reset() { resets++ }
    }

    private class Daily : HdDailyCounter {
        val counts = mutableMapOf<String, Int>()
        override suspend fun today(today: String) = counts[today] ?: 0
        override suspend fun add(today: String) { counts[today] = today(today) + 1 }
    }

    private class Conditions : HdConditions {
        var online = true
        var powerSave = false
        override fun online() = online
        override fun powerSave() = powerSave
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    }

    private class Library : FakeLibraryRepo() {
        var newest = listOf<ShotRow>()
        var fresh = listOf<ShotRow>()
        var all = listOf<ShotRow>()
        override suspend fun homeFeed(after: ShotCursor?, limit: Int, upToMonth: String?) = Page(newest.take(limit), null)
        override suspend fun shotsCreatedSince(sinceSec: Long) = fresh
        override suspend fun shotsOfVideo(videoId: String) = all.filter { it.videoId == videoId }
    }

    private fun shot(id: Long, video: String) = ShotRow(id, video, id.toDouble(), "storyboard", 3, id.toInt(), "2026-01-01", null, null)

    /** 2026-12-18 10:00 UTC */
    private val start = 1_797_588_000L

    private inner class Env(scope: TestScope) {
        var now = start
        val slept = mutableListOf<Long>()
        val cache = FakeCacheRepo()
        val library = Library()
        val cooldown = Cooldown()
        val daily = Daily()
        val conditions = Conditions()
        var backfillDone = true
        var wall = listOf<ShotRow>()
        var wakes = 0
        var startedAtMs = (start - 60) * 1000
        val thumbs = FileThumbs(File(tmp.root, "thumbs"), Dispatchers.Unconfined, hdRoot = File(tmp.root, "hd720"))
        val bg by lazy {
            HdBackground(
                scope = scope.backgroundScope,
                cache = cache, library = library, cooldown = cooldown, daily = daily, conditions = conditions,
                keeper = HdCacheKeeper(cache, thumbs, newest = { library.newest }, nowSec = { now }),
                backfillDone = { backfillDone },
                onWall = { wall },
                nowSec = { now },
                random = { 0.5 },
                sleep = { ms -> slept += ms; now += ms / 1000 },
                startedAtMs = startedAtMs,
                zone = ZoneOffset.UTC,
            ).also { it.onWake = { wakes++ } }
        }

        /** 截到了：記成「有」 */
        suspend fun done(vararg shots: ShotRow) = shots.forEach { mark(it, "ok") }

        suspend fun mark(s: ShotRow, hd: String, small: String = "ok") {
            cache.putThumbStates(listOf(ThumbStateEntity(s.id, s.videoId, 3, s.frameIndex, small, 0, 0L, null)))
            cache.setHd(ThumbStateEntity(s.id, s.videoId, 3, s.frameIndex, small, 0, 0L, null), hd, null, 0)
        }
    }

    @Test
    fun 前後張先於預取() = runTest {
        val e = Env(this)
        e.library.newest = listOf(shot(10, "n1"))
        e.library.all = e.library.newest
        e.bg.neighbors(listOf(shot(1, "v1")))
        assertEquals(listOf(1L), e.bg.next()!!.map { it.id })
    }

    @Test
    fun 前後張只挑狀態是沒有的_近的先() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        val b = shot(2, "v2")
        val c = shot(3, "v3")
        val d = shot(4, "v2")
        e.mark(a, "ok")
        e.bg.neighbors(listOf(a, b, c, d))
        assertEquals(listOf(2L, 4L), e.bg.next()!!.map { it.id })
    }

    @Test
    fun 預取要開app滿10秒且小圖回填補完() = runTest {
        val e = Env(this)
        e.startedAtMs = e.now * 1000
        e.library.newest = listOf(shot(1, "v1"))
        e.library.all = e.library.newest
        e.backfillDone = false
        assertNull(e.bg.next())
        e.backfillDone = true
        assertEquals(listOf(1L), e.bg.next()!!.map { it.id })
        assertEquals(10_000L, e.slept.first())
    }

    @Test
    fun 剛入庫的排第一_再來照片牆上等截圖的_再來最新的() = runTest {
        val e = Env(this)
        val n = shot(1, "vN")
        val f = shot(2, "vF")
        val w = shot(3, "vW")
        val o = shot(4, "vO")
        e.library.newest = listOf(n)
        e.library.fresh = listOf(f)
        e.library.all = listOf(n, f, w, o)
        e.mark(w, "none", small = "capture")
        e.mark(o, "none", small = "ok")
        e.wall = listOf(o, w)
        val got = mutableListOf<List<Long>>()
        repeat(3) { e.bg.next()!!.also { got += it.map { s -> s.id }; e.done(*it.toTypedArray()) } }
        assertEquals(listOf(listOf(2L), listOf(3L), listOf(1L)), got)
        assertNull(e.bg.next())
    }

    @Test
    fun 挑到一支就回整支影片狀態是沒有的照片() = runTest {
        val e = Env(this)
        val s1 = shot(1, "v1")
        val s2 = shot(2, "v1")
        val s3 = shot(3, "v1")
        e.library.newest = listOf(s1)
        e.library.all = listOf(s1, s2, s3)
        e.mark(s2, "skip")
        assertEquals(listOf(1L, 3L), e.bg.next()!!.map { it.id })
    }

    @Test
    fun 換影片前停5到10秒_同一支不停() = runTest {
        val e = Env(this)
        e.bg.neighbors(listOf(shot(1, "v1")))
        e.bg.next()
        assertEquals(listOf(7_500L), e.slept)
        e.bg.next()
        assertEquals(listOf(7_500L), e.slept)
        assertEquals(1, e.daily.today("2026-12-18"))
        e.bg.neighbors(listOf(shot(2, "v2")))
        e.bg.next()
        assertEquals(listOf(7_500L, 7_500L), e.slept)
        assertEquals(2, e.daily.today("2026-12-18"))
    }

    @Test
    fun 每天100支後停到隔天0點_換日接著補() = runTest {
        val e = Env(this)
        e.daily.counts["2026-12-18"] = 100
        e.bg.neighbors(listOf(shot(1, "v1")))
        assertEquals(listOf(1L), e.bg.next()!!.map { it.id })
        assertEquals(14 * 3_600_000L, e.slept.first())
        assertEquals(1, e.daily.today("2026-12-19"))
    }

    @Test
    fun 被擋進冷卻_冷卻結束自己接著補() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.bg.neighbors(listOf(a))
        e.bg.next()
        e.bg.report(a, HdOutcome.BLOCKED)
        assertEquals(1, e.cooldown.stops)
        assertEquals(listOf(1L), e.bg.next()!!.map { it.id })
        assertEquals(listOf(7_500L, 3_600_000L), e.slept)
    }

    @Test
    fun 抓不到網頁不進冷卻_那支排到後面() = runTest {
        val e = Env(this)
        val x = shot(1, "v1")
        val y = shot(2, "v2")
        e.library.newest = listOf(x, y)
        e.library.all = listOf(x, y)
        assertEquals(listOf(1L), e.bg.next()!!.map { it.id })
        e.bg.report(x, HdOutcome.NO_PAGE)
        assertEquals(0, e.cooldown.stops)
        assertEquals(listOf(2L), e.bg.next()!!.map { it.id })
    }

    @Test
    fun 一直失敗的影片只剩它時才輪回它() = runTest {
        val e = Env(this)
        val x = shot(1, "v1")
        e.library.newest = listOf(x)
        e.library.all = listOf(x)
        e.bg.next()
        e.bg.report(x, HdOutcome.FAILED)
        assertEquals(listOf(1L), e.bg.next()!!.map { it.id })
        // 冷卻之後重挑它，照樣先停一段，不會連續一直抓
        assertEquals(listOf(7_500L, 3_600_000L, 7_500L), e.slept)
    }

    @Test
    fun 截到一半斷網_失敗不算_不冷卻也不排後面() = runTest {
        val e = Env(this)
        val x = shot(1, "v1")
        val y = shot(2, "v2")
        e.library.newest = listOf(x, y)
        e.library.all = listOf(x, y)
        e.bg.next()
        e.conditions.online = false
        assertFalse(e.bg.report(x, HdOutcome.FAILED))
        assertFalse(e.bg.report(x, HdOutcome.NO_PAGE))
        assertEquals(0, e.cooldown.stops)
        e.conditions.online = true
        assertEquals(listOf(1L), e.bg.next()!!.map { it.id })
    }

    @Test
    fun 截到一半開省電_手上這張做完就停() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        val b = shot(2, "v1")
        e.library.newest = listOf(a, b)
        e.library.all = listOf(a, b)
        e.bg.next()
        e.conditions.powerSave = true
        assertFalse(e.bg.report(a, HdOutcome.WRITTEN))
    }

    @Test
    fun 重挑排到後面的影片也算今天一支() = runTest {
        val e = Env(this)
        val x = shot(1, "v1")
        e.library.newest = listOf(x)
        e.library.all = listOf(x)
        e.bg.next()
        e.bg.report(x, HdOutcome.NO_PAGE)
        e.bg.next()
        assertEquals(2, e.daily.today("2026-12-18"))
    }

    @Test
    fun 省電或沒網路回null_條件變了叫醒() = runTest {
        val e = Env(this)
        e.bg.neighbors(listOf(shot(1, "v1")))
        val before = e.wakes
        e.conditions.powerSave = true
        assertNull(e.bg.next())
        e.conditions.powerSave = false
        e.conditions.online = false
        assertNull(e.bg.next())
        runCurrent()
        e.conditions.changes.emit(Unit)
        runCurrent()
        assertTrue(e.wakes > before)
    }

    @Test
    fun 補好一支冷卻次數歸零() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        val b = shot(2, "v1")
        e.bg.neighbors(listOf(a, b))
        e.bg.next()
        e.bg.report(a, HdOutcome.WRITTEN)
        e.bg.report(b, HdOutcome.WRITTEN)
        assertEquals(1, e.cooldown.resets)
    }

    @Test
    fun 背景補圖的狀態() = runTest {
        val e = Env(this)
        assertEquals(HdBackgroundStatus.Running, e.bg.status())
        e.daily.counts["2026-12-18"] = 100
        assertEquals(HdBackgroundStatus.DailyLimit, e.bg.status())
        e.cooldown.until = start + 600
        assertEquals(HdBackgroundStatus.Paused(start + 600), e.bg.status())
    }
}
