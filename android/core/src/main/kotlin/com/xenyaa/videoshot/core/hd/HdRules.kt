package com.xenyaa.videoshot.core.hd

import com.xenyaa.videoshot.core.youtube.FetchResult

/** 短邊不超過 720 的畫質，由高到低（YouTube 的畫質名稱以短邊命名，直式影片也一樣） */
private val HD_QUALITY_ORDER = listOf("hd720", "large", "medium", "small", "tiny")

/**
 * 720p 大圖要固定的畫質：這支影片有的畫質裡，短邊不超過 720 的最高一級（規格第七節「截圖工作」）；
 * 影片最高只有 480p 就是 480p。一個都對不上回 null，交給 YouTube 自己挑
 */
fun pickHdQuality(available: List<String>): String? = HD_QUALITY_ORDER.firstOrNull { it in available }

/** 每張照片的 720p 狀態（`thumb_state.hd_state`，規格第七節「每張照片的 720p 狀態」） */
enum class HdState(val db: String) {
    /** 還沒截過，或檔案被系統清掉 */
    NONE("none"),

    /** 720p 檔案在 */
    OK("ok"),

    /** 截到了但跟當初挑的那張不像，再給一次機會 */
    UNLIKE_ONCE("unlike_once"),

    /** 不像兩次，或影片不能嵌入：不截 */
    SKIP("skip"),

    /** 被刪、私人、年齡限制 */
    UNPLAYABLE("unplayable"),
    ;

    /** 點開時要不要交給截圖工作 */
    fun wantsCapture(): Boolean = this == NONE || this == UNLIKE_ONCE || this == UNPLAYABLE

    companion object {
        /** 認不得的值（例如之後的版本多了狀態又降版）當成「沒有」：頂多多截一次 */
        fun of(db: String?): HdState = entries.firstOrNull { it.db == db } ?: NONE
    }
}

/** 抓完 watch page 之後怎麼做 */
enum class HdPageDecision {
    /** 開播放器截 */
    CAPTURE,

    /** 記成「影片不能播」 */
    UNPLAYABLE,

    /** 不能嵌入：記成「不截」（只能用 m.youtube.com 播，最高 360p，比小圖清楚不了多少） */
    SKIP,

    /** 被擋、解析失敗、抓不到：什麼都不記，這次就不截 */
    GIVE_UP,
}

/**
 * watch page 的結果決定要不要開播放器（規格第七節「截圖工作」：被擋、不能播、不能嵌入在開播放器之前就知道）。
 * [playableInEmbed] 只有 OK 與 NO_STORYBOARD 才有值
 */
fun hdPageDecision(result: FetchResult, playableInEmbed: Boolean?): HdPageDecision = when (result) {
    FetchResult.VIDEO_UNAVAILABLE -> HdPageDecision.UNPLAYABLE
    FetchResult.OK, FetchResult.NO_STORYBOARD -> when (playableInEmbed) {
        true -> HdPageDecision.CAPTURE
        false -> HdPageDecision.SKIP
        null -> HdPageDecision.GIVE_UP
    }
    FetchResult.RATE_LIMITED, FetchResult.PARSE_FAILED, FetchResult.FETCH_FAILED -> HdPageDecision.GIVE_UP
}

/**
 * 小圖與截到的 720p 平均差多少以內算「像」（0～255）。2026-12-15 實測三支橫式影片：同一格約 8，差 1 秒就 15～70
 */
const val HD_SIMILAR_MAX_DIFF: Double = 12.0

/**
 * 截到之後的狀態。[diff] 是跟當初挑的那張小圖比的差；小圖是頂著用的（沒有自己的小圖）就不比，給 null，直接算「有」。
 * 不像給第二次機會：第一次記「不像一次」，再不像就「不截」
 */
fun hdStateAfterCapture(prev: HdState, diff: Double?): HdState = when {
    diff == null || diff <= HD_SIMILAR_MAX_DIFF -> HdState.OK
    prev == HdState.UNLIKE_ONCE -> HdState.SKIP
    else -> HdState.UNLIKE_ONCE
}

/** 兩張一樣大的灰階圖（0～255）逐點的平均絕對差 */
fun meanAbsDiff(a: IntArray, b: IntArray): Double {
    require(a.size == b.size && a.isNotEmpty()) { "兩張灰階圖要一樣大：${a.size} vs ${b.size}" }
    var sum = 0L
    for (i in a.indices) sum += kotlin.math.abs(a[i] - b[i])
    return sum.toDouble() / a.size
}

/**
 * 灰階圖用區塊平均縮小：每個目標點取它蓋到的來源點平均。
 * 不用 Android 的雙線性縮：一次縮 7 倍只取附近四個點，雜訊會把同一格算成「不像」
 * （2026-12-17 實機：直式影片同一格直接縮 13.1、區塊平均 9.9；橫式 6.9～9.4 降到 5.2～6.2）
 */
fun shrinkGray(gray: IntArray, width: Int, height: Int, toWidth: Int, toHeight: Int): IntArray {
    require(gray.size == width * height && toWidth in 1..width && toHeight in 1..height)
    val out = IntArray(toWidth * toHeight)
    for (j in 0 until toHeight) {
        val y0 = j * height / toHeight
        val y1 = maxOf(y0 + 1, (j + 1) * height / toHeight)
        for (i in 0 until toWidth) {
            val x0 = i * width / toWidth
            val x1 = maxOf(x0 + 1, (i + 1) * width / toWidth)
            var sum = 0L
            for (y in y0 until y1) for (x in x0 until x1) sum += gray[y * width + x]
            out[j * toWidth + i] = (sum / ((y1 - y0) * (x1 - x0))).toInt()
        }
    }
    return out
}
