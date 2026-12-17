package com.xenyaa.videoshot.backfill

import com.xenyaa.videoshot.core.storyboard.Storyboard
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.VideoMeta
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.ShotDeleter
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.repo.FakeLibraryRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.HarvestResult
import com.xenyaa.videoshot.thumbs.RelocatedFrame
import com.xenyaa.videoshot.thumbs.ThumbKey
import com.xenyaa.videoshot.thumbs.Thumbs
import com.xenyaa.videoshot.thumbs.ThumbSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val SPEC_STRING = "https://i.ytimg.com/sb/v1/x|48#27#100#10#10#0#d#s|320#180#9#3#3#1000#M\$M#s"
private val SPEC = Storyboard.parse(SPEC_STRING)!!
private val LEVEL1 = Storyboard.pickLevel(SPEC, preferred = 1)!!

/** 只實作 `exists`——這個測試不碰真的檔案。 */
private class FakeThumbs(private val existing: MutableSet<ThumbKey> = mutableSetOf()) : Thumbs {
    override fun fileOf(key: ThumbKey) = error("不會用到")
    override fun exists(key: ThumbKey): Boolean = key in existing
    override suspend fun thumbFor(shot: ShotRow): ThumbSource = error("不會用到")
    override suspend fun delete(key: ThumbKey) { existing.remove(key) }
    override suspend fun deleteVideo(videoId: String) { existing.removeAll { it.videoId == videoId } }
    override fun manualFileOf(videoId: String, shotId: Long) = java.io.File("/unused/$videoId/S$shotId.webp")
    override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: java.io.File) = false
    override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
    override suspend fun clearManual() = Unit
}

class BackfillManagerTest {

    private lateinit var library: FakeLibraryRepo
    private lateinit var cache: FakeCacheRepo
    private lateinit var thumbs: FakeThumbs
    private var now = 1_000_000L
    private var watchPageAnswer: suspend (String) -> WatchPage = { WatchPage(FetchResult.FETCH_FAILED, null, null) }
    private var harvestAnswer: HarvestResult = HarvestResult(emptyList(), emptyList(), false)

    /** null＝沿用 [harvestAnswer]；設了值就只給重新定位那條路徑用（兩條路徑要不同結果時）。 */
    private var relocatedAnswer: HarvestResult? = null

    // 重新定位的座標換算（規格第十一節步驟 2b）是這個功能最微妙的一段邏輯，只有捕捉下來才
    // 驗得到 BackfillManager 到底算出什麼 RelocatedFrame 餵給 harvestRelocated
    private var capturedRelocatedFrames: List<RelocatedFrame>? = null
    private var capturedRelocatedTargetLevel: Int? = null
    private var capturedRelocatedSourceLevel: Int? = null
    private var capturedHarvestFrameIndexes: List<Int>? = null

    private var videosDone = 0
    private val priority = BackfillPriority()
    private val fetched = mutableListOf<String>()

    private fun manager(videoGapMs: Long = 0L) = BackfillManager(
        libraryRepo = library,
        cacheRepo = cache,
        shotDeleter = ShotDeleter(library, thumbs, cache, Dispatchers.IO),
        thumbs = thumbs,
        fetchWatchPage = { videoId -> fetched += videoId; watchPageAnswer(videoId) },
        harvest = { _, _, _, frameIndexes ->
            capturedHarvestFrameIndexes = frameIndexes
            harvestAnswer
        },
        harvestRelocated = { _, _, targetLevel, sourceLevel, frames ->
            capturedRelocatedTargetLevel = targetLevel
            capturedRelocatedSourceLevel = sourceLevel.level
            capturedRelocatedFrames = frames
            relocatedAnswer ?: harvestAnswer
        },
        io = Dispatchers.IO,
        nowSec = { now },
        sleep = { },
        videoGapMs = videoGapMs,
        onVideoDone = { videosDone++ },
        priority = priority,
    )

    private fun okPage() =
        WatchPage(FetchResult.OK, VideoMeta("v1", "t", "c", "2026-01-01T00:00:00Z", 60, "public", true), SPEC_STRING)

