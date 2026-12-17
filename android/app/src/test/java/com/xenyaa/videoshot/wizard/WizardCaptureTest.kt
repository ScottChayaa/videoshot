package com.xenyaa.videoshot.wizard

import com.xenyaa.videoshot.capture.CaptureResult
import com.xenyaa.videoshot.capture.FakeCapture
import com.xenyaa.videoshot.capture.ManualImageStore
import com.xenyaa.videoshot.core.details.DetailsPatch
import com.xenyaa.videoshot.core.similarity.FilterStrength
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.VideoMeta
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.repo.model.RecentVideo
import com.xenyaa.videoshot.player.FakePlayer
import com.xenyaa.videoshot.wizard.frames.FakeFrameSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 【截圖】的流程規則（規格第五節的流程圖）。不碰 WebView、不碰真的截圖 ——
 * 這裡驗的是「暫停 → 截 → 插進牆上 → 續播」以及每一種失敗的處置。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WizardCaptureTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class FakeData : WizardData {
        /** 完成時各步驟的呼叫順序與縮圖狀態 */
        val log = mutableListOf<String>()
        var marks: List<ThumbMark> = emptyList()
        var adopted: Pair<Long, File>? = null

        override suspend fun watchPage(videoId: String) = WatchPage(
            FetchResult.OK,
            VideoMeta(videoId, "t", "c", "2025-01-01T00:00:00Z", 100, "public", true),
            "spec",
        )
        override suspend fun recentVideos(limit: Int): List<RecentVideo> = emptyList()
        override suspend fun takenFrameIndexes(videoId: String, level: Int): Set<Int> = emptySet()
        override suspend fun distinctPlaces() = emptyList<String>()
        override suspend fun tagSuggestions() = emptyList<String>()
        override suspend fun cropThumbs(
            videoId: String, sbSpec: String?, frameIndexes: List<Int>, onProgress: (Int, Int) -> Unit,
        ) = CropOutcome(frameIndexes, emptyList())
        override suspend fun commit(
            video: com.xenyaa.videoshot.data.library.entity.VideoEntity,
            picks: List<com.xenyaa.videoshot.data.repo.model.NewShot>,
        ): List<Long> {
            log += "commit"
            return picks.indices.map { it.toLong() + 10 }
        }
        override suspend fun adoptManual(videoId: String, shotId: Long, file: File): Boolean {
            log += "adopt"
            adopted = shotId to file
            return file.exists()
        }
        override suspend fun markThumbStates(videoId: String, marks: List<ThumbMark>) {
            log += "mark"
            this.marks = marks
        }
        override suspend fun saveDraft(json: String) = Unit
        override suspend fun currentDraft(): String? = null
        override suspend fun clearDraft(videoId: String) { log += "clear" }
    }

    private fun tempDir(): File = Files.createTempDirectory("manual").toFile()

    /**
     * 建好一個**已經停在第二步、播放器也接上了**的 ViewModel。
     *
     * 順序照真實流程：`submit` → 進第二步 → `PlayerSurface` 建好 WebView →
     * `onPlayerReady` → `attachPlayer`。反過來的話 `openStep2` 會把 player 清掉
     * （那是階段 4b 刻意的保險，不是 bug）。
     */
    private fun TestScope.readyViewModel(
        player: FakePlayer = FakePlayer(),
        capture: FakeCapture = FakeCapture(),
        manualDir: File = tempDir(),
        frameCount: Int = 4,
        data: FakeData = FakeData(),
    ): WizardViewModel {
        val vm = WizardViewModel(
            data = data,
            frameSourceFactory = { FakeFrameSource.of(frameCount = frameCount) },
            strength = flowOf(FilterStrength.MEDIUM),
            manualImages = { ManualImageStore(manualDir) },
            captureFor = { capture },
            compute = dispatcher,
        )
        vm.submit("aqz-KE-bpKQ")
        advanceUntilIdle()
        vm.attachPlayer(player)
        return vm
    }

    @Test
    fun 第一步空白與格式不對的錯誤訊息不同() = runTest(dispatcher) {
        val vm = WizardViewModel(
            data = FakeData(),
            frameSourceFactory = { FakeFrameSource.of(frameCount = 4) },
            strength = flowOf(FilterStrength.MEDIUM),
            manualImages = { ManualImageStore(tempDir()) },
            captureFor = { FakeCapture() },
            compute = dispatcher,
        )
        vm.submit("  ")
        assertEquals(Step1Status.Error("請先貼上 YouTube 影片網址"), vm.status.value)
        vm.submit("https://example.com/watch")
        assertEquals(Step1Status.Error("找不到影片，請確認貼的是 YouTube 影片網址"), vm.status.value)
    }

    @Test
    fun 歷史紀錄點頻道查出頻道網址() = runTest(dispatcher) {
        val vm = WizardViewModel(
            data = object : WizardData by FakeData() {
                override suspend fun watchPage(videoId: String) = WatchPage(
                    FetchResult.OK,
                    VideoMeta(videoId, "片", "ch", "2026-10-31", 40, "public", true, channelId = "UCabc"),
                    storyboardSpec = null,
                )
            },
            frameSourceFactory = { FakeFrameSource.of(frameCount = 4) },
            strength = flowOf(FilterStrength.MEDIUM),
            manualImages = { ManualImageStore(tempDir()) },
            captureFor = { FakeCapture() },
            compute = dispatcher,
        )
        assertEquals("https://www.youtube.com/channel/UCabc", vm.channelUrl("v1"))
    }

    @Test
    fun 截圖成功會先暫停再續播() = runTest(dispatcher) {
        // 規格第五節的流程圖：暫停 → 截圖＋讀秒 → 續播。
        // 不先暫停的話，圖與秒數會差上幾十毫秒
        val player = FakePlayer()
        val vm = readyViewModel(player = player, capture = FakeCapture(atSec = 30.0))
        vm.takeShot()
        advanceUntilIdle()
        assertTrue("最後要繼續播", player.playing)
        assertTrue("應該暫停過", player.pauses > 0)
    }

    private fun waitUntil(what: String, cond: () -> Boolean) {
        // 刪檔走 Dispatchers.IO（真的執行緒），測試排程器推不動它，只能等
        val deadline = System.currentTimeMillis() + 2_000
        while (!cond()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError(what)
            Thread.sleep(10)
        }
    }

    @Test
    fun 截圖成功會出已截圖提示_按復原就丟掉那張並刪檔() = runTest(dispatcher) {
        val vm = readyViewModel(capture = FakeCapture(atSec = 30.0))
        val notices = mutableListOf<ManualNotice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.manualNotices.toList(notices) }
        vm.takeShot()
        advanceUntilIdle()
        val notice = notices.single() as ManualNotice.Captured
        assertTrue(notice.cell.file.exists())
        vm.undoManualNotice(notice)
        advanceUntilIdle()
        assertTrue(vm.step2.value!!.state.value.manual.isEmpty())
        waitUntil("剛截的檔案要刪掉") { !notice.cell.file.exists() }
    }

    @Test
    fun 移除截圖_提示逾時才刪檔() = runTest(dispatcher) {
        val vm = readyViewModel(capture = FakeCapture(atSec = 30.0))
        val notices = mutableListOf<ManualNotice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.manualNotices.toList(notices) }
        vm.takeShot(); advanceUntilIdle()
        vm.manualNoticeExpired(notices.last()) // 「已截圖」的提示逾時：什麼都不做
        val cell = vm.step2.value!!.state.value.manual.single()
        vm.removeManual(cell.cellIndex)
        advanceUntilIdle()
        val removed = notices.last() as ManualNotice.Removed
        assertTrue(vm.step2.value!!.state.value.manual.isEmpty())
        assertTrue("提示還在時檔案要留著，才復原得回來", cell.file.exists())
        vm.manualNoticeExpired(removed)
        waitUntil("逾時後要刪檔") { !cell.file.exists() }
    }

    @Test
    fun 移除截圖後按復原_放回牆上而且檔案還在() = runTest(dispatcher) {
        val vm = readyViewModel(capture = FakeCapture(atSec = 30.0))
        val notices = mutableListOf<ManualNotice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.manualNotices.toList(notices) }
        vm.takeShot(); advanceUntilIdle()
        val cell = vm.step2.value!!.state.value.manual.single()
        vm.removeManual(cell.cellIndex); advanceUntilIdle()
        val removed = notices.last() as ManualNotice.Removed
        vm.undoManualNotice(removed)
        // 復原之後提示照樣會「消失」一次：檔案還被牆上用著，不能刪
        vm.manualNoticeExpired(removed)
        Thread.sleep(100)
        assertEquals(listOf(cell), vm.step2.value!!.state.value.manual)
        assertTrue(vm.step2.value!!.state.value.selected.contains(cell.cellIndex))
        assertTrue(cell.file.exists())
    }

    @Test
    fun 截圖成功會新增一個已勾選的手動格() = runTest(dispatcher) {
        val vm = readyViewModel(capture = FakeCapture(atSec = 30.0))
        vm.takeShot()
        advanceUntilIdle()
        val state = vm.step2.value!!.state.value
        assertEquals(1, state.manual.size)
        assertEquals(30.0, state.manual.first().atSec, 0.0)
        assertTrue(state.selected.contains(state.manual.first().cellIndex))
    }

    /** 規格第五節「完成」：先入庫拿到照片編號，再把草稿裡的截圖搬成 S 檔，最後才清草稿 */
    @Test
    fun 完成時先入庫再搬手動補圖最後清草稿() = runTest(dispatcher) {
        val data = FakeData()
        val vm = readyViewModel(capture = FakeCapture(atSec = 30.0), data = data)
        vm.step2.value!!.toggle(0)
        vm.takeShot()
        advanceUntilIdle()
        val draftFile = vm.step2.value!!.state.value.manual.single().file
        vm.goTo(WizardStep.DETAILS); advanceUntilIdle()
        val s3 = vm.step3.value!!
        s3.selectNone(); s3.selectAll()
        s3.applyToSelected(DetailsPatch(place = "冬山河"))
        vm.finish(); advanceUntilIdle()

        assertEquals(listOf("commit", "adopt", "mark", "clear"), data.log)
        assertEquals(11L to draftFile, data.adopted)
        assertEquals(
            listOf(ThumbMark(10, 3, 0, ok = true), ThumbMark(11, null, null, ok = true)),
            data.marks,
        )
    }

    @Test
    fun 黑畫面不新增格子而且回報錯誤() = runTest(dispatcher) {
        val vm = readyViewModel(capture = FakeCapture().apply { nextResult = CaptureResult.BlackFrame })
        vm.takeShot()
        advanceUntilIdle()
        assertEquals(0, vm.step2.value!!.state.value.manual.size)
        assertEquals(CaptureError.BLACK_FRAME, vm.captureError.value)
    }

    @Test
    fun 廣告播放中回報AD_PLAYING() = runTest(dispatcher) {
        val vm = readyViewModel(capture = FakeCapture().apply { nextResult = CaptureResult.AdPlaying })
        vm.takeShot()
        advanceUntilIdle()
        assertEquals(CaptureError.AD_PLAYING, vm.captureError.value)
    }

    @Test
    fun 失敗之後播放器仍然要繼續播() = runTest(dispatcher) {
        // 截不到不是把播放器停在那裡不動的理由
        val player = FakePlayer()
        val vm = readyViewModel(player = player, capture = FakeCapture().apply { nextResult = CaptureResult.BlackFrame })
        vm.takeShot()
        advanceUntilIdle()
        assertTrue(player.playing)
    }

    @Test
    fun 錯誤可以清掉() = runTest(dispatcher) {
        val vm = readyViewModel(capture = FakeCapture().apply { nextResult = CaptureResult.BlackFrame })
        vm.takeShot()
        advanceUntilIdle()
        vm.dismissCaptureError()
        assertNull(vm.captureError.value)
    }

    @Test
    fun 存檔失敗也要回報而不是當機() = runTest(dispatcher) {
        // 儲存空間滿、目錄被佔住 —— 功能降級，絕不當機（規格第三節設計原則第 6 條）。
        // 用一個「同名檔案佔住目錄位置」的路徑來模擬 mkdirs 失敗
        val blocked = tempDir().resolve("blocked")
        blocked.writeText("我是檔案不是目錄")
        val vm = readyViewModel(manualDir = blocked.resolve("manual"))
        vm.takeShot()
        advanceUntilIdle()
        assertEquals(CaptureError.SAVE_FAILED, vm.captureError.value)
        assertEquals(0, vm.step2.value!!.state.value.manual.size)
    }

    @Test
    fun 成功截圖會把上一次的錯誤清掉() = runTest(dispatcher) {
        val capture = FakeCapture(atSec = 5.0).apply { nextResult = CaptureResult.BlackFrame }
        val vm = readyViewModel(capture = capture)
        vm.takeShot()
        advanceUntilIdle()
        assertEquals(CaptureError.BLACK_FRAME, vm.captureError.value)
        capture.nextResult = null
        vm.takeShot()
        advanceUntilIdle()
        assertNull("成功之後舊的錯誤訊息不該還留在畫面上", vm.captureError.value)
    }

    @Test
    fun 換一支影片之後舊的截圖器不會留著() = runTest(dispatcher) {
        // capture 握著**那一個** WebView 的 eval 入口，跟 player 是同一個生命週期。
        // 留著的話換了影片再按【截圖】，會對已經 destroy 的 WebView 下指令
        val vm = readyViewModel(capture = FakeCapture(atSec = 5.0))
        vm.takeShot()
        advanceUntilIdle()
        assertEquals(1, vm.step2.value!!.state.value.manual.size)

        vm.submit("dQw4w9WgXcQ")
        advanceUntilIdle()
        vm.takeShot()
        advanceUntilIdle()
        assertEquals(CaptureError.NOT_READY, vm.captureError.value)
        assertEquals(0, vm.step2.value!!.state.value.manual.size)
    }
}
