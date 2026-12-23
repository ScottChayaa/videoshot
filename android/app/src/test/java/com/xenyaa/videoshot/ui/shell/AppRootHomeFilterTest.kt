package com.xenyaa.videoshot.ui.shell

import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import com.xenyaa.videoshot.wizard.ThumbMark
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.FacetUsage
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.xenyaa.videoshot.core.folders.FolderSort
import com.xenyaa.videoshot.core.paging.ShotCursor
import com.xenyaa.videoshot.core.query.QueryVocabulary
import com.xenyaa.videoshot.core.similarity.FilterStrength
import com.xenyaa.videoshot.data.ShotDeleter
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.library.entity.VideoEntity
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.FakeLibraryRepo
import com.xenyaa.videoshot.data.repo.LibraryRepo
import com.xenyaa.videoshot.data.repo.model.FilterOption
import com.xenyaa.videoshot.data.repo.model.MonthFacet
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun row(id: Long, date: String, place: String? = null) = ShotRow(
    id = id, videoId = "v1", atSec = id.toDouble(), source = "storyboard", frameIndex = id.toInt(), sbLevel = 3,
    eventDate = date, place = place, description = null,
)

/**
 * 首頁篩選的接線(階段 17,取代階段 10 的查詢分頁):開篩選抽屜、勾地點、套用後首頁只剩符合的圖,
 * 篩選中開 Lightbox;首頁月份標籤點擊在首頁套用只篩這一個,不切分頁。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class AppRootHomeFilterTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Repo : FakeLibraryRepo() {
        /** 首頁與篩選共用同一份資料，編輯與刪除直接改它——重查（如果有）看得到改過的結果。 */
        var items = listOf(row(1L, "2026-03-01", place = "宜蘭"), row(2L, "2026-03-02", place = "礁溪"))
        var facets = listOf(MonthFacet("宜蘭", "place", 1))
        val searchByFacetsCalls = mutableListOf<Set<String>>()

        /**
         * 非 null 時之後每一次 `searchByFacets` 都卡到它完成——模擬真機上讀取要花時間：
         * 篩選中如果重讀，清單會先被清空、Lightbox 看到空清單就自己關掉。
         */
        var searchGate: CompletableDeferred<Unit>? = null

        override suspend fun homeFeed(after: ShotCursor?, limit: Int, upToMonth: String?) = Page(items, null)
        override suspend fun monthCounts() = emptyList<com.xenyaa.videoshot.data.repo.model.MonthCount>()
        override suspend fun monthFacets(month: String) = facets
        override suspend fun searchFacets(upToMonth: String?, limit: Int) = facets
        override suspend fun filterOptions(upToMonth: String?) =
            listOf(FilterOption("礁溪", true, emptyList()))
        override suspend fun monthsMatching(places: Set<String>, tagNames: Set<String>) = listOf("2026-03")
        override suspend fun searchByFacets(places: Set<String>, tagNames: Set<String>, upToMonth: String?, after: ShotCursor?, limit: Int): Page<ShotRow> {
            searchByFacetsCalls += places
            searchGate?.await()
            return Page(items.filter { it.place in places }, null)
        }
        override suspend fun searchByFacetsCount(places: Set<String>, tagNames: Set<String>, upToMonth: String?) =
            items.count { it.place in places }
        override suspend fun shotById(id: Long) = items.find { it.id == id }
        override suspend fun shotsOfVideo(videoId: String) = items.filter { it.videoId == videoId }
        override suspend fun patchShots(ids: List<Long>, patch: ShotPatch) {
            items = items.map { row ->
                if (row.id !in ids) row
                else row.copy(
                    eventDate = patch.eventDate ?: row.eventDate,
                    place = patch.place ?: row.place,
                    description = patch.description ?: row.description,
                )
            }
        }
        override suspend fun deleteShot(id: Long) { items = items.filterNot { it.id == id } }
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

    private val loader = ThumbLoader(
        thumbs = object : Thumbs {
            override suspend fun thumbFor(shot: ShotRow) = ThumbSource.Placeholder
            override fun fileOf(key: ThumbKey) = java.io.File("/unused")
            override fun exists(key: ThumbKey) = false
            override suspend fun delete(key: ThumbKey) = Unit
            override suspend fun deleteVideo(videoId: String) = Unit
            override fun manualFileOf(videoId: String, shotId: Long) = java.io.File("/unused/$videoId/S$shotId.webp")
            override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: java.io.File) = false
            override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
            override suspend fun clearManual() = Unit
        },
        decodeFile = { null }, cover = { null },
    )

    private fun deps(repo: Repo): AppRootDeps = object : AppRootDeps {
        override val libraryRepo: LibraryRepo = repo
        override val thumbLoader: ThumbLoader = loader
        override val facetUsage: FacetUsage by lazy { FacetUsage(libraryRepo, FakeCacheRepo()) { 0L } }
        override val shotDeleter: ShotDeleter = ShotDeleter(
            repo,
            thumbs = object : Thumbs {
                override suspend fun thumbFor(shot: ShotRow) = ThumbSource.Placeholder
                override fun fileOf(key: ThumbKey) = java.io.File("/unused")
                override fun exists(key: ThumbKey) = false
                override suspend fun delete(key: ThumbKey) = Unit
                override suspend fun deleteVideo(videoId: String) = Unit
                override fun manualFileOf(videoId: String, shotId: Long) = java.io.File("/unused/$videoId/S$shotId.webp")
                override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: java.io.File) = false
                override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
                override suspend fun clearManual() = Unit
            },
            cache = object : CacheRepo {
                override suspend fun putThumbStates(states: List<ThumbStateEntity>) = Unit
                override suspend fun thumbState(shotId: Long): ThumbStateEntity? = null
                override suspend fun thumbStates(shotIds: List<Long>): List<ThumbStateEntity> = emptyList()
                override suspend fun forgetVideoThumbs(videoId: String) = Unit
                override suspend fun forgetThumb(shotId: Long) = Unit
                override suspend fun countByState(state: String): Int = 0
                override suspend fun lostThumbs(): List<ThumbStateEntity> = emptyList()
                override suspend fun resetLostToMissing(now: Long) = Unit
                override suspend fun setHd(base: com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity, hdState: String, seenAt: Long?, bytes: Long) = Unit
                override suspend fun touchHdSeen(shotId: Long, seenAt: Long) = Unit
                override suspend fun hdUnplayableToNone(videoId: String) = Unit
                override suspend fun hdOkRows() = emptyList<com.xenyaa.videoshot.core.hd.HdCacheRow>()
                override suspend fun hdBytesTotal() = 0L
                override suspend fun saveDraft(draft: com.xenyaa.videoshot.data.cache.entity.DraftEntity) = Unit
                override suspend fun currentDraft(): com.xenyaa.videoshot.data.cache.entity.DraftEntity? = null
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
            },
            io = Dispatchers.Unconfined,
        )
        override val wizardData: WizardData = object : WizardData {
            // 這組測試不會走到詳情頁；萬一走到（Lightbox【原片播放】），回一個可用的 WatchPage 而不是丟例外
            override suspend fun watchPage(videoId: String) = com.xenyaa.videoshot.core.youtube.WatchPage(
                com.xenyaa.videoshot.core.youtube.FetchResult.OK,
                com.xenyaa.videoshot.core.youtube.VideoMeta(videoId, "旅行影片", "c", "2026-03-01T00:00:00Z", 600, "public", true),
                null,
            )
            override suspend fun recentVideos(limit: Int): List<RecentVideo> = emptyList()
            override suspend fun takenFrameIndexes(videoId: String, level: Int) = emptySet<Int>()
            override suspend fun distinctPlaces() = emptyList<String>()
            override suspend fun tagSuggestions() = emptyList<String>()
            override suspend fun cropThumbs(videoId: String, sbSpec: String?, frameIndexes: List<Int>, onProgress: (Int, Int) -> Unit) =
                CropOutcome(emptyList(), emptyList())
            override suspend fun commit(video: VideoEntity, picks: List<NewShot>) = emptyList<Long>()
            override suspend fun markThumbStates(videoId: String, marks: List<ThumbMark>) = Unit
            override suspend fun saveDraft(json: String) = Unit
            override suspend fun currentDraft(): String? = null
            override suspend fun clearDraft(videoId: String) = Unit
        }
        override val haptics = FakeHaptics()
        override val settings: ShellSettings = FakeShellSettings()
        override val queryResolver: QueryResolver = QueryResolver(
            gemini = FakeGeminiClient(null),
            geminiKey = { null },
            vocabulary = { QueryVocabulary(emptyList(), emptyList()) },
        )
        override fun frameSourceFor(video: LoadedVideo): FrameSource = throw UnsupportedOperationException("測試不用到")
        override fun manualImagesFor(videoId: String) = throw UnsupportedOperationException("測試不用到")
        override fun captureFor(player: com.xenyaa.videoshot.player.Player) = null
        override val accountDeps: AccountDeps = FakeAccountDeps()
        override suspend fun listBackups() = error("這組測試不碰還原")
        override suspend fun restore(backup: com.xenyaa.videoshot.backup.RemoteBackup) = error("這組測試不碰還原")
    }

    private fun applyDrawerPlace(name: String) {
        compose.onNodeWithContentDescription("依地點與標籤篩選").performClick()
        compose.onNodeWithContentDescription("篩選地點").performClick()
        compose.onNodeWithText(name).performClick()
        compose.onNodeWithText("完成").performClick()
        // 回到第一層後把抽屜滑掉（拖曳把手的「關閉」無障礙動作）
        compose.onNodeWithContentDescription("拖曳控點").performSemanticsAction(SemanticsActions.Dismiss)
    }

    /** 設計決議 3、4：開抽屜勾一個地點、按【套用】，首頁縮圖牆只剩那個地點的圖。 */
    @Test
    fun 開篩選抽屜勾地點套用後首頁只剩符合的圖() {
        val repo = Repo()
        compose.setContent { VideoshotTheme { AppRoot(deps(repo)) {} } }
        compose.onNodeWithContentDescription("片段縮圖 00:01", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:02", substring = true).assertIsDisplayed()

        applyDrawerPlace("礁溪")

        compose.onNodeWithContentDescription("依地點與標籤篩選")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已套用 1 個篩選條件"))
        compose.onNodeWithContentDescription("片段縮圖 00:02", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:01", substring = true).assertDoesNotExist()
        // 還在首頁：沒有底部導覽的「查詢」格
        compose.onNodeWithText("查詢").assertDoesNotExist()
    }

    /** 篩選中點圖開 Lightbox（左右滑的範圍由首頁已篩過的清單決定）。 */
    @Test
    fun 篩選中點縮圖開啟Lightbox() {
        val repo = Repo()
        compose.setContent { VideoshotTheme { AppRoot(deps(repo)) {} } }

        applyDrawerPlace("礁溪")
        compose.onNodeWithContentDescription("片段縮圖 00:02", substring = true).performClick()

        compose.onNodeWithText("原片播放").assertIsDisplayed()
    }

    /** 階段 17 設計決議 6：月份標籤點下去在首頁只篩這一個，不再跳到查詢分頁。 */
    @Test
    fun 首頁月份標籤點擊在首頁套用只篩這一個() {
        val repo = Repo()
        compose.setContent { VideoshotTheme { AppRoot(deps(repo)) {} } }

        // 首頁縮圖牆的月份標籤列——HomeScreen 的 MonthHeader,chip 文字就是地點名
        compose.onNodeWithText("宜蘭").performClick()

        // 還在首頁：篩選鈕帶「已套用 1 個篩選條件」，月份標籤隱藏，沒有跳到查詢結果
        compose.onNodeWithContentDescription("依地點與標籤篩選")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已套用 1 個篩選條件"))
        compose.onNodeWithText("宜蘭").assertDoesNotExist()
        compose.onNodeWithText("1 張", substring = true).assertDoesNotExist()
    }

    // ---- 最終審查 Important 1：篩選中在 Lightbox 裡編輯或刪除，Lightbox 不能自己關掉或跳走 ----

    /** 新到舊（跟真的 repo 一樣）——就地替換會照日期重排，假資料順序不對的話 Lightbox 會被排到別張。 */
    private fun items3() = listOf(
        row(3L, "2026-03-03", place = "礁溪"),
        row(2L, "2026-03-02", place = "礁溪"),
        row(1L, "2026-03-01", place = "宜蘭"),
    )

    private fun openLightbox(thumb: String) {
        compose.onNodeWithContentDescription(thumb, substring = true).performClick()
    }

    /**
     * 裁定 G：篩選中編輯一張不重讀。原本（裁定 E）一律重讀，清單先被清空，Lightbox 看到空清單就
     * 自己關掉——`searchGate` 讓重讀卡住，把真機上「讀取要花時間」的那段空檔留下來。
     */
    @Test
    fun 篩選中在Lightbox編輯圖資_存檔後Lightbox仍開著停在同一張() {
        val repo = Repo().apply { items = items3() }
        compose.setContent { VideoshotTheme { AppRoot(deps(repo)) {} } }
        applyDrawerPlace("礁溪")
        compose.onNodeWithContentDescription("片段縮圖 00:03", substring = true).assertIsDisplayed()
        val searchCalls = repo.searchByFacetsCalls.size
        repo.searchGate = CompletableDeferred()

        openLightbox("片段縮圖 00:02")
        compose.onNodeWithContentDescription("描述").performClick()
        compose.onNode(hasSetTextAction() and hasContentDescription("描述")).performTextReplacement("泡湯")
        compose.onNodeWithText("確定").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("原片播放").assertIsDisplayed()
        compose.onNodeWithText("2026年3月2日").assertIsDisplayed()
        assertEquals("篩選中編輯一張不能重讀", searchCalls, repo.searchByFacetsCalls.size)

        // 回首頁：改過的描述已經在清單上，另一張還在
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("泡湯").assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:03", substring = true).assertIsDisplayed()
    }

    /** 裁定 G：編輯後不再符合篩選（地點改掉）→ 從清單拿掉，Lightbox 跟刪除一樣停在下一張。 */
    @Test
    fun 篩選中在Lightbox把地點改掉_那張被拿掉_Lightbox停在下一張() {
        val repo = Repo().apply { items = items3() }
        compose.setContent { VideoshotTheme { AppRoot(deps(repo)) {} } }
        applyDrawerPlace("礁溪")
        repo.searchGate = CompletableDeferred()

        openLightbox("片段縮圖 00:02")
        // 長按地點那一格（日期也能長按，排除它）
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and !hasText("2026年3月2日")).performTouchInput { longClick() }
        compose.onNodeWithContentDescription("搜尋或新增地點").performTextInput("墾丁")
        compose.onNodeWithText("新增「墾丁」").performClick()
        compose.onNodeWithText("確定").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("原片播放").assertIsDisplayed()
        compose.onNodeWithText("2026年3月3日").assertIsDisplayed()

        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("片段縮圖 00:03", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:02", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("片段縮圖 00:01", substring = true).assertDoesNotExist()
    }

    @Test
    fun 篩選中在Lightbox刪除一張_Lightbox停在下一張_篩選還在() {
        val repo = Repo().apply { items = items3() }
        compose.setContent { VideoshotTheme { AppRoot(deps(repo)) {} } }
        applyDrawerPlace("礁溪")

        compose.onNodeWithContentDescription("片段縮圖 00:02", substring = true).performClick()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("原片播放").assertIsDisplayed()
        compose.onNodeWithText("2026年3月3日").assertIsDisplayed()

        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("依地點與標籤篩選")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已套用 1 個篩選條件"))
        compose.onNodeWithContentDescription("片段縮圖 00:03", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("片段縮圖 00:02", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("片段縮圖 00:01", substring = true).assertDoesNotExist()
    }
}
