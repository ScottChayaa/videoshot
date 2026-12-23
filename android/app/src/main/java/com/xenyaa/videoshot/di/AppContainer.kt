package com.xenyaa.videoshot.di

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.util.Log
import com.xenyaa.videoshot.edit.AndroidClipExportNotifier
import com.xenyaa.videoshot.edit.ClipExportRunner
import com.xenyaa.videoshot.edit.Media3ClipExporter
import com.xenyaa.videoshot.edit.cancelClipExport
import com.xenyaa.videoshot.edit.enqueueClipExport
import com.xenyaa.videoshot.edit.deleteEditTaskDir
import com.xenyaa.videoshot.edit.deleteOrphanEditDirs
import com.xenyaa.videoshot.edit.resumeClipExports
import com.xenyaa.videoshot.publish.ClipUploadRunner
import com.xenyaa.videoshot.publish.OkHttpYoutubeUploader
import com.xenyaa.videoshot.publish.StoryboardPoller
import com.xenyaa.videoshot.publish.UploadAuthFlow
import com.xenyaa.videoshot.publish.UploadAuthStep
import com.xenyaa.videoshot.publish.awaitValidatedNetwork
import com.xenyaa.videoshot.publish.enqueueQuotaResume
import com.xenyaa.videoshot.publish.enqueueStoryboardPoll
import com.xenyaa.videoshot.backup.GoogleAuthRevoked
import com.xenyaa.videoshot.data.repo.model.EditTaskState
import java.util.concurrent.TimeUnit
import com.xenyaa.videoshot.media.AndroidMediaFactsReader
import com.xenyaa.videoshot.media.GeocoderPlaceNamer
import com.xenyaa.videoshot.media.MediaDeleter
import com.xenyaa.videoshot.media.MediaLibrary
import com.xenyaa.videoshot.media.MediaStoreDeleter
import com.xenyaa.videoshot.media.MediaStoreSaver
import com.xenyaa.videoshot.media.MediaStoreLibrary
import com.xenyaa.videoshot.media.MediaThumbLoader
import com.xenyaa.videoshot.media.MediaAccess
import com.xenyaa.videoshot.media.mediaAccessOf
import com.xenyaa.videoshot.media.mediaPermissionsFor
import com.xenyaa.videoshot.media.mediaStoreThumbDecoder
import com.xenyaa.videoshot.ui.clip.ClipDeps
import com.xenyaa.videoshot.ui.clip.ExportSuggestionsLoader
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.xenyaa.videoshot.R
import com.xenyaa.videoshot.backup.BackupManager
import com.xenyaa.videoshot.backup.BackupSnapshotter
import com.xenyaa.videoshot.backup.BackupStore
import com.xenyaa.videoshot.backup.DriveAvatar
import com.xenyaa.videoshot.backup.DriveBackupStore
import com.xenyaa.videoshot.backup.GisGoogleAuth
import com.xenyaa.videoshot.backup.GoogleAuth
import com.xenyaa.videoshot.backup.LinkOutcome
import com.xenyaa.videoshot.backup.LinkedGoogleAccount
import com.xenyaa.videoshot.backup.RemoteBackup
import com.xenyaa.videoshot.backup.RestoreManager
import com.xenyaa.videoshot.backup.RestoreResult
import com.xenyaa.videoshot.backfill.YoutubeCooldown
import com.xenyaa.videoshot.backfill.BackfillManager
import com.xenyaa.videoshot.backfill.BackfillPriority
import com.xenyaa.videoshot.backfill.scheduleBackfill
import com.xenyaa.videoshot.data.FacetEdits
import com.xenyaa.videoshot.data.FacetUsage
import com.xenyaa.videoshot.data.ShotDeleter
import com.xenyaa.videoshot.data.cache.CACHE_MIGRATIONS
import com.xenyaa.videoshot.data.cache.CacheDatabase
import com.xenyaa.videoshot.data.library.LibraryDatabase
import com.xenyaa.videoshot.data.library.LIBRARY_MIGRATIONS
import com.xenyaa.videoshot.data.library.LibrarySchemaCallback
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.LibraryRepo
import com.xenyaa.videoshot.data.repo.RoomCacheRepo
import com.xenyaa.videoshot.data.repo.RoomLibraryRepo
import com.xenyaa.videoshot.data.settings.AppSettings
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.VideoMeta
import com.xenyaa.videoshot.core.home.monthOf
import com.xenyaa.videoshot.core.storyboard.Storyboard
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.core.draft.DraftCodec
import com.xenyaa.videoshot.data.cache.entity.DraftEntity
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.library.entity.VideoEntity
import com.xenyaa.videoshot.data.repo.model.NewShot
import com.xenyaa.videoshot.thumbs.FileThumbs
import com.xenyaa.videoshot.thumbs.HdThumbs
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import com.xenyaa.videoshot.hd.BitmapHdCodec
import com.xenyaa.videoshot.hd.HdCapture
import com.xenyaa.videoshot.hd.AndroidHdConditions
import com.xenyaa.videoshot.hd.HdBackground
import com.xenyaa.videoshot.hd.HdBackgroundStatus
import com.xenyaa.videoshot.hd.HdCacheKeeper
import com.xenyaa.videoshot.core.hd.HD_PREFETCH_LIMIT
import com.xenyaa.videoshot.core.clipinfo.KnownName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
import com.xenyaa.videoshot.hd.HdLoader
import com.xenyaa.videoshot.data.repo.model.ShotRow
import kotlinx.coroutines.flow.Flow
import com.xenyaa.videoshot.ui.lightbox.LightboxHd
import com.xenyaa.videoshot.hd.HdPlayerSlot
import com.xenyaa.videoshot.thumbs.LocalSheetCropper
import com.xenyaa.videoshot.thumbs.SheetHarvester
import com.xenyaa.videoshot.thumbs.ThumbUse
import com.xenyaa.videoshot.thumbs.Thumbs
import com.xenyaa.videoshot.ui.thumb.CoverFetcher
import com.xenyaa.videoshot.ui.thumb.ThumbLoader
import com.xenyaa.videoshot.wizard.CropOutcome
import com.xenyaa.videoshot.wizard.Haptics
import com.xenyaa.videoshot.wizard.LoadedVideo
import com.xenyaa.videoshot.wizard.SystemHaptics
import com.xenyaa.videoshot.wizard.ThumbMark
import com.xenyaa.videoshot.wizard.WizardData
import com.xenyaa.videoshot.wizard.frames.EmptyFrameSource
import com.xenyaa.videoshot.wizard.frames.FrameSource
import com.xenyaa.videoshot.wizard.frames.StoryboardFrameSource
import com.xenyaa.videoshot.wizard.frames.framePlanOf
import com.xenyaa.videoshot.wizard.sweepDraftDirs
import com.xenyaa.videoshot.youtube.OkHttpYoutube
import com.xenyaa.videoshot.youtube.Youtube
import okhttp3.OkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.xenyaa.videoshot.capture.Capture
import com.xenyaa.videoshot.capture.ManualImageStore
import com.xenyaa.videoshot.capture.WebViewCapture
import com.xenyaa.videoshot.core.similarity.FilterStrength
import com.xenyaa.videoshot.player.Player
import com.xenyaa.videoshot.player.WebViewPlayer
import com.xenyaa.videoshot.player.previewFramesOf
import com.xenyaa.videoshot.query.OkHttpGeminiClient
import com.xenyaa.videoshot.query.QueryResolver
import com.xenyaa.videoshot.ui.account.AccountDeps
import com.xenyaa.videoshot.ui.shell.AppRootDeps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * 手動注入的組裝點（階段 2 決定不用 Hilt）。
 * 兩個 DB 都建在 filesDir —— 不可用 cacheDir，系統或使用者清快取會把圖庫清掉（規格第四節）。
 *
 * 實作 [AppRootDeps]——`AppRoot` 認得的是那個窄介面，不是這整個類別；見它的 KDoc。
 */
