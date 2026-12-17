package com.xenyaa.videoshot.backfill

import com.xenyaa.videoshot.core.backfill.BackfillPolicy
import com.xenyaa.videoshot.core.backfill.backfillFrame
import com.xenyaa.videoshot.core.storyboard.Storyboard
import com.xenyaa.videoshot.core.storyboard.StoryboardLevel
import com.xenyaa.videoshot.core.storyboard.StoryboardSpec
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.ShotDeleter
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.LibraryRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.HarvestResult
import com.xenyaa.videoshot.thumbs.ThumbKey
import com.xenyaa.videoshot.thumbs.Thumbs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class BackfillProgress(val done: Int, val total: Int, val lostCount: Int)

sealed interface BackfillRunResult {
    /** 目前沒有到期該處理的格子。 */
    data object Idle : BackfillRunResult

    /** 遇到 429 或頁面結構解析失敗（規格第十一節）：整批暫停,呼叫端該回 `Result.retry()` 交給 WorkManager 的退避。 */
    data object Paused : BackfillRunResult

    /** 這次處理了一些，[remaining] 代表還有沒有其他到期的格子在等（呼叫端據此決定要不要接著排下一個 work）。 */
    data class Continued(val remaining: Boolean) : BackfillRunResult
}

/**
 * 縮圖回填的協調者（規格第十一節）。**不直接依賴 `Youtube`／`SheetHarvester`**——只收
 * [fetchWatchPage]／[harvest] 兩個函式，比照 `BackupManager` 收 `snapshotTo` 函式的既有理由：
 * 核心判斷邏輯（分類、退避、暫停、進度）因此能用一般 JVM 測試＋假物件驗證，不必掛 Robolectric 或連網。
 *
 * 每張照片一列 `thumb_state`，記下**用的縮圖格**：自己的層級還在就抓自己的格；
 * 手動補圖、或自己的層級已經不在（兩次取圖之間 YouTube 換過 storyboard spec），拿最接近收藏秒數的那一格頂著
 * （[backfillFrame]）。watch page 每支影片只抓一次，同一層要抓的格子一起交給 [harvest]
 */
