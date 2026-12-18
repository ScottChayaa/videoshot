package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.backfill.YoutubeCooldown
import com.xenyaa.videoshot.core.hd.HdOutcome
import com.xenyaa.videoshot.core.hd.HdPageDecision
import com.xenyaa.videoshot.core.hd.HdState
import com.xenyaa.videoshot.core.hd.hdPageDecision
import com.xenyaa.videoshot.core.hd.HD_SEARCH_OFFSETS
import com.xenyaa.videoshot.core.hd.HD_SIMILAR_MAX_DIFF
import com.xenyaa.videoshot.core.youtube.FetchResult
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.CacheRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.player.ClipPlayer
import com.xenyaa.videoshot.player.HD_LOAD_TIMEOUT_MS
import com.xenyaa.videoshot.player.seekAndHold
import com.xenyaa.videoshot.thumbs.HdThumbs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/** 截圖工作用一次播放器最多這麼久：載入、跳秒數各有 [HD_LOAD_TIMEOUT_MS]，再留時間切畫質與截圖 */
const val HD_JOB_TIMEOUT_MS: Long = 45_000L

/** 背景補圖（第 2、3 級）：截圖工作沒有第 1 級的事時來要下一批 */
interface HdBackgroundSource {
    /** 下一支影片要截的照片；要等（間隔、冷卻、條件）就在這裡等；沒事可做回 null，有事時 [HdCapture.wake] */
    suspend fun next(): List<ShotRow>?

    /** 一張的結果；[HdOutcome.NOT_WANTED]＝狀態已經不是「沒有」，沒開影片。回 false＝這批剩下的放下 */
    suspend fun report(shot: ShotRow, outcome: HdOutcome): Boolean
}

/**
 * 截圖工作（規格第七節「截圖工作」）：用 [HdPlayerSlot] 那個藏起來的播放器，
 * 截 Lightbox 正在看的那張的 720p、換掉它的小圖，也替【截圖】截最高畫質的那一格。
 *
 * 第 1 級：【截圖】先、照順序、滑走也不丟；正在看的那張只記最新一張。
 * 第 1 級沒事時跟 [background] 要第 2、3 級的下一批；第 1 級一進來就放下背景那批，不記狀態（重新挑時會再拿到）。
 * 只在主執行緒呼叫
 */