class AppContainer(context: Context) : AppRootDeps {

    private val appContext = context.applicationContext

    /** 720p 截圖工作用的 scope：跟著整個 app，不跟某個畫面（關掉 Lightbox 也要截完、存完） */
    private val hdScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 全 app 一個藏起來的播放器（規格第七節「截圖工作」），由 `MainActivity` 掛在最底層 */
    val hdPlayerSlot: HdPlayerSlot by lazy { HdPlayerSlot(hdScope) }

    /** 截 Lightbox 正在看的那張的 720p、替【截圖】截最高畫質（規格第七節「截圖工作」） */
    val hdCapture: HdCapture by lazy {
        HdCapture(
            scope = hdScope,
            slot = hdPlayerSlot,
            watchPage = { if (fakeYoutubeBlocked) WatchPage(FetchResult.RATE_LIMITED, null, null) else youtube.watchPage(it) },
            thumbs = hdThumbs,
            cache = cacheRepo,
            codec = BitmapHdCodec(),
            shotExists = { libraryRepo.shotById(it) != null },
            nowSec = { System.currentTimeMillis() / 1000 },
            background = hdBackground,
            cooldown = settings,
            log = if (appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { msg -> Log.d("VsHd", msg) } else { _ -> },
        )
    }

    /** 開 app 的時間：背景預取等 10 秒再開始 */
    private val startedAtMs = System.currentTimeMillis()

    /** 背景補圖（規格第七節）：前後張與預取，沒事時截圖工作來要 */
    private val hdBackground: HdBackground by lazy {
        HdBackground(
            scope = hdScope,
            cache = cacheRepo,
            library = libraryRepo,
            cooldown = settings,
            daily = settings,
            conditions = AndroidHdConditions(appContext),
            keeper = HdCacheKeeper(
                cacheRepo,
                hdThumbs,
                newest = { libraryRepo.homeFeed(after = null, limit = HD_PREFETCH_LIMIT).items },
                nowSec = { System.currentTimeMillis() / 1000 },
            ),
            backfillDone = { backfillManager.progress().let { it.done >= it.total } },
            onWall = { backfillPriority.seen().shots },
            nowSec = { System.currentTimeMillis() / 1000 },
            random = { Random.nextDouble() },
            sleep = { delay(it) },
            startedAtMs = startedAtMs,
        ).also { it.onWake = ::wakeHd }
    }

    /** 叫截圖工作跟背景要下一批；回填在別的執行緒呼叫，所以切回主執行緒 */
    private fun wakeHd() {
        hdScope.launch { hdCapture.wake() }
    }

    private val hdLoader: HdLoader by lazy {
        HdLoader(hdThumbs, cacheRepo, { System.currentTimeMillis() / 1000 }, Dispatchers.IO) { file ->
            BitmapFactory.decodeFile(file.path)?.asImageBitmap()
        }
    }

    override val youtubeCooldown: YoutubeCooldown get() = settings

    /** 假裝被 YouTube 擋住：只有開發測試版的 `FakeBlockReceiver` 會設，截圖工作抓 watch page 時回「被限制」 */
    @Volatile
    var fakeYoutubeBlocked = false

    override val lightboxHd: LightboxHd by lazy {
        object : LightboxHd {
            override fun peek(shotId: Long) = hdLoader.peek(shotId)
            override suspend fun image(shot: ShotRow) = hdLoader.load(shot)
            override suspend fun preload(shot: ShotRow) = hdLoader.preload(shot)
            override fun view(shot: ShotRow?) = hdCapture.view(shot)
            override fun neighbors(shots: List<ShotRow>) = hdBackground.neighbors(shots)
            override suspend fun screenshot(shot: ShotRow) = hdCapture.screenshot(shot)
            override val written: Flow<Long> = hdCapture.written
            override val blocked: Flow<Long> = hdCapture.blocked
            override fun takeBlockedNotice() = hdCapture.takeBlockedNotice()
            override fun setPaused(paused: Boolean) = hdCapture.setPaused(paused)
            override fun evict(shotId: Long) = hdLoader.evict(shotId)
        }
    }

    val libraryDb: LibraryDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            LibraryDatabase::class.java,
            File(appContext.filesDir, "library.db").path,
        )
            .setDriver(BundledSQLiteDriver())
            .addCallback(LibrarySchemaCallback)
            .addMigrations(*LIBRARY_MIGRATIONS)
            .build()
    }

    val cacheDb: CacheDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            CacheDatabase::class.java,
            File(appContext.filesDir, "cache.db").path,
        )
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
    }

    override val settings: AppSettings by lazy { AppSettings(appContext) }

    override val queryResolver: QueryResolver by lazy {
        QueryResolver(
            gemini = OkHttpGeminiClient(httpClient, Dispatchers.IO),
            geminiKey = { settings.geminiKey.first() },
            // 每次查詢都重新取得——理由見 QueryResolver 建構子參數的 KDoc
            vocabulary = { libraryRepo.queryVocabulary() },
        )
    }

    override val libraryRepo: LibraryRepo by lazy {
        RoomLibraryRepo(libraryDb, Dispatchers.IO, onChanged = { settings.markChanged() })
    }

    val cacheRepo: CacheRepo by lazy { RoomCacheRepo(cacheDb, Dispatchers.IO) }

    override val shotDeleter: ShotDeleter by lazy { ShotDeleter(libraryRepo, thumbs, cacheRepo, Dispatchers.IO, hdThumbs = hdThumbs) }

    override val facetUsage: FacetUsage by lazy { FacetUsage(libraryRepo, cacheRepo) }

    private val facetEdits: FacetEdits by lazy { FacetEdits(libraryRepo, facetUsage) }

    /** 整個 app 共用一個 OkHttpClient —— 它自帶連線池與執行緒池，每次 new 一個會把資源用光。 */
    private val httpClient: OkHttpClient by lazy { OkHttpClient() }

    val youtube: Youtube by lazy { OkHttpYoutube(httpClient, Dispatchers.IO) }

    private val fileThumbs: FileThumbs by lazy {
        FileThumbs(
            root = File(appContext.filesDir, "thumbs"),
            io = Dispatchers.IO,
            useOf = { shotId -> cacheRepo.thumbState(shotId)?.let { ThumbUse(it.sbLevel, it.frameIndex, it.state == "lost") } },
            // 720p 放系統快取資料夾：全部能重建（規格第四節）
            hdRoot = File(appContext.cacheDir, "hd720"),
        )
    }

    val thumbs: Thumbs get() = fileThumbs

    /** 720p 大圖的檔案（規格第七節「720p 大圖」） */
    val hdThumbs: HdThumbs get() = fileThumbs

    /** 回填每處理完一支影片加一，縮圖牆上還在等回填的格子據此重讀（`ThumbLoader.revision`） */
    private val thumbRevision = MutableStateFlow(0L)

    /** 畫面上在等回填的格子（縮圖牆登記、回填挑下一支時讀） */
    private val backfillPriority = BackfillPriority(onNewVideo = {
        scheduleBackfill(appContext)
        // 照片牆上出現等截圖的照片也是背景補圖的事
        wakeHd()
    })

    /**
     * 記憶體 LRU 的容量依裝置可用記憶體估：一張 320×180 的 ARGB_8888 約 230 KB，
     * 取可用堆疊的 1/8 換算張數，夾在 60～240 之間。
     * 固定寫死一個數字的話，低階機會 OOM、高階機又白白重複解碼。
     */
    override val thumbLoader: ThumbLoader by lazy {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val budgetBytes = am.memoryClass.toLong() * 1024 * 1024 / 8
        val entries = (budgetBytes / (320L * 180 * 4)).toInt().coerceIn(60, 240)
        ThumbLoader(
            thumbs = thumbs,
            decodeFile = { file -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() } },
            cover = coverFetcher::invoke,
            maxEntries = entries,
            revision = thumbRevision,
            watchPending = { shot -> backfillPriority.show(shot) },
        )
    }

    private val coverFetcher: CoverFetcher by lazy {
        CoverFetcher(
            client = httpClient,
            dir = File(appContext.cacheDir, "covers"),
            io = Dispatchers.IO,
            decode = { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() },
        )
    }

    val sheetHarvester: SheetHarvester by lazy { SheetHarvester(youtube, thumbs, Dispatchers.Default) }

    val backfillManager: BackfillManager by lazy {
        BackfillManager(
            libraryRepo = libraryRepo,
            cacheRepo = cacheRepo,
            shotDeleter = shotDeleter,
            thumbs = thumbs,
            fetchWatchPage = { videoId -> youtube.watchPage(videoId) },
            harvest = { videoId, spec, level, frameIndexes ->
                sheetHarvester.harvest(videoId, spec, level, frameIndexes) {
                    youtube.watchPage(videoId).storyboardSpec?.let { Storyboard.parse(it) }
                }
            },
            io = Dispatchers.IO,
            nowSec = { System.currentTimeMillis() / 1000 },
            onVideoDone = {
                thumbRevision.update { it + 1 }
                // 小圖回填補完最新那批，預取才開始
                wakeHd()
            },
            priority = backfillPriority,
            cooldown = settings,
        )
    }

    val localSheetCropper: LocalSheetCropper by lazy {
        LocalSheetCropper(thumbs, Dispatchers.IO, Dispatchers.Default)
    }

    /** 精靈用得到的資料存取。窄介面的理由見 `WizardData` 的註解。 */
    override val wizardData: WizardData by lazy {
        object : WizardData {
            override suspend fun watchPage(videoId: String) = youtube.watchPage(videoId)
            override suspend fun recentVideos(limit: Int) = libraryRepo.recentVideos(limit)
            override suspend fun syncVideoTitle(videoId: String, meta: VideoMeta) =
                meta.title.isNotBlank() && libraryRepo.syncVideoTitle(videoId, meta.title, meta.channelTitle)
            // 直接用 repo 的查詢 —— 它把層級寫進 SQL。自己撈 shotsOfVideo 再 mapNotNull
            // 會漏掉 sbLevel 這個條件，把別的層級的格號當成這一層的鎖定格
            override suspend fun takenFrameIndexes(videoId: String, level: Int) =
                libraryRepo.takenFrameIndexes(videoId, level)
            override suspend fun distinctPlaces() = libraryRepo.distinctPlaces()
            override suspend fun tagSuggestions() = libraryRepo.tagSuggestions()

            override suspend fun cropThumbs(
                videoId: String,
                sbSpec: String?,
                frameIndexes: List<Int>,
                onProgress: (Int, Int) -> Unit,
            ): CropOutcome {
                // 純解析，**不連網** —— sheet 已經在本機，這一步不該再等 YouTube。
                // pickLevel 對同一份 spec 是決定性的，所以挑到的層級與第二步寫 sheet 時完全一致
                val picked = sbSpec?.let { Storyboard.parse(it) }?.let { Storyboard.pickLevel(it) }
                    ?: return CropOutcome(emptyList(), frameIndexes)
                val result = localSheetCropper.crop(
                    videoId = videoId,
                    level = picked,
                    sheetsDir = sheetsDirFor(videoId, picked.level),
                    frameIndexes = frameIndexes,
                    onProgress = onProgress,
                )
                return CropOutcome(result.written.map { it.frameIndex }, result.missing)
            }

            override suspend fun commit(video: VideoEntity, picks: List<NewShot>) =
                libraryRepo.commitPicks(video, picks)

            override suspend fun adoptManual(videoId: String, shotId: Long, file: File) =
                thumbs.adoptManual(videoId, shotId, file)

            override suspend fun markThumbStates(videoId: String, marks: List<ThumbMark>) {
                val now = System.currentTimeMillis() / 1000
                cacheRepo.putThumbStates(
                    marks.map {
                        // 沒好的排進回填：現在就可以重試（規格第十一節的退避從第一次失敗開始算）
                        ThumbStateEntity(it.shotId, videoId, it.level, it.frameIndex, if (it.ok) "ok" else "missing", 0, if (it.ok) 0 else now, null)
                    }
                )
            }

            /**
             * `draft` 表把 `video_id` 與 `step` 拉成獨立欄位（規格第四節），所以這裡要解一次 JSON
             * 才填得出來。**介面收的仍然是字串** —— 讓接線層認得 payload 的欄位，
             * 就等於讓草稿格式漏到 `:core` 之外。
             */
            override suspend fun saveDraft(json: String) {
                val payload = DraftCodec.decode(json) ?: return
                cacheRepo.saveDraft(
                    DraftEntity(
                        videoId = payload.videoId,
                        step = payload.step,
                        payload = json,
                        updatedAt = System.currentTimeMillis() / 1000,
                    )
                )
            }

            override suspend fun currentDraft(): String? = cacheRepo.currentDraft()?.payload

            /** 清草稿**連目錄一起刪** —— 手動圖在完成前都在那裡（規格第五節）。 */
            override suspend fun clearDraft(videoId: String) {
                cacheRepo.clearDraft()
                deleteDraftFiles(videoId)
            }

            override suspend fun deleteDraftFiles(videoId: String) {
                withContext(Dispatchers.IO) {
                    File(appContext.filesDir, "drafts/$videoId").deleteRecursively()
                }
            }

            override suspend fun sweepDraftFiles(keep: () -> Set<String>, olderThanMillis: Long) {
                withContext(Dispatchers.IO) {
                    sweepDraftDirs(File(appContext.filesDir, "drafts"), keep, olderThanMillis)
                }
            }
        }
    }

    override val accountDeps: AccountDeps by lazy {
        object : AccountDeps {
            override val filterStrength = settings.filterStrength
            override suspend fun setFilterStrength(value: FilterStrength) = settings.setFilterStrength(value)

            override val geminiKeySet = settings.geminiKey.map { it != null }
            override suspend fun setGeminiKey(plain: String) = settings.setGeminiKey(plain)
            override suspend fun clearGeminiKey() = settings.clearGeminiKey()

            override suspend fun stats(thisMonth: String) = libraryRepo.accountStats(thisMonth)
            override suspend fun tags() = libraryRepo.allTagsWithUsage()
            override suspend fun renameTag(id: Long, name: String, aliases: List<String>) =
                facetEdits.renameTag(id, name, aliases)
            override suspend fun deleteTag(id: Long) = facetEdits.deleteTag(id)
            override suspend fun places() = libraryRepo.allPlacesWithUsage()
            override suspend fun renamePlace(id: Long, name: String, aliases: List<String>) =
                facetEdits.renamePlace(id, name, aliases)
            override suspend fun mergePlace(fromId: Long, toId: Long) = facetEdits.mergePlace(fromId, toId)
            override suspend fun deletePlace(id: Long) = facetEdits.deletePlace(id)
            override suspend fun mergeTag(fromId: Long, toId: Long) = facetEdits.mergeTag(fromId, toId)

            override val thumbColumns = settings.thumbColumns
            override suspend fun setThumbColumns(value: Int) = settings.setThumbColumns(value)

            /**
             * `thumbs/` 遞迴掃檔案大小 ＋ `library.db` 的檔案大小。**不含 `cache.db`／草稿**——
             * 那些是可重建的快取（AGENTS.md「無法重建的在 library.db，DB 外面的都能重建」），
             * 使用者關心的是「圖庫本身佔多少空間」，不是暫存檔。
             */
            override suspend fun hdUsageBytes(): Long = cacheRepo.hdBytesTotal()
            override suspend fun hdBackgroundStatus(): HdBackgroundStatus = hdBackground.status()
            override suspend fun storageUsageBytes(): Long = withContext(Dispatchers.IO) {
                val thumbsBytes = File(appContext.filesDir, "thumbs").walkTopDown()
                    .filter { it.isFile }.sumOf { it.length() }
                val dbBytes = File(appContext.filesDir, "library.db").let { if (it.exists()) it.length() else 0L }
                thumbsBytes + dbBytes
            }

            override val linkedAccount = settings.linkedAccount
            override suspend fun beginLink(activity: Activity): LinkOutcome {
                val outcome = googleAuth.beginLink(activity)
                if (outcome is LinkOutcome.Linked) {
                    settings.setLinkedAccount(outcome.account)
                }
                return outcome
            }
            override suspend fun finishLink(data: Intent): LinkedGoogleAccount {
                val account = googleAuth.finishLink(data)
                settings.setLinkedAccount(account)
                return account
            }
            /**
             * 沒有連結時是無害的 no-op——沒有帳號可斷（`settings.linkedAccount` 是這個行程／裝置
             * 目前真正的連結狀態，不能靠 `GisGoogleAuth.pendingAccount` 那種只在 beginLink／
             * finishLink 同一次互動內有效的記憶體欄位，理由見 `GoogleAuth.unlink` 的 KDoc）。
             */
            override suspend fun unlink() {
                val email = settings.linkedAccount.first()?.email ?: return
                // 撤銷授權失敗（沒網路、授權當初是別的 Cloud 專案給的）也照樣在本機中斷連結：
                // 使用者要的是「這台不再用這個帳號備份」，Google 那邊殘留的授權可以在 Google 帳戶裡自己移除。
                // 2026-10-27 換了 Cloud 專案後，舊授權撤不掉，【中斷連結】永遠失敗、也無法重新連結。
                try {
                    googleAuth.unlink(email)
                } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("VsGoogleAuth", "撤銷 Google 授權失敗，仍在本機中斷連結", e)
                }
                settings.clearLinkedAccount()
                withContext(Dispatchers.IO) { avatarFile.delete() }
            }

            override suspend fun cachedAvatar(): ImageBitmap? = withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(avatarFile.path)?.asImageBitmap()
            }
            override suspend fun refreshAvatar(): ImageBitmap? {
                val bytes = driveAvatar.fetch()
                return withContext(Dispatchers.IO) {
                    if (bytes == null) {
                        avatarFile.delete()
                        null
                    } else {
                        avatarFile.writeBytes(bytes)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                }
            }

            override val lastBackupAtEpochSec = settings.lastBackupAt
            override suspend fun backupNow() = backupManager.runIfDue(force = true)

            override suspend fun backfillProgress() = backfillManager.progress()
            /**
             * 重設成 missing 之後**一定要再排一次回填作業**：開機時排的那個 work 在使用者按到
             * 這顆按鈕時通常早就跑完進入終結狀態了，不重排的話這些剛變回 missing 的格子要等到
             * 下次開 app 才有人處理（全分支最終審查 Important 發現）。replace＝false：不蓋掉已經在排隊
             * 的工作。
             */
            override suspend fun retryLostThumbs() {
                backfillManager.retryLost()
                com.xenyaa.videoshot.backfill.scheduleBackfill(appContext)
            }
            override suspend fun deleteLostThumbs() = backfillManager.deleteLostShots()
        }
    }

    val googleAuth: GoogleAuth by lazy {
        GisGoogleAuth(
            context = appContext,
            webClientId = appContext.getString(R.string.google_signin_web_client_id),
            io = Dispatchers.IO,
        )
    }

    val backupStore: BackupStore by lazy {
        DriveBackupStore(
            http = httpClient,
            accessToken = { googleAuth.accessToken() },
            io = Dispatchers.IO,
        )
    }

    private val driveAvatar: DriveAvatar by lazy {
        DriveAvatar(http = httpClient, accessToken = { googleAuth.accessToken() }, io = Dispatchers.IO)
    }

    /** 帳號頭像存在 cacheDir：掉了下次開 app 會再抓，不必備份。 */
    private val avatarFile: File by lazy { File(appContext.cacheDir, "account_avatar") }

    val backupManager: BackupManager by lazy {
        BackupManager(
            snapshotTo = { dest -> BackupSnapshotter(libraryDb, Dispatchers.IO).snapshotTo(dest) },
            store = backupStore,
            workDir = File(appContext.filesDir, "backup_work"),
            io = Dispatchers.IO,
            deviceName = { android.os.Build.MODEL ?: "Android" },
            shotCount = { libraryRepo.accountStats(monthOf(LocalDate.now().toString())).totalShots },
            // 沒連結帳號就沒有備份的去處，連【立即備份】也不做（見 BackupManager.runIfDue）
            isLinked = { settings.linkedAccount.first() != null },
            lastChangedAtSec = { settings.lastChangedAt.first() },
            lastBackupAtSec = { settings.lastBackupAt.first() },
            nowSec = { System.currentTimeMillis() / 1000 },
            markBackedUp = { at -> settings.markBackedUp(at) },
        )
    }

    /** 見 `AppRootDeps.listBackups`／`restore` 的 KDoc：介面不收整個 `RestoreManager`,這裡是唯一組出它的地方。 */
    private val restoreManager: RestoreManager by lazy {
        RestoreManager(
            store = backupStore,
            libraryDb = libraryDb,
            libraryDbFile = File(appContext.filesDir, "library.db"),
            cacheRepo = cacheRepo,
            draftsDir = File(appContext.filesDir, "drafts"),
            workDir = File(appContext.filesDir, "restore_work"),
            thumbs = thumbs,
            io = Dispatchers.IO,
            hdThumbs = hdThumbs,
        )
    }

    override suspend fun listBackups(): List<RemoteBackup> = restoreManager.listBackups()

    override suspend fun restore(backup: RemoteBackup): RestoreResult = restoreManager.restore(backup)

    /**
     * 這支影片在這個層級的 sheet 目錄。**寫的人（第二步下載）與讀的人（第三步裁圖）必須同一個路徑**，
     * 不一致的話第三步一張圖都裁不出來，而且看起來只像「縮圖沒好」—— 所以這個約定不能是
     * 兩處各寫一次的字串常值。
     *
     * 層級進路徑是必要的：續做時重抓 spec 可能換到別的層級，而 `M{n}.jpg` 的檔名裡沒有層級，
     * 沿用舊檔就是拿 L2 的 sheet 去裁 L3 的座標 —— 裁出來的是別的畫面而且看起來完全正常。
     */
    private fun sheetsDirFor(videoId: String, level: Int): File =
        File(appContext.filesDir, "drafts/$videoId/sheets/L$level")

    /**
     * 剪輯的選素材：只讀手機的 MediaStore。權限每次都現問（使用者可能剛從系統設定回來），
     * 所以 [ClipDeps.grantedMediaPermissions] 是函式，不是建構時就固定的集合。
     */
    override val clipDeps: ClipDeps by lazy {
        val resolver = appContext.contentResolver
        // 容量跟 thumbLoader 一樣依裝置記憶體等級抓：預算 1/8，每張約 256×256×4 bytes
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mediaBudgetBytes = am.memoryClass.toLong() * 1024 * 1024 / 8
        val mediaEntries = (mediaBudgetBytes / (256L * 256 * 4)).toInt().coerceIn(60, 200)
        // 沒連結先走帳號頁同一套連結（成功時寫進 settings.linkedAccount），再要 youtube.upload
        val uploadAuth = UploadAuthFlow(
            auth = googleAuth,
            linkedEmail = { settings.linkedAccount.first()?.email },
            beginLink = accountDeps::beginLink,
            finishLink = accountDeps::finishLink,
        )
        object : ClipDeps {
            override val mediaLibrary: MediaLibrary = MediaStoreLibrary(resolver, Dispatchers.IO)
            override val mediaDeleter: MediaDeleter = MediaStoreDeleter(appContext, Build.VERSION.SDK_INT, Dispatchers.IO)
            override val mediaThumbLoader = MediaThumbLoader(
                decode = mediaStoreThumbDecoder(resolver, Dispatchers.IO),
                maxEntries = mediaEntries,
            )
            override fun sdkInt(): Int = Build.VERSION.SDK_INT
            override fun grantedMediaPermissions(): Set<String> =
                mediaPermissionsFor(Build.VERSION.SDK_INT)
                    .filter { appContext.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
                    .toSet()
            override val cacheRepo: CacheRepo get() = this@AppContainer.cacheRepo
            override fun now(): Long = System.currentTimeMillis()
            override fun enqueueExport(taskId: Long) = enqueueClipExport(appContext, taskId)
            override fun enqueueStoryboardPoll(taskId: Long) =
                com.xenyaa.videoshot.publish.enqueueStoryboardPoll(appContext, taskId, delayMs = 0L)
            override fun cancelStoryboardPoll(taskId: Long) =
                com.xenyaa.videoshot.publish.cancelStoryboardPoll(appContext, taskId)
            override fun cancelQuotaResume(taskId: Long) =
                com.xenyaa.videoshot.publish.cancelQuotaResume(appContext, taskId)
            override suspend fun beginUploadAuth(activity: Activity): UploadAuthStep = uploadAuth.begin(activity)
            override suspend fun afterUploadAuthConsent(activity: Activity, step: UploadAuthStep, data: Intent): UploadAuthStep =
                uploadAuth.afterConsent(activity, step, data)
            override suspend fun cancelExport(taskId: Long) = cancelClipExport(appContext, taskId)
            override suspend fun resumeExports() =
                resumeClipExports(appContext, cacheRepo, now(), onQuotaResumed = clipExportNotifier::dismissResult)
            override suspend fun deleteExportFiles(taskId: Long) =
                withContext(Dispatchers.IO) { deleteEditTaskDir(appContext.filesDir, taskId) }
            override fun viewingExport(taskId: Long?) { clipExportNotifier.viewingTaskId = taskId }
            override fun dismissExportResult(taskId: Long) = clipExportNotifier.dismissResult(taskId)
            override suspend fun cleanupExportFiles() = withContext(Dispatchers.IO) {
                deleteOrphanEditDirs(appContext.filesDir) { cacheRepo.editTasks().first().mapTo(HashSet()) { it.id } }
            }
            override val exportSuggestionsLoader = ExportSuggestionsLoader(
                reader = AndroidMediaFactsReader(appContext, Dispatchers.IO),
                namer = GeocoderPlaceNamer(appContext, Dispatchers.IO),
                knownTags = { libraryRepo.allTagsWithUsage().map { KnownName(it.name, it.aliases) } },
                knownPlaces = { libraryRepo.allPlacesWithUsage().map { KnownName(it.name, it.aliases) } },
                zone = ZoneId.systemDefault(),
            )
            override fun notificationPermissionMissing(): Boolean =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    appContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        }
    }

    /** 剪輯輸出的通知；也是前景服務通知的來源。 */
    val clipExportNotifier: AndroidClipExportNotifier by lazy { AndroidClipExportNotifier(appContext) }

    /** 存進手機相簿：剪輯成品與 Lightbox【截圖】。 */
    val mediaSaver: MediaStoreSaver by lazy { MediaStoreSaver(appContext.contentResolver) }

    /** 剪輯輸出一個任務的完整流程（背景工作 `ClipExportWorker` 呼叫它）。 */
    val clipExportRunner: ClipExportRunner by lazy {
        ClipExportRunner(
            repo = cacheRepo,
            library = clipDeps.mediaLibrary,
            exporter = Media3ClipExporter(appContext),
            saver = mediaSaver,
            notifier = clipExportNotifier,
            canReadMedia = { mediaAccessOf(Build.VERSION.SDK_INT, clipDeps.grantedMediaPermissions()) != MediaAccess.DENIED },
            dirFor = ::editTaskDir,
            freeBytes = { StatFs(appContext.filesDir.path).availableBytes },
            now = { clipDeps.now() },
        )
    }

    /** 一個剪輯任務的工作資料夾（成品 `out.mp4` 在裡面）；輸出與上傳必須是同一個。 */
    private fun editTaskDir(taskId: Long): File = File(appContext.filesDir, "edits/$taskId")

    /**
     * 上傳用的 HTTP：共用 [httpClient] 的連線池與執行緒池，只把逾時拉長——一段 8 MiB，
     * 預設的 10 秒在慢的上行網路寫不完、也等不到 YouTube 收完一段的回應。
     */
    private val uploadHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /** 剪輯任務上傳到 YouTube 的流程（輸出完變上傳中之後，同一個背景工作接著呼叫它）。 */
    val clipUploadRunner: ClipUploadRunner by lazy {
        ClipUploadRunner(
            repo = cacheRepo,
            uploader = OkHttpYoutubeUploader(uploadHttpClient, Dispatchers.IO),
            token = { forceRefresh ->
                // 用帳號頁連結的同一個 Google 帳號；中斷連結後當成授權失效
                val email = settings.linkedAccount.first()?.email ?: throw GoogleAuthRevoked("沒有連結")
                googleAuth.youtubeAccessToken(email, forceRefresh)
            },
            awaitNetwork = { timeoutMs -> awaitValidatedNetwork(appContext, timeoutMs) },
            schedulePoll = { id, delayMs -> enqueueStoryboardPoll(appContext, id, delayMs) },
            scheduleQuotaResume = { id, delayMs -> enqueueQuotaResume(appContext, id, delayMs) },
            notifier = clipExportNotifier,
            dirFor = ::editTaskDir,
            now = { clipDeps.now() },
        )
    }

    /** 上傳完之後等 YouTube 產生縮圖（背景工作 `StoryboardPollWorker` 呼叫它）。 */
    val storyboardPoller: StoryboardPoller by lazy {
        StoryboardPoller(
            repo = cacheRepo,
            youtube = youtube,
            notifier = clipExportNotifier,
            schedule = { id, delayMs -> enqueueStoryboardPoll(appContext, id, delayMs) },
            now = { clipDeps.now() },
        )
    }

    /**
     * `ClipExportWorker` 跑一個任務：先輸出（有勾自動上傳的輸出完變上傳中），再上傳——同一個工作、
     * 同一個前景服務，上傳完 `clip-export` 串才輪到下一支。兩個 runner 都只處理自己那一段的狀態，
     * 所以重開後從上傳中開始的任務會直接跳過輸出。
     */
    suspend fun runClipTask(taskId: Long) {
        clipExportRunner.run(taskId)
        // 輸出完到上傳的第一段之間，進度通知還寫著「輸出影片中 100%」：先換成上傳中
        cacheRepo.editTask(taskId).first()
            ?.takeIf { it.state == EditTaskState.UPLOADING }
            ?.let { clipExportNotifier.progress(it, it.progress) }
        clipUploadRunner.run(taskId)
    }

    override val haptics: Haptics by lazy { SystemHaptics(appContext) }

    /**
     * 這支影片的手動補圖存放處。與 sheet 同樣綁在草稿上：
     * `drafts/{videoId}/manual/`，精靈完成或捨棄時整個 `drafts/{videoId}/` 一起刪（規格第四節）。
     */
    override fun manualImagesFor(videoId: String): ManualImageStore =
        ManualImageStore(File(appContext.filesDir, "drafts/$videoId/manual"))

    /**
     * 播放器接上之後建對應的截圖器。
     *
     * 只有 `WebViewPlayer` 截得到圖 —— 它握著那個 WebView 的 JS 執行入口。
     * 其他實作（例如測試用的 `FakePlayer`）回 null，畫面上按【截圖】會得到「播放器還沒準備好」。
     */
    override fun captureFor(player: Player): Capture? = when (player) {
        is WebViewPlayer -> WebViewCapture(
            eval = { player.evaluate(it) },
            decode = { BitmapFactory.decodeByteArray(it, 0, it.size) },
        )
        else -> null
    }

    override suspend fun saveImage(jpeg: ByteArray, name: String): String? = mediaSaver.saveImage(jpeg, name)

    /** 原片播放拖曳預覽的圖來源；沒有 storyboard 回 null。快取放 `cacheDir/preview/`。 */
    override fun previewFramesFor(videoId: String, page: WatchPage): (suspend (Double) -> ImageBitmap?)? =
        previewFramesOf(videoId, page, appContext.cacheDir, youtube)?.let { it::at }

    /**
     * 第二步的縮圖來源。解不出 storyboard 時給一個空的來源 ——
     * 空牆，但第二步仍然進得去（規格第七節降級表）。
     */
    override fun frameSourceFor(video: LoadedVideo): FrameSource {
        val (plan, level) = framePlanOf(video.videoId, video.page)
        val spec = video.page.storyboardSpec?.let { Storyboard.parse(it) }
        if (level == null || spec == null) {
            // 空牆，但第二步進得去（規格第七節降級表）。plan 由 framePlanOf 算出來的那一份已經是空的
            return EmptyFrameSource(video.videoId)
        }
        return StoryboardFrameSource(
            videoId = video.videoId,
            spec = spec,
            level = level,
            frameCount = plan.frameCount,
            sheetsDir = sheetsDirFor(video.videoId, level.level),
            youtube = youtube,
            refreshSpec = { youtube.watchPage(video.videoId).storyboardSpec?.let { Storyboard.parse(it) } },
            io = Dispatchers.IO,
            compute = Dispatchers.Default,
        )
    }
}
