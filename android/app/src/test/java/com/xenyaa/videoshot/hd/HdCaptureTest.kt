package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.backfill.YoutubeCooldown
import com.xenyaa.videoshot.core.hd.HdOutcome
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.VideoMeta
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.player.FakeClipPlayer
import com.xenyaa.videoshot.thumbs.FileThumbs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HdCaptureTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val smallBytes = ByteArray(10) { 3 }

    /**
     * 假的轉檔：照正式版的規則，沒有自己的小圖就不比（diff 給 null）；[gate] 不是 null 時等它才回。
     * [diffs] 有值就依序取、用完回 [diff]；回的 720p 是呼叫序號（從 1 起），看得出存的是第幾格
     */
    private inner class FakeCodec : HdCodec {
        var diff: Double? = 8.0
        val diffs = ArrayDeque<Double>()
        var hangOnCall: Int? = null
        var onCall: (Int) -> Unit = {}
        var calls = 0
        var gate: CompletableDeferred<Unit>? = null
        val seenOwn = mutableListOf<File?>()
        override suspend fun process(jpeg: ByteArray, ownSmall: File?): HdImages {
            calls++
            onCall(calls)
            if (calls == hangOnCall) awaitCancellation()
            seenOwn += ownSmall
            gate?.await()
            return HdImages(byteArrayOf(calls.toByte()), smallBytes, if (ownSmall == null) null else diffs.removeFirstOrNull() ?: diff)
        }
    }

    /** 假的背景來源：照順序給一批批照片，記下每張的結果；[asked] 是 next 被叫幾次 */
    private class FakeBackground : HdBackgroundSource {
        val batches = ArrayDeque<List<ShotRow>>()
        val reports = mutableListOf<Pair<Long, HdOutcome>>()
        var asked = 0
        var keepGoing = true
        var throwsLeft = 0
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun next(): List<ShotRow>? {
            asked++
            if (throwsLeft > 0) { throwsLeft--; error("讀不到") }
            // 先決定回什麼再等：等的途中加進來的是下一次的事
            val batch = batches.removeFirstOrNull()
            gate?.let { gate = null; it.await() }
            return batch
        }
        override suspend fun report(shot: ShotRow, outcome: HdOutcome): Boolean {
            reports += shot.id to outcome
            return keepGoing
        }
    }

    private class FakeCooldown : YoutubeCooldown {
        var untilSec = 0L
        var stops = 0
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun until(): Long {
            gate?.await()
            return untilSec
        }
        override suspend fun stop(nowSec: Long): Long {
            stops++
            untilSec = nowSec + 3_600
            return untilSec
        }
        override suspend fun reset() = Unit
    }

    private inner class Env(scope: TestScope, unpaused: Boolean = true) {
        val player = FakeClipPlayer().apply {
            grabJpeg = byteArrayOf(1)
            frameJpeg = byteArrayOf(9, 9)
        }
        val slot = HdPlayerSlot(scope)
        val pages = mutableMapOf<String, WatchPage>()
        val fetched = mutableListOf<String>()
        val thumbs = FileThumbs(
            File(tmp.root, "thumbs"),
            StandardTestDispatcher(scope.testScheduler),
            hdRoot = File(tmp.root, "hd720"),
        )
        val cache = FakeCacheRepo()
        val codec = FakeCodec()
        val deleted = mutableSetOf<Long>()
        val written = mutableListOf<Long>()
        val bg = FakeBackground()
        val cooldown = FakeCooldown()
        val blocked = mutableListOf<Long>()
        val logs = mutableListOf<String>()
        val capture = HdCapture(
            scope = scope,
            slot = slot,
            watchPage = { id -> fetched += id; pages[id] ?: page(id) },
            thumbs = thumbs,
            cache = cache,
            codec = codec,
            shotExists = { it !in deleted },
            nowSec = { 1_000L },
            background = bg,
            cooldown = cooldown,
            log = { logs += it },
        )

        init {
            // 扮演 HdPlayerHost
            scope.backgroundScope.launch { slot.wanted.collect { slot.attach(if (it) player else null) } }
            scope.backgroundScope.launch { capture.written.collect { written += it } }
            scope.backgroundScope.launch { capture.blocked.collect { blocked += it } }
            // 扮演 AppRoot：畫面在前景
            if (unpaused) capture.setPaused(false)
            scope.runCurrent()
            // 回到前景時那一次（沒事）不算，測試從這之後數
            bg.asked = 0
        }

        fun ownSmall(s: ShotRow, bytes: ByteArray = byteArrayOf(5)) {
            thumbs.ownFileOf(s)!!.apply { parentFile!!.mkdirs(); writeBytes(bytes) }
        }

        suspend fun hdState(id: Long): String = cache.thumbState(id)?.hdState ?: "none"

        fun hdExists(s: ShotRow): Boolean = thumbs.hdFileOf(s.videoId, s.id).exists()

        fun loads(): List<String> = player.calls.filter { it.startsWith("load:") }

        fun holds(): List<String> = player.calls.filter { it.startsWith("hold:") }

        fun grabs(): Int = player.calls.count { it == "grab" }

        /** 存下來的是第幾格（假轉檔回的序號） */
        fun savedFrame(s: ShotRow): Int = thumbs.hdFileOf(s.videoId, s.id).readBytes().single().toInt()
    }

    /** 讓工作跑完：advanceUntilIdle 不跑 backgroundScope 裡扮演 HdPlayerHost 的那段，改成往前推夠久的時間 */
    private fun TestScope.settle() {
        advanceTimeBy(60_000)
        runCurrent()
    }

    private fun shot(id: Long, video: String, at: Double = 30.0) =
        ShotRow(id, video, at, "storyboard", 3, 2, "2026-01-01", null, null)

    private fun page(id: String, embed: Boolean = true) =
        WatchPage(FetchResult.OK, VideoMeta(id, "t", "c", "2020-01-01", 600, "public", embed), "spec")

    private fun failed(result: FetchResult) = WatchPage(result, null, null)

    @Test
    fun 截到而且像_存720p與小圖並通知() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.capture.view(a)
        settle()
        val hd = e.thumbs.hdFileOf("v1", 1)
        assertEquals(1, e.savedFrame(a))
        assertArrayEquals(smallBytes, e.thumbs.ownFileOf(a)!!.readBytes())
        val row = e.cache.thumbState(1)!!
        assertEquals("ok", row.hdState)
        assertEquals(hd.length(), row.hdBytes)
        assertEquals(1_000L, row.hdSeenAt)
        assertEquals(listOf(1L), e.written)
        assertTrue("limit720" in e.player.calls)
    }

    @Test
    fun 播放器沒回應時截圖逾時_後面的照樣做() = runTest {
        val e = Env(this)
        e.player.hangs = true
        val first = async { e.capture.screenshot(shot(1, "v1")) }
        settle()
        assertTrue(first.isCompleted)
        assertNull(first.await())
        e.player.hangs = false
        val second = async { e.capture.screenshot(shot(2, "v1")) }
        settle()
        assertArrayEquals(byteArrayOf(9, 9), second.await())
    }

    @Test
    fun 小圖無法取回的截到720p後改成有圖() = runTest {
        val e = Env(this)
        e.cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 3, 2, "lost", 3, 0, "no_storyboard")))
        e.capture.view(shot(1, "v1"))
        settle()
        val row = e.cache.thumbState(1)!!
        assertEquals("ok", row.hdState)
        // 不改的話帳本頁算它「無法取回」，【刪除這些收藏】會連同清楚的圖一起刪掉
        assertEquals("ok", row.state)
        assertNull(row.lostReason)
    }

    @Test
    fun 沒有列時照實記小圖的狀態() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diff = 30.0
        e.pages["v2"] = page("v2", embed = false)
        e.capture.view(a)
        settle()
        e.capture.view(shot(2, "v2"))
        settle()
        // 自己的小圖在：跟回填一樣當成有圖，不留一列「待補」
        assertEquals("ok", e.cache.thumbState(1)!!.state)
        assertEquals("missing", e.cache.thumbState(2)!!.state)
    }

    @Test
    fun 小圖是頂著用的不比直接換() = runTest {
        val e = Env(this)
        e.capture.view(shot(1, "v1"))
        settle()
        assertEquals(listOf<File?>(null), e.codec.seenOwn)
        assertEquals(1, e.grabs())
        assertEquals("ok", e.hdState(1))
    }

    @Test
    fun 第一格像就不找() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diffs += 8.0
        e.capture.view(a)
        settle()
        assertEquals(listOf("hold:30.0"), e.holds())
        assertEquals(1, e.grabs())
        assertEquals(1, e.savedFrame(a))
        assertEquals("ok", e.hdState(1))
    }

    @Test
    fun 不像往附近找到像的就停() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diffs += listOf(30.0, 20.0, 9.0)
        e.capture.view(a)
        settle()
        assertEquals(listOf("hold:30.0", "hold:30.5", "hold:29.5"), e.holds())
        assertEquals(3, e.grabs())
        assertEquals(3, e.savedFrame(a))
        assertEquals("ok", e.hdState(1))
        assertEquals(1, e.logs.size)
        val line = e.logs.single()
        assertTrue(line, "picked=-0.5" in line && "diff=9.0" in line && "tries=3" in line)
    }

    @Test
    fun 都不像存差最小的() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diffs += listOf(30.0, 25.0, 40.0, 18.0, 50.0, 60.0, 70.0, 80.0, 90.0)
        e.capture.view(a)
        settle()
        assertEquals(9, e.grabs())
        assertEquals(4, e.savedFrame(a))
        assertEquals("ok", e.hdState(1))
        assertArrayEquals(smallBytes, e.thumbs.ownFileOf(a)!!.readBytes())
        assertEquals(listOf(1L), e.written)
    }

    @Test
    fun 片頭不往前找() = runTest {
        val e = Env(this)
        val a = shot(1, "v1", at = 0.0)
        e.ownSmall(a)
        e.codec.diff = 30.0
        e.capture.view(a)
        settle()
        assertEquals(listOf("hold:0.0", "hold:0.5", "hold:1.0", "hold:1.5", "hold:2.0"), e.holds())
        assertEquals(5, e.grabs())
        assertEquals("ok", e.hdState(1))
    }

    @Test
    fun 某格截不到跳過() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.player.grabResults += listOf(byteArrayOf(1), null, byteArrayOf(1))
        e.codec.diffs += listOf(30.0, 9.0)
        e.capture.view(a)
        settle()
        assertEquals(2, e.codec.calls)
        assertEquals(2, e.savedFrame(a))
        assertTrue(e.logs.single(), "picked=-0.5" in e.logs.single())
        assertEquals("ok", e.hdState(1))
    }

    @Test
    fun 跳轉失敗停在目前最像的() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diffs += 30.0
        e.codec.onCall = { if (it == 1) e.player.readyAfterCue = false }
        e.capture.view(a)
        settle()
        assertEquals(1, e.grabs())
        assertEquals(1, e.savedFrame(a))
        assertEquals("ok", e.hdState(1))
    }

    @Test
    fun 搜尋途中換看別張_存目前最像的接著做下一張() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        val b = shot(2, "v1", at = 40.0)
        e.ownSmall(a)
        e.ownSmall(b)
        // a 一直不像（沒換看別張的話會找滿 9 格）；換看 b 之後回預設 8.0，b 第一格就像
        e.codec.diff = 30.0
        e.codec.diffs += listOf(30.0, 25.0)
        e.codec.onCall = { if (it == 2) { e.capture.view(b); e.codec.diff = 8.0 } }
        e.capture.view(a)
        settle()
        assertEquals(3, e.codec.calls)
        assertEquals(2, e.savedFrame(a))
        assertEquals(3, e.savedFrame(b))
        assertEquals("ok", e.hdState(1))
        assertEquals("ok", e.hdState(2))
    }

    @Test
    fun 搜尋途中按截圖_不等找完() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diff = 30.0
        var shotResult: kotlinx.coroutines.Deferred<ByteArray?>? = null
        // 假播放器跳轉不會暫停，要當下就排進去（真的 WebView 每一步都會讓出執行緒）
        e.codec.onCall = {
            if (it == 2) shotResult = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { e.capture.screenshot(shot(3, "v1")) }
        }
        e.capture.view(a)
        settle()
        assertEquals(2, e.codec.calls)
        assertEquals("ok", e.hdState(1))
        assertArrayEquals(byteArrayOf(9, 9), shotResult!!.await())
    }

    @Test
    fun 搜尋途中暫停_不存也不記狀態() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diff = 30.0
        e.codec.onCall = { if (it == 2) e.capture.setPaused(true) }
        e.capture.view(a)
        settle()
        assertFalse(e.hdExists(a))
        assertEquals("none", e.hdState(1))
        assertTrue(e.written.isEmpty())
    }

    @Test
    fun 逾時存目前最像的() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.ownSmall(a)
        e.codec.diffs += listOf(30.0, 20.0)
        e.codec.hangOnCall = 3
        e.capture.view(a)
        settle()
        assertEquals(2, e.savedFrame(a))
        assertEquals("ok", e.hdState(1))
    }

    @Test
    fun 不能嵌入記不截_不開播放器() = runTest {
        val e = Env(this)
        e.pages["v1"] = page("v1", embed = false)
        e.capture.view(shot(1, "v1"))
        settle()
        assertEquals("skip", e.hdState(1))
        assertTrue(e.loads().isEmpty())
    }

    @Test
    fun 影片不能播記下來_之後截成功同支其他張改回沒有() = runTest {
        val e = Env(this)
        e.pages["v1"] = failed(FetchResult.VIDEO_UNAVAILABLE)
        e.capture.view(shot(1, "v1"))
        settle()
        e.capture.view(shot(2, "v1"))
        settle()
        assertEquals("unplayable", e.hdState(1))
        assertEquals("unplayable", e.hdState(2))
        assertTrue(e.loads().isEmpty())

        e.pages.remove("v1")
        e.capture.view(shot(1, "v1"))
        settle()
        assertEquals("ok", e.hdState(1))
        assertEquals("none", e.hdState(2))
    }

    @Test
    fun 被擋或抓不到什麼都不記() = runTest {
        val e = Env(this)
        e.pages["v1"] = failed(FetchResult.RATE_LIMITED)
        e.pages["v2"] = failed(FetchResult.FETCH_FAILED)
        e.capture.view(shot(1, "v1"))
        settle()
        e.capture.view(shot(2, "v2"))
        settle()
        assertNull(e.cache.thumbState(1))
        assertNull(e.cache.thumbState(2))
        assertTrue(e.loads().isEmpty())
    }

    @Test
    fun 狀態是有或不截就不做() = runTest {
        val e = Env(this)
        val base = { id: Long -> ThumbStateEntity(id, "v1", 2, 3, "ok", 0, 0, null) }
        e.cache.setHd(base(1), "ok", 5, 100)
        e.cache.setHd(base(2), "skip", null, 0)
        e.capture.view(shot(1, "v1"))
        settle()
        e.capture.view(shot(2, "v1"))
        settle()
        assertTrue(e.fetched.isEmpty())
        assertTrue(e.loads().isEmpty())
    }

    @Test
    fun 同一支影片不重抓watch_page() = runTest {
        val e = Env(this)
        e.capture.view(shot(1, "v1"))
        settle()
        e.capture.view(shot(2, "v1"))
        settle()
        assertEquals(listOf("v1"), e.fetched)
        assertEquals("ok", e.hdState(2))
    }

    @Test
    fun 滑過好幾支只截停下的那張() = runTest {
        val e = Env(this)
        e.player.readyAfterCue = false
        val a = shot(1, "v1")
        val b = shot(2, "v2")
        val c = shot(3, "v3")
        e.capture.view(a)
        advanceTimeBy(500)
        e.capture.view(b)
        advanceTimeBy(500)
        e.capture.view(c)
        e.player.readyAfterCue = true
        settle()
        assertEquals(1, e.player.calls.count { it == "grab" })
        assertTrue(e.player.calls.indexOf("load:v3") < e.player.calls.indexOf("grab"))
        assertFalse(e.hdExists(a))
        assertFalse(e.hdExists(b))
        assertTrue(e.hdExists(c))
        assertEquals(listOf(3L), e.written)
    }

    @Test
    fun 已經截到的做完才換() = runTest {
        val e = Env(this)
        val gate = CompletableDeferred<Unit>()
        e.codec.gate = gate
        val a = shot(1, "v1")
        val b = shot(2, "v2")
        e.capture.view(a)
        advanceTimeBy(1_000)
        assertTrue("grab" in e.player.calls)
        e.capture.view(b)
        gate.complete(Unit)
        settle()
        assertTrue(e.hdExists(a))
        assertTrue(e.hdExists(b))
        assertEquals(listOf(1L, 2L), e.written)
    }

    @Test
    fun 同一支影片的下一張不取消手上那張() = runTest {
        val e = Env(this)
        e.player.readyAfterCue = false
        val a = shot(1, "v1", at = 30.0)
        val b = shot(2, "v1", at = 60.0)
        e.capture.view(a)
        advanceTimeBy(500)
        e.capture.view(b)
        e.player.readyAfterCue = true
        settle()
        assertTrue(e.hdExists(a))
        assertTrue(e.hdExists(b))
        assertEquals(listOf("load:v1"), e.loads())
        assertEquals(listOf(1L, 2L), e.written)
    }

    @Test
    fun 截圖途中照片被刪不留檔() = runTest {
        val e = Env(this)
        val gate = CompletableDeferred<Unit>()
        e.codec.gate = gate
        val a = shot(1, "v1")
        e.capture.view(a)
        advanceTimeBy(1_000)
        e.deleted += 1
        gate.complete(Unit)
        settle()
        assertFalse(e.hdExists(a))
        assertNull(e.cache.thumbState(1))
        assertTrue(e.written.isEmpty())
    }

    @Test
    fun 暫停時取消_恢復後接著做() = runTest {
        val e = Env(this)
        e.player.readyAfterCue = false
        val a = shot(1, "v1")
        e.capture.view(a)
        advanceTimeBy(500)
        e.capture.setPaused(true)
        e.player.readyAfterCue = true
        advanceTimeBy(5_000)
        assertFalse("grab" in e.player.calls)
        assertFalse(e.hdExists(a))
        e.capture.setPaused(false)
        settle()
        assertTrue(e.hdExists(a))
    }

    @Test
    fun 截圖排在前面且滑走不丟() = runTest {
        val e = Env(this)
        e.player.readyAfterCue = false
        val a = shot(1, "v1")
        val b = shot(2, "v2")
        val got = async { e.capture.screenshot(a) }
        advanceTimeBy(500)
        e.capture.view(b)
        e.player.readyAfterCue = true
        settle()
        assertArrayEquals(byteArrayOf(9, 9), got.await())
        assertTrue(e.hdExists(b))
    }

    @Test
    fun 截圖遇到不能播回null() = runTest {
        val e = Env(this)
        e.pages["v1"] = failed(FetchResult.VIDEO_UNAVAILABLE)
        e.pages["v2"] = failed(FetchResult.RATE_LIMITED)
        val one = async { e.capture.screenshot(shot(1, "v1")) }
        val two = async { e.capture.screenshot(shot(2, "v2")) }
        settle()
        assertNull(one.await())
        assertNull(two.await())
        assertTrue(e.loads().isEmpty())
    }

    @Test
    fun 看的那張被擋_沒在冷卻就開始冷卻並通知() = runTest {
        val e = Env(this)
        e.pages["v1"] = failed(FetchResult.RATE_LIMITED)
        e.capture.view(shot(1, "v1"))
        settle()
        assertEquals(1, e.cooldown.stops)
        assertEquals(listOf(1L), e.blocked)
    }

    @Test
    fun 冷卻中看的那張被擋_不加次數照樣通知() = runTest {
        val e = Env(this)
        e.cooldown.untilSec = 2_000
        e.pages["v1"] = failed(FetchResult.RATE_LIMITED)
        e.capture.view(shot(1, "v1"))
        settle()
        assertEquals(0, e.cooldown.stops)
        assertEquals(listOf(1L), e.blocked)
    }

    @Test
    fun 等冷卻時換看別支影片_冷卻照樣開始() = runTest {
        val e = Env(this)
        val gate = CompletableDeferred<Unit>()
        e.cooldown.gate = gate
        e.pages["v1"] = failed(FetchResult.RATE_LIMITED)
        e.capture.view(shot(1, "v1"))
        settle()
        e.capture.view(shot(2, "v2"))
        gate.complete(Unit)
        settle()
        assertEquals(1, e.cooldown.stops)
    }

    @Test
    fun 背景被擋不通知() = runTest {
        val e = Env(this)
        e.pages["v1"] = failed(FetchResult.RATE_LIMITED)
        e.bg.batches += listOf(shot(1, "v1"))
        e.capture.wake()
        settle()
        assertEquals(listOf(1L to HdOutcome.BLOCKED), e.bg.reports)
        assertTrue(e.blocked.isEmpty())
        assertEquals(0, e.cooldown.stops)
    }

    @Test
    fun 被擋的提示這個程序只給一次() = runTest {
        val e = Env(this)
        assertTrue(e.capture.takeBlockedNotice())
        assertFalse(e.capture.takeBlockedNotice())
    }

    @Test
    fun 逾時不記狀態() = runTest {
        val e = Env(this)
        e.player.readyAfterCue = false
        e.capture.view(shot(1, "v1"))
        advanceTimeBy(15_001)
        runCurrent()
        assertEquals("none", e.hdState(1))
        assertFalse("grab" in e.player.calls)
    }

    @Test
    fun 沒有第1級時做背景那批_每張回報結果() = runTest {
        val e = Env(this)
        val a = shot(1, "v1", 10.0)
        val b = shot(2, "v1", 20.0)
        e.bg.batches.addLast(listOf(a, b))
        e.capture.wake()
        settle()
        assertEquals(listOf(1L to HdOutcome.WRITTEN, 2L to HdOutcome.WRITTEN), e.bg.reports)
        assertEquals(1, e.loads().size)
        assertTrue(e.hdExists(a) && e.hdExists(b))
    }

    @Test
    fun 背景只截狀態是沒有的() = runTest {
        val e = Env(this)
        val a = shot(1, "v1")
        e.cache.setHd(ThumbStateEntity(1, "v1", 3, 2, "ok", 0, 0L, null), "unplayable", null, 0)
        e.bg.batches.addLast(listOf(a))
        e.capture.wake()
        settle()
        assertEquals(listOf(1L to HdOutcome.NOT_WANTED), e.bg.reports)
        assertTrue(e.loads().isEmpty())
    }

    @Test
    fun 背景截到一半點開別支影片_放下背景不記狀態() = runTest {
        val e = Env(this)
        val gate = CompletableDeferred<Unit>()
        e.codec.gate = gate
        val a = shot(1, "v1")
        val b = shot(2, "v2")
        e.bg.batches.addLast(listOf(a))
        e.capture.wake()
        advanceTimeBy(5_000)
        runCurrent()
        assertTrue("grab" in e.player.calls)
        e.capture.view(b)
        e.codec.gate = null
        gate.complete(Unit)
        settle()
        assertFalse(e.hdExists(a))
        assertEquals("none", e.hdState(1))
        assertTrue(e.bg.reports.none { it.first == 1L })
        assertTrue(e.hdExists(b))
    }

    @Test
    fun watch_page結果對到回報() = runTest {
        val e = Env(this)
        e.pages["v1"] = failed(FetchResult.RATE_LIMITED)
        e.pages["v2"] = failed(FetchResult.FETCH_FAILED)
        e.pages["v3"] = failed(FetchResult.PARSE_FAILED)
        e.pages["v4"] = failed(FetchResult.VIDEO_UNAVAILABLE)
        (1L..4L).forEach { e.bg.batches.addLast(listOf(shot(it, "v$it"))) }
        e.capture.wake()
        settle()
        e.player.hangs = true
        e.bg.batches.addLast(listOf(shot(5, "v5")))
        e.capture.wake()
        settle()
        assertEquals(
            listOf(
                1L to HdOutcome.BLOCKED, 2L to HdOutcome.NO_PAGE, 3L to HdOutcome.FAILED,
                4L to HdOutcome.RECORDED, 5L to HdOutcome.FAILED,
            ),
            e.bg.reports,
        )
    }

    @Test
    fun 暫停時不跟背景要() = runTest {
        val e = Env(this)
        e.capture.setPaused(true)
        e.bg.batches.addLast(listOf(shot(1, "v1")))
        e.capture.wake()
        settle()
        assertEquals(0, e.bg.asked)
    }

    @Test
    fun 沒有畫面解除暫停前不跟背景要() = runTest {
        val e = Env(this, unpaused = false)
        e.bg.batches.addLast(listOf(shot(1, "v1")))
        e.capture.wake()
        settle()
        assertEquals(0, e.bg.asked)
    }

    @Test
    fun 背景回報說停就放下這批剩下的() = runTest {
        val e = Env(this)
        e.bg.keepGoing = false
        e.bg.batches.addLast(listOf(shot(1, "v1", 10.0), shot(2, "v1", 20.0)))
        e.capture.wake()
        settle()
        assertEquals(listOf(1L to HdOutcome.WRITTEN), e.bg.reports)
    }

    @Test
    fun 跟背景要時出錯_等叫醒才再要() = runTest {
        val e = Env(this)
        e.bg.throwsLeft = 5
        e.capture.wake()
        settle()
        assertEquals(1, e.bg.asked)
    }

    @Test
    fun 要的途中被叫醒_回沒事也再要一次() = runTest {
        val e = Env(this)
        val gate = CompletableDeferred<Unit>()
        e.bg.gate = gate
        e.capture.wake()
        runCurrent()
        assertEquals(1, e.bg.asked)
        e.bg.batches.addLast(listOf(shot(1, "v1")))
        e.capture.wake()
        gate.complete(Unit)
        settle()
        assertEquals(listOf(1L to HdOutcome.WRITTEN), e.bg.reports)
    }

    @Test
    fun 恢復時重新跟背景要() = runTest {
        val e = Env(this)
        e.capture.wake()
        settle()
        assertEquals(1, e.bg.asked)
        e.capture.setPaused(true)
        e.capture.setPaused(false)
        settle()
        assertEquals(2, e.bg.asked)
    }

    @Test
    fun 背景沒事回null後_wake才再要() = runTest {
        val e = Env(this)
        e.capture.wake()
        settle()
        assertEquals(1, e.bg.asked)
        e.capture.view(null)
        settle()
        assertEquals(1, e.bg.asked)
        e.bg.batches.addLast(listOf(shot(1, "v1")))
        e.capture.wake()
        settle()
        assertEquals(listOf(1L to HdOutcome.WRITTEN), e.bg.reports)
    }

    @Test
    fun 等截圖的手動補圖影片不能播_小圖改成無法取回() = runTest {
        val e = Env(this)
        e.pages["v1"] = failed(FetchResult.VIDEO_UNAVAILABLE)
        e.cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", null, null, "capture", 0, 0L, null)))
        e.bg.batches.addLast(listOf(ShotRow(1, "v1", 30.0, "manual", null, null, "2026-01-01", null, null)))
        e.capture.wake()
        settle()
        val row = e.cache.thumbState(1)!!
        assertEquals("lost", row.state)
        assertEquals("video_unavailable", row.lostReason)
        assertEquals("unplayable", row.hdState)
    }
}
