package com.xenyaa.videoshot.backfill

import com.xenyaa.videoshot.core.backfill.BackfillPolicy
import com.xenyaa.videoshot.core.storyboard.Storyboard
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.VideoMeta
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.ShotDeleter
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.repo.FakeLibraryRepo
import com.xenyaa.videoshot.data.repo.model.Page
import com.xenyaa.videoshot.core.paging.ShotCursor
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.HarvestResult
import com.xenyaa.videoshot.thumbs.ThumbKey
import com.xenyaa.videoshot.thumbs.Thumbs
import com.xenyaa.videoshot.thumbs.ThumbSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val SPEC_STRING = "https://i.ytimg.com/sb/v1/x|48#27#100#10#10#0#d#s|320#180#9#3#3#1000#M\$M#s"
private val SPEC = Storyboard.parse(SPEC_STRING)!!
private val LEVEL1 = Storyboard.pickLevel(SPEC, preferred = 1)!!

/** 只實作 `exists`——這個測試不碰真的檔案。 */
private class FakeThumbs(val existing: MutableSet<ThumbKey> = mutableSetOf()) : Thumbs {
    private val manualDir = java.nio.file.Files.createTempDirectory("manual").toFile()
    override fun fileOf(key: ThumbKey) = error("不會用到")
    override fun exists(key: ThumbKey): Boolean = key in existing
    override suspend fun thumbFor(shot: ShotRow): ThumbSource = error("不會用到")
    override suspend fun delete(key: ThumbKey) { existing.remove(key) }
    override suspend fun deleteVideo(videoId: String) { existing.removeAll { it.videoId == videoId } }
    override fun manualFileOf(videoId: String, shotId: Long) = java.io.File(manualDir, "$videoId/S$shotId.webp")
    override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: java.io.File) = false
    override suspend fun deleteManual(videoId: String, shotId: Long) { manualFileOf(videoId, shotId).delete() }
    override suspend fun clearManual() = Unit
}

/** 照片牆的順序（日期新到舊、同日 id 大的先）回最新的那幾張；回填的候選從這裡來 */
private open class ShotsLibrary(private val shots: List<ShotRow>) : FakeLibraryRepo() {
    override suspend fun homeFeed(after: ShotCursor?, limit: Int, upToMonth: String?) =
        Page(shots.sortedWith(compareByDescending<ShotRow> { it.eventDate }.thenByDescending { it.id }).take(limit), null)
    override suspend fun shotsOfVideo(videoId: String) = shots.filter { it.videoId == videoId }
    override suspend fun shotById(id: Long) = shots.firstOrNull { it.id == id }
}

/** 記下被擋了幾次、歸零幾次；被擋一次停一小時 */
private class FakeCooldown(var untilSec: Long = 0L) : YoutubeCooldown {
    var stops = 0
    var resets = 0
    override suspend fun until() = untilSec
    override suspend fun stop(nowSec: Long): Long { stops++; untilSec = nowSec + 3_600; return untilSec }
    override suspend fun reset() { resets++ }
}

class BackfillManagerTest {

    private lateinit var library: FakeLibraryRepo
    private lateinit var cache: FakeCacheRepo
    private lateinit var thumbs: FakeThumbs
    private var now = 1_000_000L
    /** 每讀一次時鐘就往前走幾秒：實機上剛寫的列與「現在」可能差一秒 */
    private var clockStep = 0L
    private var watchPageAnswer: suspend (String) -> WatchPage = { WatchPage(FetchResult.FETCH_FAILED, null, null) }
    /** null＝要抓的格子全部寫好（寫進 [FakeThumbs.existing]）；設了值就照它回報 */
    private var harvestAnswer: HarvestResult? = null

    /** 每次 harvest 收到的（層級, 格號） */
    private val harvested = mutableListOf<Pair<Int, List<Int>>>()

    private var videosDone = 0
    private val priority = BackfillPriority()
    private val fetched = mutableListOf<String>()
    private val cooldown = FakeCooldown()