    private fun shotRow(id: Long, videoId: String, frameIndex: Int, sbLevel: Int, atSec: Double = 0.0) = ShotRow(
        id = id, videoId = videoId, atSec = atSec, source = "storyboard",
        frameIndex = frameIndex, sbLevel = sbLevel, eventDate = "2026-01-01", place = null, description = null,
    )

    @Test
    fun 掃描把缺檔的格子標成missing_已追蹤的不覆蓋() = runTest {
        library = object : FakeLibraryRepo() {
            override suspend fun storyboardShots() = listOf(shotRow(1, "v1", 0, 3), shotRow(2, "v1", 1, 3))
        }
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(2, "v1", 3, 1, "lost", 6, 0L, "video_unavailable")))
        thumbs = FakeThumbs() // 兩格都不存在檔案

        manager().scanForMissing()

        assertEquals("missing", cache.thumbState(1)!!.state)
        assertEquals("lost", cache.thumbState(2)!!.state) // 已追蹤的沒被掃描蓋掉
    }

    @Test
    fun 掃描把標成ok但檔案不見的改回missing() = runTest {
        library = object : FakeLibraryRepo() {
            override suspend fun storyboardShots() = listOf(shotRow(1, "v1", 0, 3), shotRow(2, "v1", 1, 3))
        }
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(1, "v1", 3, 0, "ok", 0, 0L, null),
                ThumbStateEntity(2, "v1", 3, 1, "ok", 0, 0L, null),
            )
        )
        thumbs = FakeThumbs(mutableSetOf(ThumbKey("v1", 3, 1))) // 只有第 1 格的檔案還在

        manager().scanForMissing()

        assertEquals("missing", cache.thumbState(1)!!.state)
        assertEquals("ok", cache.thumbState(2)!!.state)
    }

    /** scott 停在 8 月：畫面上的那支先補，再往舊的，最後補比畫面新的（規格第十一節步驟 3） */
    @Test
    fun 先補畫面上的_再從畫面日期往舊補() = runTest {
        library = object : FakeLibraryRepo() {
            override suspend fun storyboardShots() = listOf(
                shotRow(1, "a-dec", 0, 3).copy(eventDate = "2026-12-01"),
                shotRow(2, "b-aug", 0, 3).copy(eventDate = "2026-08-01"),
                shotRow(3, "c-jun", 0, 3).copy(eventDate = "2026-06-01"),
            )
        }
        cache = FakeCacheRepo()
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }
        priority.show("b-aug", "2026-08-01")

        manager().runBatch()

        assertEquals(listOf("b-aug", "c-jun", "a-dec"), fetched)
    }

    /** 畫面上等回填的格子靠這個通知重讀：每支影片處理完叫一次，不論寫好還是判定 lost */
    @Test
    fun 每支影片處理完通知一次() = runTest {
        library = FakeLibraryRepo()
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(100, "v1", 3, 0, "missing", 0, 0L, null),
                ThumbStateEntity(101, "v2", 3, 0, "missing", 0, 0L, null),
            )
        )
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }

        manager().runBatch()

        assertEquals(2, videosDone)
    }

    @Test
    fun 影片不存在或沒storyboard直接轉lost() = runTest {
        library = FakeLibraryRepo()
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "missing", 0, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.VIDEO_UNAVAILABLE, null, null) }

        manager().runBatch()

        val state = cache.thumbState(100)!!
        assertEquals("lost", state.state)
        assertEquals("video_unavailable", state.lostReason)
    }

    @Test
    fun 網路錯誤增加次數並排入退避() = runTest {
        library = FakeLibraryRepo()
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
        library = FakeLibraryRepo()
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
    fun 遇到429整批暫停不繼續處理下一支影片() = runTest {
        library = FakeLibraryRepo()
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(100, "v1", 3, 0, "missing", 0, 0L, null),
                ThumbStateEntity(101, "v2", 3, 0, "missing", 0, 0L, null),
            )
        )
        thumbs = FakeThumbs()
        var calls = 0
        watchPageAnswer = { calls++; WatchPage(FetchResult.RATE_LIMITED, null, null) }

        val result = manager().runBatch()

        assertEquals(BackfillRunResult.Paused, result)
        assertEquals(1, calls) // 只打了第一支就暫停，沒有繼續打第二支
        // 兩支影片的 attempts 都不變 —— 不是它們的錯
        assertEquals(0, cache.thumbState(100)!!.attempts)
        assertEquals(0, cache.thumbState(101)!!.attempts)
    }

    @Test
    fun 頁面結構解析失敗也視同暫停() = runTest {
        library = FakeLibraryRepo()
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "missing", 0, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.PARSE_FAILED, null, null) }

        assertEquals(BackfillRunResult.Paused, manager().runBatch())
    }

    @Test
    fun 抓得到就照harvest結果標成ok並清掉失敗計數() = runTest {
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String) = listOf(shotRow(1, "v1", 0, 1))
        }
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 1, 0, "missing", 2, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.OK, VideoMeta("v1", "t", "c", "2026-01-01T00:00:00Z", 60, "public", true), SPEC_STRING) }
        harvestAnswer = HarvestResult(written = listOf(ThumbKey("v1", 1, 0)), failed = emptyList(), degradedToCover = false)

        manager().runBatch()

        val state = cache.thumbState(1)!!
        assertEquals("ok", state.state)
        assertEquals(0, state.attempts)
    }

    @Test
    fun 沒有到期的格子就是閒置() = runTest {
        library = FakeLibraryRepo()
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 3, 0, "missing", 0, now + 999, null)))
        thumbs = FakeThumbs()

        assertEquals(BackfillRunResult.Idle, manager().runBatch())
    }

    @Test
    fun 進度是ok與missing的計數lost另外算() = runTest {
        library = FakeLibraryRepo()
        cache = FakeCacheRepo()
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(100, "v1", 3, 0, "ok", 0, 0L, null),
                ThumbStateEntity(101, "v1", 3, 1, "missing", 0, 0L, null),
                ThumbStateEntity(102, "v1", 3, 2, "lost", 6, 0L, "retries_exhausted"),
            )
        )
        thumbs = FakeThumbs()

        val progress = manager().progress()

        assertEquals(1, progress.done)
        assertEquals(2, progress.total) // ok(1) + missing(1)，不含 lost
        assertEquals(1, progress.lostCount)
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
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String) =
                if (videoId == "v1") listOf(shotRow(1, "v1", 0, 3), shotRow(2, "v1", 1, 3)) else emptyList()
            override suspend fun shotById(id: Long) = if (id == 1L) shotRow(1, "v1", 0, 3) else null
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

    @Test
    fun 重新定位找不到對應shot的格子照樣走退避而不是卡住() = runTest {
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String): List<ShotRow> = emptyList()  // 孤兒：沒有對應的shot
        }
        cache = FakeCacheRepo()
        // 用一個不存在於SPEC的sbLevel（9），強制觸發relocation分支
        // （因為pickLevel會從available levels回落到不同的level）
        cache.putThumbStates(listOf(ThumbStateEntity(100, "v1", 9, 0, "missing", 0, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { WatchPage(FetchResult.OK, VideoMeta("v1", "t", "c", "2026-01-01T00:00:00Z", 60, "public", true), SPEC_STRING) }
        harvestAnswer = HarvestResult(written = emptyList(), failed = emptyList(), degradedToCover = false)

        manager().runBatch()

        // 修復前：entry 會被 mapNotNull 悄悄丟掉，attempts 永遠不會增加（卡在 missing）
        // 修復後：entry 應該被送進 markRetryOrGiveUp，attempts 應該增加到 1
        val state = cache.thumbState(100)!!
        assertEquals(1, state.attempts)
    }

    /**
     * 全分支最終審查 Critical：`SheetHarvester.harvestFrames` 對「目標檔案已經存在」的格子
     * 完全不回報（既不在 written 也不在 failed）。這種列如果進到處理迴圈就會永遠卡在
     * missing，每一輪都白抓一次 watch page、`remaining` 恆為 true 讓 Worker 無限自我重排。
     */
    @Test
    fun 到期格子檔案其實已經存在時直接標成ok不重新下載() = runTest {
        library = FakeLibraryRepo()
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
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String) = listOf(shotRow(1, "v1", 0, 1))
        }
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
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String) = listOf(shotRow(1, "v1", 0, 1))
        }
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
     * 全分支最終審查 Important：同一支影片可能因為兩次取圖之間 YouTube 換過 storyboard spec，
     * 而留下不同 `sbLevel` 的 shot。兩個層級群組都要處理到，但 watch page 只該抓一次。
     * 這裡 level 1 存在於 SPEC（走 harvest），level 9 不存在（回落到 level 1、走 harvestRelocated）。
     */
    @Test
    fun 同一支影片有兩個層級時各自處理但watchpage只抓一次() = runTest {
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String) =
                listOf(shotRow(1, "v1", 0, 1), shotRow(2, "v1", 2, 9, atSec = 4.2))
        }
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
        harvestAnswer = HarvestResult(written = listOf(ThumbKey("v1", 1, 0)), failed = emptyList(), degradedToCover = false)
        relocatedAnswer = HarvestResult(written = listOf(ThumbKey("v1", 9, 2)), failed = emptyList(), degradedToCover = false)

        manager().runBatch()

        assertEquals(1, watchPageCalls) // 同一支影片的兩個層級群組共用同一次抓取
        assertEquals(listOf(0), capturedHarvestFrameIndexes) // level 1 走一般 harvest
        assertEquals(listOf(2), capturedRelocatedFrames!!.map { it.targetFrameIndex }) // level 9 走重新定位
        assertEquals("ok", cache.thumbState(1)!!.state)
        assertEquals("ok", cache.thumbState(2)!!.state)
    }

    /**
     * 全分支最終審查 Important：重新定位的座標換算（規格第十一節步驟 2b）原本完全沒有測到——
     * 假物件把 `harvestRelocated` 的每個參數都丟掉了。這裡驗 `BackfillManager` 真的用 shot 的
     * `at_sec` 在新層級算出正確的來源格子，而寫入識別碼仍然是原本的層級／格號。
     */
    @Test
    fun 層級不見時用atSec在新層級算出正確的來源格子() = runTest {
        val atSec = 4.2
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String) = listOf(shotRow(1, "v1", 2, 9, atSec = atSec))
        }
        cache = FakeCacheRepo()
        // sbLevel 9 不在 SPEC 裡（SPEC 只有 level 0 不可用 ＋ level 1 可用），pickLevel 會回落到 level 1
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 9, 2, "missing", 0, 0L, null)))
        thumbs = FakeThumbs()
        watchPageAnswer = { okPage() }
        relocatedAnswer = HarvestResult(written = listOf(ThumbKey("v1", 9, 2)), failed = emptyList(), degradedToCover = false)

        manager().runBatch()

        // 期望值用真的 Storyboard 算，SPEC 的參數以後改了這個測試還是對的
        val expectedSource = Storyboard.frameAt(LEVEL1, atSec).frameIndex
        assertEquals(listOf(RelocatedFrame(targetFrameIndex = 2, sourceFrameIndex = expectedSource)), capturedRelocatedFrames)
        assertEquals(9, capturedRelocatedTargetLevel) // 寫回去還是原本的層級
        assertEquals(LEVEL1.level, capturedRelocatedSourceLevel) // 讀取座標用新挑到的層級
        assertEquals("ok", cache.thumbState(1)!!.state)
    }

    /** 很短的片只有沒計時的 L0（2026-10-31）：別的層級的 shot 換算不到 L0 的格子，不可以全都對到第 0 格。 */
    @Test
    fun 層級不見而只剩沒計時的L0時照樣走退避() = runTest {
        library = object : FakeLibraryRepo() {
            override suspend fun shotsOfVideo(videoId: String) = listOf(shotRow(1, "v1", 2, 3, atSec = 4.2))
        }
        cache = FakeCacheRepo()
        cache.putThumbStates(listOf(ThumbStateEntity(1, "v1", 3, 2, "missing", 0, 0L, null)))
        thumbs = FakeThumbs()
        val onlyL0 = "https://i.ytimg.com/sb/v1/x|48#27#100#10#10#0#default#s"
        watchPageAnswer = { WatchPage(FetchResult.OK, VideoMeta("v1", "t", "c", "2026-01-01T00:00:00Z", 10, "unlisted", true), onlyL0) }
        relocatedAnswer = HarvestResult(written = listOf(ThumbKey("v1", 3, 2)), failed = emptyList(), degradedToCover = false)

        manager().runBatch()

        assertEquals(null, capturedRelocatedFrames)
        assertEquals(1, cache.thumbState(1)!!.attempts)
    }
}
