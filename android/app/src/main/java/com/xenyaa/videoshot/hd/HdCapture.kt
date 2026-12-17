package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.core.hd.HdPageDecision
import com.xenyaa.videoshot.core.hd.HdState
import com.xenyaa.videoshot.core.hd.hdPageDecision
import com.xenyaa.videoshot.core.hd.hdStateAfterCapture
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 截圖工作用一次播放器最多這麼久：載入、跳秒數各有 [HD_LOAD_TIMEOUT_MS]，再留時間切畫質與截圖 */
const val HD_JOB_TIMEOUT_MS: Long = 45_000L

/**
 * 截圖工作（規格第七節「截圖工作」）：用 [HdPlayerSlot] 那個藏起來的播放器，
 * 截 Lightbox 正在看的那張的 720p、換掉它的小圖，也替【截圖】截最高畫質的那一格。
 *
 * 排隊只有第 1 級：【截圖】先、照順序、滑走也不丟；正在看的那張只記最新一張。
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
) {
    private sealed interface Work {
        val shot: ShotRow

        data class View(override val shot: ShotRow) : Work

        class Screenshot(override val shot: ShotRow, val result: CompletableDeferred<ByteArray?>) : Work
    }

    private class Running(val work: Work) {
        lateinit var job: Job

        /** 已經截到那一格：之後換看別張也做完再換 */
        var grabbed = false
    }

    private val _written = MutableSharedFlow<Long>(extraBufferCapacity = 64)

    /** 寫好 720p 的照片編號 */
    val written: SharedFlow<Long> = _written

    private val screenshots = ArrayDeque<Work.Screenshot>()
    private var pendingView: ShotRow? = null
    private var running: Running? = null

    /** 上一個工作：被取消的還在收尾時，下一個要等它真的停了才碰播放器 */
    private var lastJob: Job? = null
    private var paused = false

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
        pump()
    }

    /** 【截圖】：最高畫質的那一格 JPEG；影片不能播或被擋回 null */
    suspend fun screenshot(shot: ShotRow): ByteArray? {
        val work = Work.Screenshot(shot, CompletableDeferred())
        screenshots.addLast(work)
        pump()
        return work.result.await()
    }

    /** 播放器頁面開著時暫停（同一時間只放一個 YouTube 播放器）：取消手上的，恢復時從頭做 */
    fun setPaused(paused: Boolean) {
        if (this.paused == paused) return
        this.paused = paused
        if (!paused) return pump()
        val r = running ?: return
        r.job.cancel()
        running = null
        when (val w = r.work) {
            is Work.Screenshot -> screenshots.addFirst(w)
            is Work.View -> if (pendingView == null) pendingView = w.shot
        }
    }

    private fun pump() {
        if (paused || running != null) return
        val work: Work = screenshots.removeFirstOrNull()
            ?: pendingView?.let { pendingView = null; Work.View(it) }
            ?: return
        val r = Running(work)
        val prev = lastJob
        running = r
        r.job = scope.launch {
            try {
                prev?.join()
                when (work) {
                    is Work.View -> captureView(work.shot, r)
                    is Work.Screenshot -> work.result.complete(captureFrame(work.shot))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 截不到就算了，不讓一張圖的意外拖垮整個工作
                if (work is Work.Screenshot) work.result.complete(null)
            } finally {
                if (running === r) {
                    running = null
                    pump()
                }
            }
        }
        lastJob = r.job
    }

    private suspend fun captureView(shot: ShotRow, r: Running) {
        val row = cache.thumbState(shot.id)
        val prev = HdState.of(row?.hdState)
        if (!prev.wantsCapture()) return
        val base = { row ?: newRow(shot) }
        val page = pageOf(shot.videoId)
        val meta = when (hdPageDecision(page.result, page.meta?.playableInEmbed)) {
            HdPageDecision.UNPLAYABLE -> return record(base(), HdState.UNPLAYABLE, row?.hdSeenAt)
            HdPageDecision.SKIP -> return record(base(), HdState.SKIP, row?.hdSeenAt)
            HdPageDecision.GIVE_UP -> return
            HdPageDecision.CAPTURE -> page.meta!!
        }
        val jpeg = usePlayer { p ->
            if (!p.ready(shot, meta.durationSec, embed = true)) return@usePlayer null
            p.limitTo720()
            p.grab()
        } ?: return
        r.grabbed = true
        val images = codec.process(jpeg, thumbs.ownFileOf(shot)?.takeIf { it.exists() }) ?: return
        val next = hdStateAfterCapture(prev, images.diff)
        if (next != HdState.OK) return record(base(), next, row?.hdSeenAt)
        if (!shotExists(shot.id)) return
        val bytes = thumbs.writeHd(shot.videoId, shot.id, images.hdWebp)
        thumbs.writeSmall(shot, images.smallWebp)
        // 小圖換成這次截的：原本「無法取回」「等截圖」的改成有圖，不然【刪除這些收藏】會把它刪掉
        if (row != null && row.state != "ok") {
            cache.putThumbStates(listOf(row.copy(state = "ok", attempts = 0, nextTryAt = 0L, lostReason = null)))
        }
        cache.setHd(base(), HdState.OK.db, nowSec(), bytes)
        if (prev == HdState.UNPLAYABLE) cache.hdUnplayableToNone(shot.videoId)
        _written.emit(shot.id)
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
    private suspend fun usePlayer(block: suspend (ClipPlayer) -> ByteArray?): ByteArray? =
        withTimeoutOrNull(HD_JOB_TIMEOUT_MS) { slot.use(block) } ?: run {
            loaded = null
            null
        }

    /** 不是「有」的狀態不留圖；照片在截圖途中被刪就不寫，免得留下一列沒有照片的狀態 */
    private suspend fun record(base: ThumbStateEntity, state: HdState, seenAt: Long?) {
        if (shotExists(base.shotId)) cache.setHd(base, state.db, seenAt, 0)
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