    private fun manager(videoGapMs: Long = 0L, autoLimit: Int = 1_000, videosPerRun: Int = 50) = BackfillManager(
        libraryRepo = library,
        cacheRepo = cache,
        shotDeleter = ShotDeleter(library, thumbs, cache, Dispatchers.IO),
        thumbs = thumbs,
        fetchWatchPage = { videoId -> fetched += videoId; watchPageAnswer(videoId) },
        harvest = { videoId, _, level, frameIndexes ->
            harvested += level.level to frameIndexes
            val answer = harvestAnswer ?: HarvestResult(frameIndexes.map { ThumbKey(videoId, level.level, it) }, emptyList(), false)
            thumbs.existing += answer.written
            answer
        },
        io = Dispatchers.IO,
        nowSec = { now.also { now += clockStep } },
        sleep = { },
        videoGapMs = videoGapMs,
        onVideoDone = { videosDone++ },
        priority = priority,
        autoLimit = autoLimit,
        videosPerRun = videosPerRun,
        cooldown = cooldown,
    )

    private fun okPage() =
        WatchPage(FetchResult.OK, VideoMeta("v1", "t", "c", "2026-01-01T00:00:00Z", 60, "public", true), SPEC_STRING)

    private fun shotRow(id: Long, videoId: String, frameIndex: Int, sbLevel: Int, atSec: Double = 0.0, date: String = "2026-01-01") = ShotRow(
        id = id, videoId = videoId, atSec = atSec, source = "storyboard",
        frameIndex = frameIndex, sbLevel = sbLevel, eventDate = date, place = null, description = null,
    )

    private fun manualRow(id: Long, atSec: Double) = shotRow(id, "v1", 0, 0, atSec).copy(source = "manual", frameIndex = null, sbLevel = null)

    private val dec = shotRow(1, "a-dec", 0, 3, date = "2026-12-01")
    private val aug = shotRow(2, "b-aug", 0, 3, date = "2026-08-01")
    private val jun = shotRow(3, "c-jun", 0, 3, date = "2026-06-01")