class HdCapture(
    private val scope: CoroutineScope,
    private val slot: HdPlayerSlot,
    private val watchPage: suspend (String) -> WatchPage,
    private val thumbs: HdThumbs,
    private val cache: CacheRepo,
    private val codec: HdCodec,
    private val shotExists: suspend (Long) -> Boolean,
    private val nowSec: () -> Long,
    private val background: HdBackgroundSource? = null,
    private val cooldown: YoutubeCooldown? = null,
    /** 開發測試版記每張找了幾格、選哪個偏移（logcat `VsHd`）；正式版不記 */
    private val log: (String) -> Unit = {},
) {
    private sealed interface Work {
        data class View(val shot: ShotRow) : Work

        class Screenshot(val shot: ShotRow, val result: CompletableDeferred<ByteArray?>) : Work

        data object Background : Work
    }

    private class Running(val work: Work) {
        lateinit var job: Job

        /** 已經截到那一格：之後換看別張也做完再換 */
        var grabbed = false
    }

    private val _written = MutableSharedFlow<Long>(extraBufferCapacity = 64)

    /** 寫好 720p 的照片編號 */
    val written: SharedFlow<Long> = _written

    private val _blocked = MutableSharedFlow<Long>(extraBufferCapacity = 8)

    /** 正在看的那張（第 1 級）被 YouTube 擋住的照片編號；背景的由 [HdBackgroundSource.report] 處理 */
    val blocked: SharedFlow<Long> = _blocked

    /** 被擋的提示這次開 app 跳過沒：跟程序同生命週期，關掉 Lightbox 再開也不重跳 */
    private var blockedNoticeTaken = false

    /** 這個程序第一次呼叫回 true，之後都回 false */
    fun takeBlockedNotice(): Boolean = !blockedNoticeTaken.also { blockedNoticeTaken = true }

    private val screenshots = ArrayDeque<Work.Screenshot>()
    private var pendingView: ShotRow? = null
    private var running: Running? = null

    /** 上一個工作：被取消的還在收尾時，下一個要等它真的停了才碰播放器 */
    private var lastJob: Job? = null
    /** 一開始是暫停：只有畫面在前景（`AppRoot` 解除）才有播放器；回填把程序單獨叫起來時不能截 */
    private var paused = true

    /** 背景上次回「沒事」：等 [wake] 才再要，不然會一直問 */
    private var backgroundIdle = false

    /** 叫醒的次數：背景在回答「沒事」的途中被叫醒，那個「沒事」已經過時 */
    private var wakes = 0

    /** 抓成功的 watch page，同一支影片不重抓；失敗的不記 */
    private val pages = mutableMapOf<String, WatchPage>()

    /** 播放器目前載著哪支影片；播放器被釋放重建後是另一個物件，對不上就重載 */
    private var loaded: Triple<ClipPlayer, String, Boolean>? = null

    /** Lightbox 停下來看的那張；null＝關掉了。換到別支影片時，還在載入的直接放下 */
    fun view(shot: ShotRow?) {
        val r = running
        val current = (r?.work as? Work.View)?.shot
        if (shot != null && current?.id == shot.id) {
            pendingView = null
            return
        }
        pendingView = shot
        // 同一支影片不必重載，已經截到的只差存檔：這兩種做完再換；別支影片還在載入就丟掉
        if (r != null && current != null && !r.grabbed && current.videoId != shot?.videoId) {
            r.job.cancel()
            running = null
        }
        if (shot != null) dropBackground()
        pump()
    }

    /** 背景有新的事（前後張變了、條件變了）：沒在做事就去要 */
    fun wake() {
        wakes++
        backgroundIdle = false
        pump()
    }

    /** 第 1 級進來：背景那批放下，同一支影片也一樣 */
    private fun dropBackground() {
        val r = running ?: return
        if (r.work !is Work.Background) return
        r.job.cancel()
        running = null
    }

    /** 【截圖】：最高畫質的那一格 JPEG；影片不能播或被擋回 null */
    suspend fun screenshot(shot: ShotRow): ByteArray? {
        val work = Work.Screenshot(shot, CompletableDeferred())
        screenshots.addLast(work)
        dropBackground()
        pump()
        return work.result.await()
    }

    /** 播放器頁面開著時暫停（同一時間只放一個 YouTube 播放器）：取消手上的，恢復時從頭做 */
    fun setPaused(paused: Boolean) {
        if (this.paused == paused) return
        this.paused = paused
        if (!paused) {
            // 回到前景、離開播放器頁：網路、前後張、剛入庫的照片可能都變了，重新跟背景要
            backgroundIdle = false
            return pump()
        }
        val r = running ?: return
        r.job.cancel()
        running = null
        when (val w = r.work) {
            is Work.Screenshot -> screenshots.addFirst(w)
            is Work.View -> if (pendingView == null) pendingView = w.shot
            Work.Background -> Unit
        }
    }

    private fun pump() {
        if (paused || running != null) return
        val work: Work = screenshots.removeFirstOrNull()
            ?: pendingView?.let { pendingView = null; Work.View(it) }
            ?: Work.Background.takeIf { background != null && !backgroundIdle }
            ?: return
        val r = Running(work)
        val prev = lastJob
        running = r
        r.job = scope.launch {
            try {
                prev?.join()
                when (work) {
                    is Work.View -> if (captureView(work.shot, r) == HdOutcome.BLOCKED) blockedView(work.shot)
                    is Work.Screenshot -> work.result.complete(captureFrame(work.shot))
                    Work.Background -> runBackground(r)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 截不到就算了，不讓一張圖的意外拖垮整個工作；背景出錯就等叫醒，不然會一直重來
                if (work is Work.Screenshot) work.result.complete(null)
                if (work is Work.Background) backgroundIdle = true
            } finally {
                if (running === r) {
                    running = null
                    pump()
                }
            }
        }
        lastJob = r.job
    }

    /** 看的那張被擋：沒在冷卻就開始冷卻（冷卻中再擋不加次數，不然連點幾張就停到隔天），再通知畫面 */
    private suspend fun blockedView(shot: ShotRow) {
        // 等設定檔時使用者換看別支影片會取消這個工作：冷卻還是要記下，不然晚一張才開始
        withContext(NonCancellable) {
            if (cooldown != null && cooldown.until() <= nowSec()) cooldown.stop(nowSec())
        }
        _blocked.emit(shot.id)
    }

    /** 跟背景要一批、逐張截；背景說停（被擋、抓不到、條件變了）這批剩下的就放下 */
    private suspend fun runBackground(r: Running) {
        val source = background ?: return
        val asked = wakes
        val shots = source.next()
        if (shots == null) {
            if (wakes == asked) backgroundIdle = true
            return
        }
        for (shot in shots) {
            val outcome = try {
                captureView(shot, r, onlyNone = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                HdOutcome.FAILED
            }
            if (!source.report(shot, outcome)) break
        }
    }

    /** [onlyNone]：背景只截「沒有」的（或還沒有列的）；第 1 級連「不像一次」「影片不能播」也再試 */
    private suspend fun captureView(shot: ShotRow, r: Running, onlyNone: Boolean = false): HdOutcome {
        val row = cache.thumbState(shot.id)
        val prev = HdState.of(row?.hdState)
        if (if (onlyNone) prev != HdState.NONE else !prev.wantsCapture()) return HdOutcome.NOT_WANTED
        val base = { row ?: newRow(shot) }
        val page = pageOf(shot.videoId)
        val meta = when (hdPageDecision(page.result, page.meta?.playableInEmbed)) {
            HdPageDecision.UNPLAYABLE -> {
                // 等截圖的照片（沒有逐段縮圖）只能靠截圖工作補小圖：影片不能播就是無法取回（規格第十一節）
                if (row?.state == "capture") cache.putThumbStates(listOf(row.copy(state = "lost", lostReason = "video_unavailable")))
                return record(base(), HdState.UNPLAYABLE, row?.hdSeenAt)
            }
            HdPageDecision.SKIP -> return record(base(), HdState.SKIP, row?.hdSeenAt)
            HdPageDecision.GIVE_UP -> return when (page.result) {
                FetchResult.RATE_LIMITED -> HdOutcome.BLOCKED
                FetchResult.FETCH_FAILED -> HdOutcome.NO_PAGE
                else -> HdOutcome.FAILED
            }
            HdPageDecision.CAPTURE -> page.meta!!
        }
        val own = thumbs.ownFileOf(shot)?.takeIf { it.exists() }
        // 放在 usePlayer 外面：整段逾時時還拿得到目前最像的那格
        var best: HdImages? = null
        var picked = 0.0
        var tries = 0
        val mark = TimeSource.Monotonic.markNow()
        usePlayer { p ->
            if (!p.ready(shot, meta.durationSec, embed = true)) return@usePlayer null
            p.limitTo720()
            for (off in HD_SEARCH_OFFSETS) {
                // 第一格沿用 ready() 已經跳好的位置；其他格超出影片頭尾的跳過，跳不過去就停在目前最像的
                if (off != 0.0) {
                    // 【截圖】或換看別張在等：不讓它們等搜尋做完，存目前最像的
                    if (screenshots.isNotEmpty() || pendingView != null) break
                    val t = shot.atSec + off
                    if (t < 0 || t > meta.durationSec) continue
                    p.seekAndHold(t, meta.durationSec) ?: break
                }
                val jpeg = p.grab() ?: continue
                r.grabbed = true
                tries++
                val img = codec.process(jpeg, own) ?: continue
                val bestDiff = best?.diff
                if (best == null || (img.diff != null && bestDiff != null && img.diff < bestDiff)) {
                    best = img
                    picked = off
                }
                if (img.diff == null || img.diff <= HD_SIMILAR_MAX_DIFF) break
            }
            best
        }
        val images = best ?: return HdOutcome.FAILED
        log("shot=${shot.id} at=${shot.atSec} picked=$picked diff=${images.diff} tries=$tries ms=${mark.elapsedNow().inWholeMilliseconds}")
        if (!shotExists(shot.id)) return HdOutcome.NOT_WANTED
        val bytes = thumbs.writeHd(shot.videoId, shot.id, images.hdWebp)
        thumbs.writeSmall(shot, images.smallWebp)
        // 小圖換成這次截的：原本「無法取回」「等截圖」的改成有圖，不然【刪除這些收藏】會把它刪掉
        if (row != null && row.state != "ok") {
            cache.putThumbStates(listOf(row.copy(state = "ok", attempts = 0, nextTryAt = 0L, lostReason = null)))
        }
        cache.setHd(base(), HdState.OK.db, nowSec(), bytes)
        if (prev == HdState.UNPLAYABLE) cache.hdUnplayableToNone(shot.videoId)
        _written.emit(shot.id)
        return HdOutcome.WRITTEN
    }

    private suspend fun captureFrame(shot: ShotRow): ByteArray? {
        val page = pageOf(shot.videoId)
        val embed = when (hdPageDecision(page.result, page.meta?.playableInEmbed)) {
            HdPageDecision.CAPTURE -> true
            HdPageDecision.SKIP -> false
            HdPageDecision.UNPLAYABLE, HdPageDecision.GIVE_UP -> return null
        }
        val durationSec = page.meta!!.durationSec
        return usePlayer { p -> if (p.ready(shot, durationSec, embed)) p.frame() else null }
    }

    /**
     * 用播放器做一件事，整段最多 [HD_JOB_TIMEOUT_MS]：WebView 被銷毀（離開 app、畫面重建）後
     * JavaScript 不再回應，不設上限的話這個工作跟後面排隊的全部卡住。逾時就當截不到，下次重載
     */
    private suspend fun <T> usePlayer(block: suspend (ClipPlayer) -> T?): T? =
        withTimeoutOrNull(HD_JOB_TIMEOUT_MS) { slot.use(block) } ?: run {
            loaded = null
            null
        }

    /** 不是「有」的狀態不留圖；照片在截圖途中被刪就不寫，免得留下一列沒有照片的狀態 */
    private suspend fun record(base: ThumbStateEntity, state: HdState, seenAt: Long?): HdOutcome {
        if (!shotExists(base.shotId)) return HdOutcome.NOT_WANTED
        cache.setHd(base, state.db, seenAt, 0)
        return HdOutcome.RECORDED
    }

    /** 還沒有列時照回填的寫法補一列：自己的小圖在就是有圖，不在才是待補 */
    private fun newRow(shot: ShotRow): ThumbStateEntity =
        if (thumbs.ownFileOf(shot)?.exists() == true) {
            ThumbStateEntity(shot.id, shot.videoId, shot.sbLevel, shot.frameIndex, "ok", 0, 0, null)
        } else {
            ThumbStateEntity(shot.id, shot.videoId, shot.sbLevel, shot.frameIndex, "missing", 0, nowSec(), null)
        }

    private suspend fun pageOf(videoId: String): WatchPage =
        pages[videoId] ?: watchPage(videoId).also { if (it.meta != null) pages[videoId] = it }

    /** 換影片才載入，然後跳到那一秒停住；載不起來或逾時回 false */
    private suspend fun ClipPlayer.ready(shot: ShotRow, durationSec: Int, embed: Boolean): Boolean {
        val want = Triple(this, shot.videoId, embed)
        if (loaded != want) {
            loaded = null
            withTimeoutOrNull(HD_LOAD_TIMEOUT_MS) { load(shot.videoId, embed) } ?: return false
            loaded = want
        }
        return seekAndHold(shot.atSec, durationSec) != null
    }
}
