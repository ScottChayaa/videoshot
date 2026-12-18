package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.backfill.YoutubeCooldown
import com.xenyaa.videoshot.core.hd.HD_DAILY_VIDEO_LIMIT
import com.xenyaa.videoshot.core.hd.HD_FRESH_SEC
import com.xenyaa.videoshot.core.hd.HD_PREFETCH_LIMIT
import com.xenyaa.videoshot.core.hd.HD_PREFETCH_START_DELAY_MS
import com.xenyaa.videoshot.core.hd.HdOutcome
import com.xenyaa.videoshot.core.hd.HdState
import com.xenyaa.videoshot.core.hd.hdStep
import com.xenyaa.videoshot.core.hd.hdVideoGapMs
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.LibraryRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** 背景補圖現在能不能做（帳號頁的縮圖用量頁顯示） */
sealed interface HdBackgroundStatus {
    data object Running : HdBackgroundStatus

    /** 被擋或分不出原因，冷卻到 [untilSec] */
    data class Paused(val untilSec: Long) : HdBackgroundStatus

    /** 今天開的影片到上限了 */
    data object DailyLimit : HdBackgroundStatus
}

/**
 * 背景補圖挑下一支影片（規格第七節「事先預取最新的照片」「背景補圖的節奏與停下」）：
 * 第 2 級是 Lightbox 停下那張的前後幾張，第 3 級是預取。
 * 計入每天上限、換影片之間停一下、遵守跟小圖回填共用的冷卻。只在主執行緒呼叫
 */
class HdBackground(
    scope: CoroutineScope,
    private val cache: CacheRepo,
    private val library: LibraryRepo,
    private val cooldown: YoutubeCooldown,
    private val daily: HdDailyCounter,
    private val conditions: HdConditions,
    private val keeper: HdCacheKeeper,
    private val backfillDone: suspend () -> Boolean,
    /** 照片牆畫面上的照片（`BackfillPriority.seen().shots`）：其中小圖是 `capture`（等截圖）的排在預取前面 */
    private val onWall: () -> List<ShotRow>,
    private val nowSec: () -> Long,
    private val random: () -> Double,
    private val sleep: suspend (Long) -> Unit,
    private val startedAtMs: Long,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : HdBackgroundSource {

    /** 有事了就叫截圖工作來要（接到 `HdCapture.wake`） */
    var onWake: () -> Unit = {}

    private var nearby: List<ShotRow> = emptyList()

    /** 抓不到網頁或分不出原因的影片，排到最後；照排進去的順序 */
    private val back = LinkedHashSet<String>()
    private var lastVideo: String? = null

    /** 這支影片已經讓冷卻次數歸零過 */
    private var resetFor: String? = null
    private var tidied = false

    init {
        scope.launch { conditions.changes.collect { onWake() } }
    }

    /** Lightbox 停下時：前後幾張，近的先（第 2 級）；關掉時給空 */
    fun neighbors(shots: List<ShotRow>) {
        nearby = shots
        if (shots.isNotEmpty()) onWake()
    }

    override suspend fun next(): List<ShotRow>? {
        while (true) {
            if (conditions.powerSave() || !conditions.online()) return null
            val now = nowSec()
            val until = cooldown.until()
            if (until > now) {
                sleep((until - now) * 1000)
                continue
            }
            if (daily.today(dayOf(now)) >= HD_DAILY_VIDEO_LIMIT) {
                sleep((nextMidnight(now) - now) * 1000)
                continue
            }
            neighborBatch()?.let { return start(it) }
            if (!backfillDone()) return null
            val waited = now * 1000 - startedAtMs
            if (waited < HD_PREFETCH_START_DELAY_MS) {
                sleep(HD_PREFETCH_START_DELAY_MS - waited)
                continue
            }
            if (!tidied) {
                keeper.tidy()
                tidied = true
            }
            val video = prefetchVideo() ?: return null
            val shots = noneOf(library.shotsOfVideo(video))
            return if (shots.isEmpty()) null else start(shots)
        }
    }

    suspend fun status(): HdBackgroundStatus {
        val now = nowSec()
        val until = cooldown.until()
        return when {
            until > now -> HdBackgroundStatus.Paused(until)
            daily.today(dayOf(now)) >= HD_DAILY_VIDEO_LIMIT -> HdBackgroundStatus.DailyLimit
            else -> HdBackgroundStatus.Running
        }
    }

    override suspend fun report(shot: ShotRow, outcome: HdOutcome): Boolean {
        val video = shot.videoId
        // 斷網時的失敗是網路造成的，不算那支影片的（規格：沒網路不進冷卻）
        val offline = !conditions.online()
        if (offline && (outcome == HdOutcome.FAILED || outcome == HdOutcome.NO_PAGE)) return false
        val step = hdStep(outcome)
        if (step.cooldown) cooldown.stop(nowSec())
        if (step.toBack) {
            back.remove(video)
            back.add(video)
        }
        if (outcome == HdOutcome.WRITTEN || outcome == HdOutcome.RECORDED) back.remove(video)
        if (outcome == HdOutcome.WRITTEN && resetFor != video) {
            cooldown.reset()
            resetFor = video
        }
        // 斷網或省電：手上這張做完就停
        return !step.cooldown && !step.toBack && !offline && !conditions.powerSave()
    }

    /** 換影片或重挑排到後面的：先停一下、算今天一支（只剩一支壞影片時，一天最多重抓上限那麼多次） */
    private suspend fun start(shots: List<ShotRow>): List<ShotRow> {
        val video = shots.first().videoId
        if (video != lastVideo || video in back) {
            sleep(hdVideoGapMs(random()))
            daily.add(dayOf(nowSec()))
            if (video != lastVideo) {
                lastVideo = video
                resetFor = null
            }
        }
        return shots
    }

    /** 前後幾張裡狀態是「沒有」的，取最近那張的影片；排到後面的影片不挑（等預取輪到它） */
    private suspend fun neighborBatch(): List<ShotRow>? {
        val none = noneOf(nearby).filter { it.videoId !in back }
        val video = none.firstOrNull()?.videoId ?: return null
        return none.filter { it.videoId == video }
    }

    /** 剛入庫的（新的先）→ 照片牆上等截圖的 → 最新 1,000 張；排到後面的放最後 */
    private suspend fun prefetchVideo(): String? {
        val fresh = library.shotsCreatedSince(nowSec() - HD_FRESH_SEC)
        val wall = onWall()
        val newest = library.homeFeed(after = null, limit = HD_PREFETCH_LIMIT).items
        val rows = cache.thumbStates((fresh + wall + newest).map { it.id }.distinct()).associateBy { it.shotId }
        val none = { s: ShotRow -> HdState.of(rows[s.id]?.hdState) == HdState.NONE }
        val ordered = fresh.filter(none) + wall.filter { rows[it.id]?.state == "capture" && none(it) } + newest.filter(none)
        val videos = ordered.map { it.videoId }.distinct()
        return videos.firstOrNull { it !in back } ?: back.firstOrNull { it in videos }
    }

    /** 狀態是「沒有」（或還沒有列）的 */
    private suspend fun noneOf(shots: List<ShotRow>): List<ShotRow> {
        if (shots.isEmpty()) return shots
        val rows = cache.thumbStates(shots.map { it.id }).associateBy { it.shotId }
        return shots.filter { HdState.of(rows[it.id]?.hdState) == HdState.NONE }
    }

    private fun dayOf(sec: Long): String = Instant.ofEpochSecond(sec).atZone(zone).toLocalDate().toString()

    private fun nextMidnight(sec: Long): Long =
        Instant.ofEpochSecond(sec).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toEpochSecond()
}