    @Test
    fun 缺檔又沒列的補一列_已追蹤的lost不動() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 0, 3), shotRow(2, "v1", 1, 3)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(2, "v1", 3, 1, "lost", 6, 0L, "video_unavailable")))
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.FETCH_FAILED, null, null) }

        manager().runBatch()

        assertEquals(1, cache.thumbState(1)!!.attempts)
        assertEquals("lost", cache.thumbState(2)!!.state)
    }

    @Test
    fun 標成ok但檔案不見的改回missing() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 0, 3), shotRow(2, "v1", 1, 3)))
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(1, "v1", 3, 0, "ok", 0, 0L, null),
                ThumbStateEntity(2, "v1", 3, 1, "ok", 0, 0L, null),
            )
        )
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("v1", 3, 1))) // 只有第 1 格的檔案還在
        watchPageAnswer = { WatchPage(FetchResult.FETCH_FAILED, null, null) }

        manager().runBatch()

        assertEquals("missing", cache.thumbState(1)!!.state)
        assertEquals("ok", cache.thumbState(2)!!.state)
    }

    /** scott 停在 8 月：畫面上的那支先補，再往舊的，最後補比畫面新的（規格第十一節步驟 3） */
    @Test
    fun 先補畫面上的_再從畫面日期往舊補() = runTest {
        library = ShotsLibrary(listOf(dec, aug, jun))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }
        priority.show(aug)

        manager().runBatch()

        assertEquals(listOf("b-aug", "c-jun", "a-dec"), fetched)
    }

    @Test
    fun 只補最新的一千張() = runTest {
        library = ShotsLibrary(listOf(dec, aug, jun))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }

        manager(autoLimit = 2).runBatch()

        assertEquals(listOf("a-dec", "b-aug"), fetched)
        assertNull(cache.thumbState(3))
    }

    @Test
    fun 畫面上在等的舊照片也補() = runTest {
        library = ShotsLibrary(listOf(dec, aug, jun))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }
        priority.show(jun)

        manager(autoLimit = 2).runBatch()

        assertEquals(listOf("c-jun", "b-aug", "a-dec"), fetched)
    }

    @Test
    fun 跑到一半出現在畫面上的影片下一支就補() = runTest {
        library = ShotsLibrary(listOf(dec, aug, jun))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { videoId ->
            if (videoId == "a-dec") priority.show(jun)
            WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null)
        }

        manager(autoLimit = 2).runBatch()

        assertEquals(listOf("a-dec", "c-jun", "b-aug"), fetched)
    }

    /** 階段 24 的全圖庫掃描替舊照片寫過的 missing 列：不在候選裡就不補，也不讓工作一直自我重排 */
    /** 實機走查抓到：補列時讀的時間比挑到期時晚一秒，剛補的列這一輪不算到期，工作就結束了 */
    @Test
    fun 剛補的列當輪就補() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        clockStep = 1
        watchPageAnswer = { WatchPage(FetchResult.FETCH_FAILED, null, null) }

        manager().runBatch()

        assertEquals(listOf("v1"), fetched)
    }

    @Test
    fun 候選以外的舊列不補也不算還有() = runTest {
        library = ShotsLibrary(listOf(dec, jun))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(3, "c-jun", 3, 0, "missing", 0, 0L, null)))
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("a-dec", 3, 0)))

        val result = manager(autoLimit = 1).runBatch()

        assertEquals(BackfillRunResult.Idle, result)
        assertEquals(emptyList<String>(), fetched)
    }

    @Test
    fun 一次最多補五十支() = runTest {
        library = ShotsLibrary(listOf(dec, aug, jun))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }

        val result = manager(videosPerRun = 2).runBatch()

        assertEquals(2, fetched.size)
        assertEquals(BackfillRunResult.Continued(remaining = true), result)
    }

    /** 畫面上等回填的格子靠這個通知重讀：每支影片處理完叫一次，不論寫好還是判定 lost */
    @Test
    fun 每支影片處理完通知一次() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3), shotRow(101, "v2", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }

        manager().runBatch()

        assertEquals(2, videosDone)
    }

    @Test
    fun 影片不存在或沒storyboard直接轉lost() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }

        manager().runBatch()

        val state = cache.thumbState(100)!!
        assertEquals("lost", state.state)
        assertEquals("video_unavailable", state.lostReason)
    }

    @Test
    fun 網路錯誤增加次數並排入退避() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "missing", 2, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.FETCH_FAILED, null, null) }

        manager().runBatch()

        val state = cache.thumbState(100)!!
        assertEquals("missing", state.state)
        assertEquals(3, state.attempts)
        assertEquals(now + 4 * 86_400L, state.nextTryAt) // attempts=3 → 4 天
    }

    @Test
    fun 網路錯誤超過門檻轉lost() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "missing", 5, 0L, null))) // 這次是第 6 次
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.FETCH_FAILED, null, null) }

        manager().runBatch()

        val state = cache.thumbState(100)!!
        assertEquals("lost", state.state)
        assertEquals("retries_exhausted", state.lostReason)
    }

    @Test
    fun 冷卻中回暫停並帶停到幾點() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        cooldown.untilSec = now + 600

        assertEquals(BackfillRunResult.Paused(now + 600), manager().runBatch())
        assertEquals(emptyList<String>(), fetched)
    }

    @Test
    fun 被擋住時停下並記一次() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3), shotRow(101, "v2", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        var calls = 0
        watchPageAnswer = { calls++; WatchPage(FetchResult.RATE_LIMITED, null, null) }

        val result = manager().runBatch()

        assertEquals(BackfillRunResult.Paused(now + 3_600), result)
        assertEquals(1, cooldown.stops)
        assertEquals(1, calls) // 只打了第一支就暫停，沒有繼續打第二支
        // 兩支影片的 attempts 都不變 —— 不是它們的錯
        assertEquals(0, cache.thumbState(100)!!.attempts)
        assertEquals(0, cache.thumbState(101)!!.attempts)
    }

    /** 可能是被擋（機器人確認頁），也可能只有這支的頁面怪：停下，這支排到後面，冷卻完先補別支 */
    @Test
    fun 解析失敗也停並把那支排到後面() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.PARSE_FAILED, null, null) }

        assertEquals(BackfillRunResult.Paused(now + 3_600), manager().runBatch())
        assertEquals(1, cooldown.stops)
        val state = cache.thumbState(100)!!
        assertEquals(1, state.attempts)
        assertTrue(state.nextTryAt > now)
    }

    @Test
    fun 處理一支時丟例外也停下() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { throw IllegalStateException("回應怪怪的") }

        assertEquals(BackfillRunResult.Paused(now + 3_600), manager().runBatch())
        assertEquals(1, cooldown.stops)
    }

    /** 審查抓到：每次都在同一支出錯的話，冷卻完又先挑它，其他照片永遠補不到 */
    @Test
    fun 例外那支冷卻完不再先挑() = runTest {
        library = ShotsLibrary(listOf(dec, aug))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { videoId ->
            if (videoId == "a-dec") throw IllegalStateException("這支每次都壞")
            WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null)
        }

        manager().runBatch()
        cooldown.untilSec = 0L // 冷卻結束
        manager().runBatch()

        assertEquals(listOf("a-dec", "b-aug"), fetched)
        assertTrue(cache.thumbState(1)!!.nextTryAt > now)
    }

    @Test
    fun 補完一支就歸零() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 0, 1)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { okPage() }

        manager().runBatch()

        assertEquals("ok", cache.thumbState(1)!!.state)
        assertEquals(1, cooldown.resets)
    }

    @Test
    fun 抓不到網頁不進冷卻() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.FETCH_FAILED, null, null) }

        manager().runBatch()

        assertEquals(0, cooldown.stops)
        assertEquals(now + BackfillPolicy.nextTryAt(0, 1), cache.thumbState(100)!!.nextTryAt)
    }

    @Test
    fun 抓得到就照harvest結果標成ok並清掉失敗計數() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 0, 1)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 1, 0, "missing", 2, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { okPage() }
        harvestAnswer = HarvestResult(written = listOf(ThumbKey("v1", 1, 0)), failed = emptyList(), degradedToCover = false)

        manager().runBatch()

        val state = cache.thumbState(1)!!
        assertEquals("ok", state.state)
        assertEquals(0, state.attempts)
    }

    @Test
    fun 沒有到期的格子就是閒置() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "missing", 0, now + 999, null)))
        thumbs = FakeThumbs()

        assertEquals(BackfillRunResult.Idle, manager().runBatch())
    }

    @Test
    fun 進度只算最新的一千張() = runTest {
        library = ShotsLibrary(listOf(dec, aug, jun))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(3, "c-jun", 3, 0, "lost", 6, 0L, "retries_exhausted")))
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("a-dec", 3, 0)))

        assertEquals(BackfillProgress(done = 1, total = 2, lostCount = 1), manager(autoLimit = 2).progress())

        thumbs.existing += ThumbKey("b-aug", 3, 0)
        val all = manager(autoLimit = 2).progress()
        assertEquals(all.total, all.done)
    }

    /** 審查抓到：最新的裡有抓不回來或等截圖的，進度永遠到不了頂，帳號頁一直掛著「回填中」 */
    @Test
    fun 進度不算抓不回來與等截圖的() = runTest {
        library = ShotsLibrary(listOf(dec, aug, jun))
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(2, "b-aug", 3, 0, "lost", 6, 0L, "video_unavailable"),
                ThumbStateEntity(3, "c-jun", null, null, "capture", 0, 0L, null),
            )
        )
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("a-dec", 3, 0)))

        assertEquals(BackfillProgress(done = 1, total = 1, lostCount = 1), manager().progress())
    }

    @Test
    fun 頂著的格在就算有圖() = runTest {
        library = ShotsLibrary(listOf(manualRow(7, 4.2)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(7, "v1", 1, 4, "ok", 0, 0L, null)))
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("v1", 1, 4)))

        assertEquals(BackfillProgress(done = 1, total = 1, lostCount = 0), manager().progress())
    }

    @Test
    fun 稍後重試把lost重設成missing() = runTest {
        library = FakeLibraryRepo()
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "lost", 6, 0L, "video_unavailable")))
        thumbs = FakeThumbs()

        manager().retryLost()

        assertEquals("missing", cache.thumbState(100)!!.state)
    }

    @Test
    fun 刪除這些收藏只刪lost對應的那幾張shot() = runTest {
        var deletedIds = mutableListOf<Long>()
        library = object : ShotsLibrary(listOf(shotRow(1, "v1", 0, 3), shotRow(2, "v1", 1, 3))) {
            override suspend fun deleteShot(id: Long) { deletedIds += id }
        }
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(1, "v1", 3, 0, "lost", 6, 0L, "video_unavailable"),
                ThumbStateEntity(2, "v1", 3, 1, "ok", 0, 0L, null), // 同一支影片,這格沒事不該被刪
            )
        )
        thumbs = FakeThumbs()

        manager().deleteLostShots()

        assertEquals(listOf(1L), deletedIds)
    }

    /**
     * 全分支最終審查 Critical：`SheetHarvester.harvestFrames` 對「目標檔案已經存在」的格子
     * 完全不回報（既不在 written 也不在 failed）。這種列如果進到處理迴圈就會永遠卡在
     * missing，每一輪都白抓一次 watch page、`remaining` 恆為 true 讓 Worker 無限自我重排。
     */
    @Test
    fun 到期格子檔案其實已經存在時直接標成ok不重新下載() = runTest {
        library = ShotsLibrary(listOf(shotRow(100, "v1", 0, 3)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "missing", 2, 0L, null)))
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("v1", 3, 0))) // 檔案已經在
        var watchPageCalls = 0
        watchPageAnswer = { watchPageCalls++; WatchPage(FetchResult.FETCH_FAILED, null, null) }

        manager().runBatch()

        val state = cache.thumbState(100)!!
        assertEquals("ok", state.state)
        assertEquals(0, state.attempts)
        assertEquals(0, watchPageCalls) // 根本不需要抓 watch page
    }

    /** 同一個 Critical 的第二半：真的進到 harvest、但 harvest 一個字都沒回報的格子也不能放著。 */
    @Test
    fun harvest完全沒回報的格子當失敗處理不會卡在missing() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 0, 1)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 1, 0, "missing", 2, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { okPage() }
        harvestAnswer = HarvestResult(emptyList(), emptyList(), false) // 既不在 written 也不在 failed

        manager().runBatch()

        val state = cache.thumbState(1)!!
        assertEquals("missing", state.state)
        assertEquals(3, state.attempts)
    }

    /** harvest 明確回報 failed 的格子照樣走退避（修 Critical 時這條路徑不能被換掉）。 */
    @Test
    fun harvest回報失敗的格子增加次數並排入退避() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 0, 1)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 1, 0, "missing", 2, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { okPage() }
        harvestAnswer = HarvestResult(written = emptyList(), failed = listOf(0), degradedToCover = false)

        manager().runBatch()

        val state = cache.thumbState(1)!!
        assertEquals("missing", state.state)
        assertEquals(3, state.attempts)
        assertEquals(now + 4 * 86_400L, state.nextTryAt)
    }

    /**
     * 同一支影片可能因為兩次取圖之間 YouTube 換過 storyboard spec，而留下不同 `sbLevel` 的照片。
     * level 9 已經不在，拿 level 1 最接近秒數的那一格頂著；兩張都抓同一層，watch page 只抓一次、sheet 一起抓
     */
    @Test
    fun 同一支影片有兩個層級時一起處理但watchpage只抓一次() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 0, 1), shotRow(2, "v1", 2, 9, atSec = 4.2)))
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(1, "v1", 1, 0, "missing", 0, 0L, null),
                ThumbStateEntity(2, "v1", 9, 2, "missing", 0, 0L, null),
            )
        )
        thumbs = FakeThumbs()
        var watchPageCalls = 0
        watchPageAnswer = { watchPageCalls++; okPage() }

        manager().runBatch()

        val standIn = Storyboard.frameAt(LEVEL1, 4.2).frameIndex
        assertEquals(1, watchPageCalls)
        assertEquals(listOf(1 to listOf(0, standIn)), harvested)
        assertEquals("ok", cache.thumbState(1)!!.state)
        val moved = cache.thumbState(2)!!
        assertEquals("ok", moved.state)
        assertEquals(1, moved.sbLevel)
        assertEquals(standIn, moved.frameIndex)
    }

    /** 換了一層時拿最接近收藏秒數的那一格頂著，記在 thumb_state（規格第十一節 2b）；照片自己的層級與格號不動 */
    @Test
    fun 換層級時記下頂著的那一格() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 2, 9, atSec = 4.2)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 9, 2, "missing", 0, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { okPage() }

        manager().runBatch()

        val expected = Storyboard.frameAt(LEVEL1, 4.2).frameIndex
        assertEquals(listOf(LEVEL1.level to listOf(expected)), harvested)
        val state = cache.thumbState(1)!!
        assertEquals("ok", state.state)
        assertEquals(LEVEL1.level, state.sbLevel)
        assertEquals(expected, state.frameIndex)
    }

    /** 很短的片只有沒計時的 L0（2026-10-31）：別的層級的照片換算不到 L0 的格子，不可以全都對到第 0 格。 */
    @Test
    fun 層級不見而只剩沒計時的L0時照樣走退避() = runTest {
        library = ShotsLibrary(listOf(shotRow(1, "v1", 2, 3, atSec = 4.2)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 3, 2, "missing", 0, 0L, null)))
        thumbs = FakeThumbs()
        val onlyL0 = "https://i.ytimg.com/sb/v1/x|48#27#100#10#10#0#default#s"
        watchPageAnswer = { WatchPage(FetchResult.OK, VideoMeta("v1", "t", "c", "2026-01-01T00:00:00Z", 10, "unlisted", true), onlyL0) }

        manager().runBatch()

        assertEquals(emptyList<Pair<Int, List<Int>>>(), harvested)
        assertEquals(1, cache.thumbState(1)!!.attempts)
    }

    /** 入庫後、搬檔前被殺：手動補圖沒有 S 檔也沒有列，要補一列排進回填 */
    @Test
    fun 手動補圖沒有S檔也沒有列時補一列missing() = runTest {
        library = ShotsLibrary(listOf(manualRow(7, 4.2)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()

        manager().runBatch()

        val state = cache.thumbState(7)!!
        assertEquals("missing", state.state)
        assertEquals(null, state.sbLevel)
    }

    @Test
    fun 手動補圖有S檔就不排回填() = runTest {
        library = ShotsLibrary(listOf(manualRow(7, 4.2)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        thumbs.manualFileOf("v1", 7).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }

        manager().runBatch()

        assertEquals(null, cache.thumbState(7))
        assertEquals(emptyList<String>(), fetched)
    }

    @Test
    fun 手動補圖回填後記下頂著的那一格() = runTest {
        library = ShotsLibrary(listOf(manualRow(7, 4.2)))
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { okPage() }

        manager().runBatch()

        val expected = Storyboard.frameAt(LEVEL1, 4.2).frameIndex
        assertEquals(listOf(LEVEL1.level to listOf(expected)), harvested)
        val state = cache.thumbState(7)!!
        assertEquals("ok", state.state)
        assertEquals(LEVEL1.level, state.sbLevel)
        assertEquals(expected, state.frameIndex)
    }

    /** 規格第十一節：沒有逐段縮圖時手動補圖不標 lost，照片牆顯示沙漏，等截圖工作補（階段 27） */
    @Test
    fun 手動補圖沒有逐段縮圖時不標lost() = runTest {
        library = ShotsLibrary(listOf(manualRow(7, 4.2), shotRow(1, "v1", 0, 1)))
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(7, "v1", null, null, "missing", 0, 0L, null),
                ThumbStateEntity(1, "v1", 1, 0, "missing", 0, 0L, null),
            )
        )
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.NO_STORYBOARD, null, null) }

        manager().runBatch()

        assertEquals("capture", cache.thumbState(7)!!.state)
        assertEquals("lost", cache.thumbState(1)!!.state)
        assertEquals("no_storyboard", cache.thumbState(1)!!.lostReason)
    }

    /** 頂著用的那一格是別張照片自己的檔、而那張被刪了：狀態是 ok 但檔案不在，要重抓 */
    @Test
    fun 頂著的那一格被刪掉時改回missing() = runTest {
        library = ShotsLibrary(listOf(manualRow(7, 4.2)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(7, "v1", 1, 4, "ok", 0, 0L, null)))
        thumbs = FakeThumbs()

        manager().runBatch()

        assertEquals("missing", cache.thumbState(7)!!.state)
    }

    /** 要抓的那一格已經是別張照片自己的檔：harvest 不回報它，但檔案在就算好了 */
    @Test
    fun 要抓的格檔案已經在也算ok() = runTest {
        val frame = Storyboard.frameAt(LEVEL1, 4.2).frameIndex
        library = ShotsLibrary(listOf(manualRow(7, 4.2)))
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(7, "v1", null, null, "missing", 0, 0L, null)))
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("v1", LEVEL1.level, frame)))
        watchPageAnswer = { okPage() }
        harvestAnswer = HarvestResult(emptyList(), emptyList(), false)

        manager().runBatch()

        assertEquals("ok", cache.thumbState(7)!!.state)
        assertEquals(frame, cache.thumbState(7)!!.frameIndex)
    }
}
