package com.xenyaa.videoshot.backfill

/**
 * 回填先補哪一支（規格第十一節步驟 3）。縮圖牆上等回填的格子出現時 [show]，換成縮圖或捲走時呼叫回傳的函式。
 *
 * 畫面的日期（[Seen.anchor]）取畫面上等回填格子裡最新的那天；格子都補好、離開畫面後仍記著，
 * 下一支才能接著從這一天往舊的補。
 */
class BackfillPriority {
    private val shownCount = mutableMapOf<String, Int>()
    private val shownDate = mutableMapOf<String, String>()
    private var lastAnchor: String? = null

    @Synchronized
    fun show(videoId: String, eventDate: String): () -> Unit {
        shownCount[videoId] = (shownCount[videoId] ?: 0) + 1
        shownDate[videoId] = maxOf(shownDate[videoId] ?: eventDate, eventDate)
        lastAnchor = shownDate.values.max()
        var released = false
        return {
            synchronized(this) {
                if (!released) {
                    released = true
                    val left = (shownCount[videoId] ?: 1) - 1
                    if (left > 0) {
                        shownCount[videoId] = left
                    } else {
                        shownCount.remove(videoId)
                        shownDate.remove(videoId)
                    }
                }
            }
        }
    }

    @Synchronized
    fun seen(): Seen = Seen(shownCount.keys.toSet(), lastAnchor)

    /** @param visible 畫面上有格子在等回填的影片；[anchor] 畫面的日期（`yyyy-MM-dd`），還沒看過縮圖牆時是 null */
    data class Seen(val visible: Set<String>, val anchor: String?)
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