class BackfillManager(
    private val libraryRepo: LibraryRepo,
    private val cacheRepo: CacheRepo,
    private val shotDeleter: ShotDeleter,
    private val thumbs: Thumbs,
    private val fetchWatchPage: suspend (videoId: String) -> WatchPage,
    private val harvest: suspend (
        videoId: String,
        spec: StoryboardSpec,
        level: StoryboardLevel,
        frameIndexes: List<Int>,
    ) -> HarvestResult,
    private val io: CoroutineDispatcher,
    private val nowSec: () -> Long,
    /** 影片間節流的實際等待方式——注入而不是直接呼叫 `kotlinx.coroutines.delay`，測試才能設成 no-op。
     *  刻意不取名叫 `delay`：那會跟 `kotlinx.coroutines.delay` 頂層函式同名，容易讓人誤讀成自我遞迴。 */
    private val sleep: suspend (Long) -> Unit = { ms -> delay(ms) },
    private val videoGapMs: Long = 3_000L,
    private val batchLimit: Int = 500,
    /** 一支影片處理完（寫好、或判定抓不回來）就叫一次，讓畫面上還在等回填的格子重讀 */
    private val onVideoDone: () -> Unit = {},
    /** 先補畫面上在等的，再從畫面的日期往舊的補（[pickNextVideo]） */
    private val priority: BackfillPriority = BackfillPriority(),
) {
    /**
     * 規格第十一節步驟 1：掃 library.db 全部照片，自己的縮圖檔不在的補進 thumb_state。
     * 已追蹤的不動，只有標成 ok、用的那一格檔案卻不見的改回 missing（thumb_state 由檔案在不在推導）——
     * 不改的話畫面會一直等一張不會來的圖；頂著用的格可能是別張照片自己的檔，那張被刪了就會這樣
     */
    suspend fun scanForMissing(): Unit = withContext(io) { scan(libraryRepo.allShots()) }

    private fun ownFileExists(shot: ShotRow): Boolean {
        if (shot.source == "manual") return thumbs.manualFileOf(shot.videoId, shot.id).exists()
        val level = shot.sbLevel ?: return false
        val frameIndex = shot.frameIndex ?: return false
        return thumbs.exists(ThumbKey(shot.videoId, level, frameIndex))
    }

    private fun usedFileExists(row: ThumbStateEntity): Boolean {
        val level = row.sbLevel ?: return false
        val frameIndex = row.frameIndex ?: return false
        return thumbs.exists(ThumbKey(row.videoId, level, frameIndex))
    }

    private suspend fun scan(shots: List<ShotRow>) {
        val now = nowSec()
        val toInsert = mutableListOf<ThumbStateEntity>()
        for (shot in shots) {
            if (ownFileExists(shot)) continue
            val row = cacheRepo.thumbState(shot.id)
            when {
                row == null -> toInsert += ThumbStateEntity(shot.id, shot.videoId, shot.sbLevel, shot.frameIndex, "missing", 0, now, null)
                row.state == "ok" && !usedFileExists(row) -> toInsert += row.copy(state = "missing", attempts = 0, nextTryAt = now, lostReason = null)
            }
        }
        if (toInsert.isNotEmpty()) cacheRepo.putThumbStates(toInsert)
    }

    /**
     * 掃描一次、依影片分組處理一批到期的照片（規格第十一節步驟 2）。
     * 影片與影片之間依 [videoGapMs] 節流；遇到 [FetchResult.RATE_LIMITED] 或
     * [FetchResult.PARSE_FAILED] 立刻停止，不繼續處理下一支影片（規格：「整批暫停」）。
     */
    suspend fun runBatch(): BackfillRunResult = withContext(io) {
        val shots = libraryRepo.allShots()
        scan(shots)
        val due = cacheRepo.thumbsDueForRetry(nowSec(), batchLimit)
        if (due.isEmpty()) return@withContext BackfillRunResult.Idle

        // 用的那一格檔案其實已經在（例如掃描之後另一張照片把同一格抓回來了）：就地標成 ok，不抓 watch page
        val (alreadyOnDisk, stillMissing) = due.partition { usedFileExists(it) }
        if (alreadyOnDisk.isNotEmpty()) {
            cacheRepo.putThumbStates(alreadyOnDisk.map { it.copy(state = "ok", attempts = 0, nextTryAt = 0L, lostReason = null) })
            onVideoDone()
        }
        if (stillMissing.isEmpty()) {
            // 這一批被 batchLimit 截斷時，後面還有到期的在等，照實查 `remaining`；不會變成迴圈：這一批都已經改成 ok
            return@withContext BackfillRunResult.Continued(
                remaining = cacheRepo.thumbsDueForRetry(nowSec(), 1).isNotEmpty()
            )
        }

        // 每一支補完才挑下一支：使用者捲到別的月份，下一支就跟著換
        val byVideo = stillMissing.groupBy { it.videoId }.toMutableMap()
        val dateOf = shots.groupBy { it.videoId }.mapValues { (_, list) -> list.maxOf { it.eventDate } }
        var first = true
        while (byVideo.isNotEmpty()) {
            if (!first) sleep(videoGapMs)
            first = false
            val videoId = pickNextVideo(byVideo.keys, dateOf, priority.seen())
            val videoEntries = byVideo.remove(videoId)!!

            val page = fetchWatchPage(videoId)
            when (page.result) {
                FetchResult.RATE_LIMITED, FetchResult.PARSE_FAILED -> return@withContext BackfillRunResult.Paused
                FetchResult.VIDEO_UNAVAILABLE -> markLost(videoEntries, "video_unavailable")
                FetchResult.NO_STORYBOARD -> markNoStoryboard(videoId, videoEntries)
                FetchResult.FETCH_FAILED -> markRetryOrGiveUp(videoEntries)
                FetchResult.OK -> {
                    val spec = Storyboard.parse(page.storyboardSpec!!)
                    if (spec == null) markRetryOrGiveUp(videoEntries) else harvestVideo(videoId, spec, videoEntries)
                }
            }
            onVideoDone()
        }
        val remaining = cacheRepo.thumbsDueForRetry(nowSec(), 1).isNotEmpty()
        BackfillRunResult.Continued(remaining)
    }

    suspend fun progress(): BackfillProgress = withContext(io) {
        val ok = cacheRepo.countByState("ok")
        val missing = cacheRepo.countByState("missing")
        val lost = cacheRepo.countByState("lost")
        BackfillProgress(done = ok, total = ok + missing, lostCount = lost)
    }

    /** 【稍後重試】：全部 lost 的照片重設成 missing。 */
    suspend fun retryLost(): Unit = withContext(io) { cacheRepo.resetLostToMissing(nowSec()) }

    /**
     * 【刪除這些收藏】：只刪掉 lost 的那幾張（不是整支影片——同一支影片可能還有其他狀態正常的照片），
     * 刪除交給既有的 `ShotDeleter`（一次處理 library.db／thumbs/／thumb_state 三邊）。
     */
    suspend fun deleteLostShots(): Unit = withContext(io) {
        cacheRepo.lostThumbs().forEach { shotDeleter.delete(it.shotId) }
    }

    private suspend fun markLost(entries: List<ThumbStateEntity>, reason: String) {
        cacheRepo.putThumbStates(entries.map { it.copy(state = "lost", lostReason = reason) })
    }

    /**
     * 影片沒有逐段縮圖：storyboard 照片抓不回來，標 lost；手動補圖不標 lost，
     * 改成 `capture` 等截圖工作補（規格第十一節，階段 27），照片牆先顯示沙漏
     */
    private suspend fun markNoStoryboard(videoId: String, entries: List<ThumbStateEntity>) {
        val manualIds = libraryRepo.shotsOfVideo(videoId).filter { it.source == "manual" }.map { it.id }.toSet()
        val (manual, storyboard) = entries.partition { it.shotId in manualIds }
        if (manual.isNotEmpty()) cacheRepo.putThumbStates(manual.map { it.copy(state = "capture", lostReason = null) })
        markLost(storyboard, "no_storyboard")
    }

    private suspend fun markRetryOrGiveUp(entries: List<ThumbStateEntity>) {
        if (entries.isEmpty()) return
        val now = nowSec()
        cacheRepo.putThumbStates(
            entries.map { e ->
                val attempts = e.attempts + 1
                if (BackfillPolicy.shouldGiveUp(attempts)) {
                    e.copy(state = "lost", attempts = attempts, lostReason = "retries_exhausted")
                } else {
                    e.copy(state = "missing", attempts = attempts, nextTryAt = BackfillPolicy.nextTryAt(now, attempts))
                }
            }
        )
    }

    /**
     * 一支影片的到期照片：每張算出要抓的那一格（自己的、或頂著的），同一層的一起抓；
     * **抓完以檔案在不在判定**——`SheetHarvester` 對已經存在的檔不回報，那一格可能是別張照片自己的檔
     */
    private suspend fun harvestVideo(videoId: String, spec: StoryboardSpec, entries: List<ThumbStateEntity>) {
        val shotsById = libraryRepo.shotsOfVideo(videoId).associateBy { it.id }
        val targets = entries.associateWith { e ->
            // 照片已經不在的孤兒列（刪除時清 cache 失敗留下的）算不出要抓哪一格，走退避
            shotsById[e.shotId]?.let { backfillFrame(spec, it.sbLevel, it.frameIndex, it.atSec) }
        }
        markRetryOrGiveUp(targets.filterValues { it == null }.keys.toList())

        val resolved = targets.mapNotNull { (e, t) -> t?.let { e to it } }
        for ((level, group) in resolved.groupBy { it.second.level }) {
            harvest(videoId, spec, level, group.map { it.second.frameIndex }.distinct())
            val (ok, failed) = group.partition { (_, t) -> thumbs.exists(ThumbKey(videoId, level.level, t.frameIndex)) }
            if (ok.isNotEmpty()) {
                cacheRepo.putThumbStates(
                    ok.map { (e, t) ->
                        e.copy(sbLevel = level.level, frameIndex = t.frameIndex, state = "ok", attempts = 0, nextTryAt = 0L, lostReason = null)
                    }
                )
            }
            markRetryOrGiveUp(failed.map { it.first })
        }
    }
}
