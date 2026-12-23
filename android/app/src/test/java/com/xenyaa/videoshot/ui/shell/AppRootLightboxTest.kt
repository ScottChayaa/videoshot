package com.xenyaa.videoshot.ui.shell

import com.xenyaa.videoshot.wizard.ThumbMark
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.FacetUsage
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.xenyaa.videoshot.ui.lightbox.FakeLightboxHd
import com.xenyaa.videoshot.core.folders.FolderSort
import com.xenyaa.videoshot.core.paging.ShotCursor
import com.xenyaa.videoshot.core.query.QueryVocabulary
import com.xenyaa.videoshot.core.similarity.FilterStrength
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.ShotDeleter
import com.xenyaa.videoshot.data.cache.entity.DraftEntity
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.library.entity.VideoEntity
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.LibraryRepo
import com.xenyaa.videoshot.data.repo.model.NewShot
import com.xenyaa.videoshot.data.repo.model.Page
import com.xenyaa.videoshot.data.repo.model.RecentVideo
import com.xenyaa.videoshot.data.repo.model.ShotPatch
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.data.settings.ShellSettings
import com.xenyaa.videoshot.query.FakeGeminiClient
import com.xenyaa.videoshot.ui.account.AccountDeps
import com.xenyaa.videoshot.ui.account.FakeAccountDeps
import com.xenyaa.videoshot.query.QueryResolver
import com.xenyaa.videoshot.thumbs.ThumbKey
import com.xenyaa.videoshot.thumbs.ThumbSource
import com.xenyaa.videoshot.thumbs.Thumbs
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import com.xenyaa.videoshot.ui.thumb.ThumbLoader
import com.xenyaa.videoshot.wizard.CropOutcome
import com.xenyaa.videoshot.wizard.FakeHaptics
import com.xenyaa.videoshot.wizard.LoadedVideo
import com.xenyaa.videoshot.wizard.WizardData
import com.xenyaa.videoshot.wizard.frames.FrameSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * `AppRoot` 是階段 7 每個任務的接線都會經過、卻沒有任何任務的測試單獨照到的地方
 * （最終複審的結論：找到的每個跨任務缺陷都活在 `AppRoot` 或 `HomeViewModel`）。
 * 這裡釘住首頁縮圖牆 ↔ Lightbox ↔ 編輯 sheet 這一段接線本身，不重複底下各畫面
 * 自己的單元測試（`LightboxScreenTest`／`ShotEditSheetTest`……）已經照到的細節。
 *
 * 依賴收斂成 [AppRootDeps]（見它的 KDoc）——這裡用假的 `LibraryRepo`／`Thumbs`／`CacheRepo`
 * 組出一份真正能動的 `ShotDeleter`／`ThumbLoader`，不再假一層，不碰 Room／DataStore。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class AppRootLightboxTest {

    @get:Rule val compose = createComposeRule()

    private fun row(id: Long, atSec: Double) = ShotRow(
        id = id, videoId = "v1", atSec = atSec, source = "storyboard", frameIndex = id.toInt(), sbLevel = 3,
        eventDate = "2026-03-${10 + id}", place = null, description = null,
    )

    /** `HomeViewModel` 自己的分頁／篩選邊界已經有 `HomeViewModelTest` 釘住，這裡只要撈得到資料。 */
    private class FakeLibraryRepo(seed: List<ShotRow>) : com.xenyaa.videoshot.data.repo.FakeLibraryRepo() {
        var items: List<ShotRow> = seed
        var nextId = 100L
        val patchCalls = mutableListOf<Pair<List<Long>, ShotPatch>>()
        val deleteCalls = mutableListOf<Long>()

        override suspend fun homeFeed(after: ShotCursor?, limit: Int, upToMonth: String?) = Page(items, null)
        override suspend fun shotsOfVideo(videoId: String) = items.filter { it.videoId == videoId }
        override suspend fun shotById(id: Long) = items.find { it.id == id }
        override suspend fun patchShots(ids: List<Long>, patch: ShotPatch) {
            patchCalls += ids to patch
            items = items.map { row ->
                if (row.id !in ids) row
                else row.copy(
                    eventDate = patch.eventDate ?: row.eventDate,
                    place = patch.place ?: row.place,
                    description = patch.description ?: row.description,
                )
            }
        }
        override suspend fun deleteShot(id: Long) {
            deleteCalls += id
            items = items.filterNot { it.id == id }
        }
        override suspend fun deleteVideo(videoId: String) { items = items.filterNot { it.videoId == videoId } }
    }

    private class FakeCacheRepo : CacheRepo {
        override suspend fun putThumbStates(states: List<ThumbStateEntity>) = Unit
        override suspend fun thumbState(shotId: Long): ThumbStateEntity? = null
        override suspend fun thumbStates(shotIds: List<Long>): List<ThumbStateEntity> = emptyList()
        override suspend fun forgetVideoThumbs(videoId: String) = Unit
        override suspend fun forgetThumb(shotId: Long) = Unit
        override suspend fun countByState(state: String): Int = 0
        override suspend fun lostThumbs(): List<ThumbStateEntity> = emptyList()
        override suspend fun resetLostToMissing(now: Long) = Unit
        override suspend fun setHd(base: ThumbStateEntity, hdState: String, seenAt: Long?, bytes: Long) = Unit
        override suspend fun touchHdSeen(shotId: Long, seenAt: Long) = Unit
        override suspend fun hdUnplayableToNone(videoId: String) = Unit
        override suspend fun hdOkRows() = emptyList<com.xenyaa.videoshot.core.hd.HdCacheRow>()
        override suspend fun hdBytesTotal() = 0L
        override suspend fun saveDraft(draft: DraftEntity) = Unit
        override suspend fun currentDraft(): DraftEntity? = null
        override suspend fun clearDraft() = Unit
        override suspend fun touchFacets(refs: Collection<com.xenyaa.videoshot.data.repo.model.FacetRef>, usedAt: Long) = Unit
        override suspend fun facetRecent(): Map<com.xenyaa.videoshot.data.repo.model.FacetRef, Long> = emptyMap()
        override suspend fun mergeFacetRecent(kind: Int, fromId: Long, toId: Long) = Unit
        override suspend fun forgetFacetRecent(kind: Int, id: Long) = Unit
        override suspend fun saveClipDraft(draft: com.xenyaa.videoshot.core.timeline.ClipDraft, now: Long) = Unit
        override suspend fun currentClipDraft(): com.xenyaa.videoshot.core.timeline.ClipDraft? = null
        override suspend fun clearClipDraft() = Unit
        override suspend fun startEditTask(draft: com.xenyaa.videoshot.core.timeline.ClipDraft, title: String, autoUpload: Boolean, now: Long, privacy: com.xenyaa.videoshot.data.repo.model.UploadPrivacy, recordingDate: String?, description: String, tags: List<String>, captureHints: com.xenyaa.videoshot.core.clipinfo.CaptureHints?): Long = 0L
        override fun editTasks(): kotlinx.coroutines.flow.Flow<List<com.xenyaa.videoshot.data.repo.model.EditTask>> = kotlinx.coroutines.flow.flowOf(emptyList())
        override fun editTask(id: Long): kotlinx.coroutines.flow.Flow<com.xenyaa.videoshot.data.repo.model.EditTask?> = kotlinx.coroutines.flow.flowOf(null)
        override suspend fun pendingEditTaskIds(): List<Long> = emptyList()
        override suspend fun setEditTaskProgress(id: Long, state: com.xenyaa.videoshot.data.repo.model.EditTaskState, progress: Int, now: Long) = Unit
        override suspend fun setEditTaskRendered(id: Long, skipped: Int, galleryUri: String?, now: Long) = Unit
        override suspend fun setEditTaskFailed(id: Long, reason: String, step: com.xenyaa.videoshot.data.repo.model.EditTaskStep, now: Long) = Unit
        override suspend fun setEditTaskAutoUpload(id: Long, on: Boolean, now: Long) = Unit
        override suspend fun requeueEditTask(id: Long, now: Long) = Unit
        override suspend fun processingEditTaskIds(): List<Long> = emptyList()
        override suspend fun waitingQuotaEditTaskIds(): List<Long> = emptyList()
        override suspend fun setEditTaskWaitingQuota(id: Long, reason: String, now: Long) = Unit
        override suspend fun resumeEditTaskFromQuota(id: Long, now: Long): Boolean = false
        override fun doneEditTaskCount(): kotlinx.coroutines.flow.Flow<Int> = kotlinx.coroutines.flow.flowOf(0)
        override suspend fun setEditTaskReadyToUpload(id: Long, skipped: Int, now: Long) = Unit
        override suspend fun setEditTaskUploadUrl(id: Long, url: String?, now: Long) = Unit
        override suspend fun setEditTaskUploaded(id: Long, videoId: String, now: Long) = Unit
        override suspend fun setEditTaskDone(id: Long, now: Long) = Unit
        override suspend fun retryEditTask(id: Long, now: Long): com.xenyaa.videoshot.data.repo.model.EditTaskState? = null
        override suspend fun deleteEditTask(id: Long) = Unit
        override suspend fun clearAll() = Unit
    }

    /** 每張圖都回得出一個假的本機檔案來源，這樣才能透過解碼次數判斷 [ThumbLoader] 有沒有被清掉。 */
    private class FakeThumbs : Thumbs {
        override suspend fun thumbFor(shot: ShotRow) = ThumbSource.LocalFile(File("/fake/${shot.id}"))
        override fun fileOf(key: ThumbKey) = File("/unused")
        override fun exists(key: ThumbKey) = false
        override suspend fun delete(key: ThumbKey) = Unit
        override suspend fun deleteVideo(videoId: String) = Unit
        override fun manualFileOf(videoId: String, shotId: Long) = java.io.File("/unused/$videoId/S$shotId.webp")
        override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: java.io.File) = false
        override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
        override suspend fun clearManual() = Unit
    }

    private class NoopWizardData : WizardData {
        override suspend fun watchPage(videoId: String) = WatchPage(FetchResult.OK, null, null)
        override suspend fun recentVideos(limit: Int): List<RecentVideo> = emptyList()
        override suspend fun takenFrameIndexes(videoId: String, level: Int): Set<Int> = emptySet()
        override suspend fun distinctPlaces(): List<String> = emptyList()
        override suspend fun tagSuggestions() = emptyList<String>()
        override suspend fun cropThumbs(videoId: String, sbSpec: String?, frameIndexes: List<Int>, onProgress: (Int, Int) -> Unit) =
            CropOutcome(emptyList(), emptyList())
        override suspend fun commit(video: VideoEntity, picks: List<NewShot>): List<Long> = emptyList()
        override suspend fun markThumbStates(videoId: String, marks: List<ThumbMark>) = Unit
        override suspend fun saveDraft(json: String) = Unit
        override suspend fun currentDraft(): String? = null
        override suspend fun clearDraft(videoId: String) = Unit
    }

    private class FakeShellSettings : ShellSettings {
        override val filterStrength = flowOf(FilterStrength.MEDIUM)
        override val playerMuted = kotlinx.coroutines.flow.flowOf(false)
        override suspend fun setPlayerMuted(value: Boolean) = Unit
        override val folderSort = flowOf(FolderSort.NAME_ASC)
        override suspend fun setFolderSort(value: FolderSort) = Unit
        override val restoreDecisionMade = flowOf(true)
        override suspend fun markRestoreDecisionMade() = Unit
    }

    private class Fixture(
        seed: List<ShotRow>,
        private val hd: FakeLightboxHd? = null,
        private val cooldown: com.xenyaa.videoshot.backfill.YoutubeCooldown? = null,
    ) : AppRootDeps {
        override val youtubeCooldown get() = cooldown
        val repo = FakeLibraryRepo(seed)
        val savedImages = mutableListOf<String>()
        override val lightboxHd get() = hd
        override suspend fun saveImage(jpeg: ByteArray, name: String): String {
            savedImages += name
            return "content://saved/$name"
        }
        private val cache = FakeCacheRepo()
        val thumbs = FakeThumbs()
        var decodeCalls = 0

        override val libraryRepo: LibraryRepo = repo
        override val thumbLoader = ThumbLoader(
            thumbs = thumbs,
            decodeFile = { decodeCalls++; ImageBitmap(1, 1) },
            cover = { null },
        )
        override val facetUsage: FacetUsage by lazy { FacetUsage(libraryRepo, FakeCacheRepo()) { 0L } }
        override val shotDeleter = ShotDeleter(repo, thumbs, cache, Dispatchers.Default)
        override val wizardData: WizardData = NoopWizardData()
        override val haptics = FakeHaptics()
        override val settings: ShellSettings = FakeShellSettings()
        override val queryResolver: QueryResolver = QueryResolver(
            gemini = FakeGeminiClient(null),
            geminiKey = { null },
            vocabulary = { QueryVocabulary(emptyList(), emptyList()) },
        )
        override fun frameSourceFor(video: LoadedVideo): FrameSource = error("這組測試不碰精靈第二步")
        override fun manualImagesFor(videoId: String) = error("這組測試不碰手動圖")
        override fun captureFor(player: com.xenyaa.videoshot.player.Player) = null
        override val accountDeps: AccountDeps = FakeAccountDeps()
        override suspend fun listBackups() = error("這組測試不碰還原")
        override suspend fun restore(backup: com.xenyaa.videoshot.backup.RemoteBackup) = error("這組測試不碰還原")
    }

    private fun show(
        seed: List<ShotRow> = (1L..3L).map { row(it, it * 10.0) },
        hd: FakeLightboxHd? = null,
        cooldown: com.xenyaa.videoshot.backfill.YoutubeCooldown? = null,
    ): Fixture {
        val fixture = Fixture(seed, hd, cooldown)
        compose.setContent {
            VideoshotTheme {
                AppRoot(container = fixture, onExitApp = {})
            }
        }
        return fixture
    }

    // ---- 1：點縮圖開啟 Lightbox，底部導覽整個從畫面上消失 ----

    @Test
    fun 點第二張縮圖會停在第二張_底部導覽消失() {
        show()
        compose.onNodeWithContentDescription("片段縮圖 00:20").performClick()
        compose.onNodeWithText("2026年3月12日").assertIsDisplayed()
        // assertDoesNotExist：不是被蓋住，是這一輪組合裡整個沒有這個節點（手冊 §六）
        for (label in listOf("照片", "取圖", "相簿", "帳號")) {
            compose.onNodeWithText(label).assertDoesNotExist()
        }
    }

    // ---- 被擋的提示條是 Lightbox 的：關掉 Lightbox 就收掉，不跟到照片頁（階段 28 審查） ----

    @Test
    fun 關掉Lightbox時被擋提示條跟著收掉() {
        val hd = FakeLightboxHd()
        show(hd = hd)
        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.waitForIdle()
        hd.blocked.tryEmit(1)
        compose.waitForIdle()
        compose.onNodeWithText("YouTube 暫時限制連線，清楚的大圖稍後再補").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("YouTube 暫時限制連線，清楚的大圖稍後再補").assertDoesNotExist()
    }

    @Test
    fun 讀不到冷卻時間_說明照樣打開不閃退() {
        val hd = FakeLightboxHd()
        show(hd = hd, cooldown = object : com.xenyaa.videoshot.backfill.YoutubeCooldown {
            override suspend fun until(): Long = throw java.io.IOException("讀不到設定")
            override suspend fun stop(nowSec: Long): Long = 0L
            override suspend fun reset() = Unit
        })
        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.waitForIdle()
        hd.blocked.tryEmit(1)
        compose.waitForIdle()
        compose.onNodeWithText("說明").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("馬上會再試", substring = true).assertIsDisplayed()
    }

    // ---- 2：關閉 Lightbox 回到首頁分頁，縮圖牆還在 ----

    @Test
    fun 關閉_Lightbox_回到首頁分頁_縮圖牆還在() {
        show()
        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNode(hasText("照片") and isSelectable()).assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:10").assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:20").assertIsDisplayed()
    }

    /**
     * 3：滑動換張要把目前位置寫回導覽堆疊，但那一疊**只能有一層 Lightbox**，不能每滑一次疊一層
     * （AppRoot 的 onIndexChange：一定要先確認堆疊頂還是 Lightbox 才能換掉它，見 AppRoot.kt 的註解）。
     *
     * `nav` 是 `AppRoot` 內部的 `rememberSaveable` 私有狀態，測試碰不到，所以這裡只能驗**外顯行為**：
     * 滑了兩次（等於換了兩次目前索引）之後，**按一次**關閉就要整個退出 Lightbox。如果每滑一次都
     * 往堆疊多推一層，一次關閉只會退一層，還會停在 Lightbox 的某個索引上，不會看到首頁。
     */
    @Test
    fun 滑動多次之後按一次關閉就退出_不是疊了好幾層() {
        show()
        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText("2026年3月13日").assertIsDisplayed()

        compose.onNodeWithContentDescription("返回").performClick()

        compose.onNode(hasText("照片") and isSelectable()).assertIsDisplayed()
        compose.onNodeWithContentDescription("收藏的大圖").assertDoesNotExist()
    }

    // ---- 5：刪除要讓首頁清單跟縮圖快取都真的清乾淨 ----

    @Test
    fun 刪除會從首頁清單移除_也會清掉縮圖快取() {
        val fixture = show()
        val target = fixture.repo.items[1] // id=2，00:20

        // 開圖之前先讓 loader 快取住這張圖：之後才分得出「快取命中」跟「重新解碼」
        runBlocking { fixture.thumbLoader.load(target) }
        val decodesBeforeDelete = fixture.decodeCalls
        assertTrue("要先確定真的快取住了，不然後面的比較沒有意義", decodesBeforeDelete >= 1)

        compose.onNodeWithContentDescription("片段縮圖 00:20").performClick()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.waitForIdle()

        assertEquals("repo 要真的收到刪除", listOf(2L), fixture.repo.deleteCalls)
        // 刪到剩兩張，Lightbox 沒有關（不是刪到最後一張），回關閉鍵退回首頁再確認清單
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("片段縮圖 00:20").assertDoesNotExist()
        compose.onNodeWithContentDescription("片段縮圖 00:10").assertIsDisplayed()

        // 快取沒清掉的話這裡會是命中（decodeCalls 不動）；清掉了才會重新解碼一次
        val decodesAfterEvict = runBlocking {
            fixture.thumbLoader.load(target)
            fixture.decodeCalls
        }
        assertEquals(
            "evict() 沒被呼叫的話，這裡讀到的還會是刪除前快取住的舊圖",
            decodesBeforeDelete + 1,
            decodesAfterEvict,
        )
    }

    // ---- 7：編輯 sheet 存檔要走 repo，而且要同步回首頁清單 ----

    @Test
    fun 編輯圖資存檔會寫進_repo_也會同步回首頁清單() {
        val fixture = show()

        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.onNodeWithContentDescription("描述").performClick()
        // 改描述而不是地點：縮圖牆的 contentDescription 是「有描述用描述、沒有就用秒數」
        // （HomeScreen 的 labelOf），改這一欄才看得出首頁清單有沒有真的同步到新值。
        compose.onNode(hasSetTextAction() and hasContentDescription("描述")).performTextReplacement("在龍洞浮潛")
        compose.onNodeWithText("確定").performClick()
        compose.waitForIdle()

        assertEquals(1, fixture.repo.patchCalls.size)
        val (ids, patch) = fixture.repo.patchCalls.single()
        assertEquals(listOf(1L), ids)
        assertEquals("在龍洞浮潛", patch.description)

        // 「已儲存」跟播放／加入分類同一個洞——EditingSheet 掛在 Lightbox 之外、
        // onSave 存檔完直接跳 snackbar，存檔當下 Lightbox 還沒關。沒有補那顆 SnackbarHost
        // 之前，這句話要等關掉 Lightbox 才看得到，存檔在使用者眼裡像是什麼都沒發生。
        compose.onNodeWithText("已儲存").assertIsDisplayed()

        // 存檔後 EditingSheet 呼叫 homeVm.onShotChanged 把新值同步回首頁快取；
        // Lightbox 這時還開著，退回首頁要能立刻看到新描述 —— 不必等下一次整包 reload
        // （沒有同步的話，這裡還會是舊的「片段縮圖 00:10」）
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("在龍洞浮潛").assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:10").assertDoesNotExist()
    }

    // ---- 【截圖】交給截圖工作（階段 26）----

    @Test
    fun 截圖回來時已經滑走仍然存並提示已存到相簿() {
        val hd = FakeLightboxHd()
        val fixture = show(hd = hd)
        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.onNodeWithContentDescription("截圖").performClick()
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText("2026年3月12日").assertIsDisplayed()

        hd.shot.complete(byteArrayOf(1, 2, 3))
        compose.waitForIdle()

        assertEquals(listOf("v1_10s.jpg"), fixture.savedImages)
        compose.onNodeWithText("已存到相簿").assertIsDisplayed()
    }

    @Test
    fun 截圖拿不到時提示影片畫面還沒出來() {
        val hd = FakeLightboxHd().apply { shot.complete(null) }
        val fixture = show(hd = hd)
        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.onNodeWithContentDescription("截圖").performClick()
        compose.waitForIdle()

        assertTrue(fixture.savedImages.isEmpty())
        compose.onNodeWithText("影片畫面還沒出來，稍等再截").assertIsDisplayed()
    }

    @Test
    fun 照片牆與Lightbox上截圖工作不暫停() {
        val hd = FakeLightboxHd()
        show(hd = hd)
        compose.onNodeWithContentDescription("片段縮圖 00:10").performClick()
        compose.waitForIdle()
        assertEquals(false, hd.paused.lastOrNull())
    }
}
