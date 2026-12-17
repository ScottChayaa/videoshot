package com.xenyaa.videoshot.backfill

import com.xenyaa.videoshot.data.repo.model.ShotRow

/**
 * 回填先補哪一支（規格第十一節步驟 3）。縮圖牆上等回填的格子出現時 [show]，換成縮圖或捲走時呼叫回傳的函式。
 *
 * 畫面的日期（[Seen.anchor]）取畫面上等回填格子裡最新的那天；格子都補好、離開畫面後仍記著，
 * 下一支才能接著從這一天往舊的補。
 */
class BackfillPriority(
    /** 某支影片從「畫面上沒有它在等的格子」變成「有」：回填可能停著（補完、或補到上限），叫醒它 */
    private val onNewVideo: (videoId: String) -> Unit = {},
) {
    /** 畫面上在等回填的照片，同一張可能同時有兩格（照片牆與大圖） */
    private val shown = mutableMapOf<Long, Pair<ShotRow, Int>>()
    private var lastAnchor: String? = null

    @Synchronized
    fun show(shot: ShotRow): () -> Unit {
        val isNewVideo = shown.values.none { it.first.videoId == shot.videoId }
        shown[shot.id] = shot to (shown[shot.id]?.second ?: 0) + 1
        lastAnchor = shown.values.maxOf { it.first.eventDate }
        if (isNewVideo) onNewVideo(shot.videoId)
        var released = false
        return {
            synchronized(this) {
                if (!released) {
                    released = true
                    val left = (shown[shot.id]?.second ?: 1) - 1
                    if (left > 0) shown[shot.id] = shot to left else shown.remove(shot.id)
                }
            }
        }
    }

    @Synchronized
    fun seen(): Seen {
        val shots = shown.values.map { it.first }
        return Seen(shots.map { it.videoId }.toSet(), lastAnchor, shots)
    }

    /**
     * @param visible 畫面上有格子在等回填的影片；[anchor] 畫面的日期（`yyyy-MM-dd`），還沒看過縮圖牆時是 null
     * @param shots 畫面上在等回填的照片：不在最新那一千張裡也要補
     */
    data class Seen(val visible: Set<String>, val anchor: String?, val shots: List<ShotRow> = emptyList())
}

/**
 * 從 [remaining] 挑下一支要補的影片：
 * 1. 畫面上在等的，最新的先（畫面由上往下是新到舊）
 * 2. 不比畫面日期新的，由新到舊
 * 3. 比畫面日期新的，由舊到新（離畫面近的先）
 *
 * 沒看過縮圖牆（app 關著）時從最新的往舊的補。日期相同時照影片 ID，順序才固定。
 */
internal fun pickNextVideo(
    remaining: Collection<String>,
    dateOf: Map<String, String>,
    seen: BackfillPriority.Seen,
): String {
    val newestFirst = compareByDescending<String> { dateOf[it] ?: "" }.thenBy { it }
    remaining.filter { it in seen.visible }.minWithOrNull(newestFirst)?.let { return it }
    val anchor = seen.anchor ?: return remaining.minWith(newestFirst)
    remaining.filter { (dateOf[it] ?: "") <= anchor }.minWithOrNull(newestFirst)?.let { return it }
    return remaining.minWith(compareBy<String> { dateOf[it] ?: "" }.thenBy { it })
}
