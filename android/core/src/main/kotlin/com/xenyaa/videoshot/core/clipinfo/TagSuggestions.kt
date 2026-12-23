package com.xenyaa.videoshot.core.clipinfo

import com.xenyaa.videoshot.core.timeline.ClipOrientation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 一段素材的資訊；[place] 是 [pickPlaceName] 取好的地名。 */
data class SourceFacts(
    val sourceId: Long,
    val takenAtMs: Long,
    val relativePath: String?,
    val displayName: String?,
    val place: String?,
)

enum class SuggestionKind { PLACE, TAG }

data class TagSuggestion(val name: String, val kind: SuggestionKind)

private const val MAX_SUGGESTIONS = 20

private val GENERIC_FOLDERS =
    listOf("DCIM", "Camera", "Pictures", "Movies", "Screenshots", "ScreenRecorder", "Download", "Gallery", "owner")

private val SCREENSHOT_APPS = mapOf(
    "com.instagram.android" to "Instagram",
    "com.android.chrome" to "Chrome",
    "com.tencent.mm" to "微信",
    "com.google.android.apps.maps" to "Google 地圖",
    "tv.danmaku.bili" to "嗶哩嗶哩",
    "jp.naver.line.android" to "LINE",
    "com.google.android.youtube" to "YouTube",
    "com.autonavi.minimap" to "高德地圖",
    "com.facebook.katana" to "Facebook",
    "cn.futu.trader" to "富途牛牛",
    "org.mozilla.firefox" to "Firefox",
    "com.taobao.taobao" to "淘寶",
    "com.instagram.barcelona" to "Threads",
    "ctrip.android.view" to "攜程",
)

/**
 * 從素材資訊建議標籤（[facts] 依時間軸順序）。順序：地點、相簿、截圖（含 app 名稱）、節日、季節、年份、旅行、Shorts；
 * 跟圖庫的標籤（地點類比對 [knownPlaces]）同名或對到別名時用圖庫的寫法，不分大小寫去重，最多 20 個。
 * 輸出一律是 1080p SDR，所以不建議 4K、杜比視界這類素材規格。
 */
fun suggestTags(
    facts: List<SourceFacts>,
    orientation: ClipOrientation,
    knownTags: List<KnownName>,
    knownPlaces: List<KnownName>,
    zone: ZoneId,
): List<TagSuggestion> {
    val dates = facts.map { Instant.ofEpochMilli(it.takenAtMs).atZone(zone).toLocalDate() }
    val places = facts.mapNotNull { fact -> fact.place?.trim()?.takeIf { it.isNotEmpty() } }
        .map { knownPlaces.libraryName(it) ?: it }
        .distinctBy { it.lowercase() }
    val isTrip = dates.distinct().size >= 2 && places.size >= 2

    val tags = buildList {
        addAll(facts.mapNotNull { albumName(it.relativePath) })
        addAll(screenshotNames(facts))
        addAll(dates.mapNotNull(::holidayName))
        addAll(dates.map(::seasonName))
        addAll(dates.map { it.year.toString() })
        if (isTrip) add("旅行")
        if (orientation == ClipOrientation.PORTRAIT) add("Shorts")
    }

    val suggestions = places.map { TagSuggestion(it, SuggestionKind.PLACE) } +
        tags.map { TagSuggestion(knownTags.libraryName(it) ?: it, SuggestionKind.TAG) }
    return suggestions.distinctBy { it.name.lowercase() }.take(MAX_SUGGESTIONS)
}

private fun folderOf(relativePath: String?): String =
    relativePath.orEmpty().trimEnd('/').substringAfterLast('/').trim()

/** 素材所在資料夾的最後一層；通用資料夾、沒有任何文字的、其他 app 自己的檔案回 null。 */
private fun albumName(relativePath: String?): String? {
    if (relativePath.orEmpty().startsWith("Android/media/", ignoreCase = true)) return null
    val folder = folderOf(relativePath)
    return when {
        folder.none { it.isLetter() } -> null
        GENERIC_FOLDERS.any { it.equals(folder, ignoreCase = true) } -> null
        folder.startsWith("DJI", ignoreCase = true) -> "DJI"
        else -> folder
    }
}

/** 有截圖就是「截圖」，再加上檔名最後一段套件名對得到的 app 名稱。 */
private fun screenshotNames(facts: List<SourceFacts>): List<String> {
    val screenshots = facts.filter {
        it.displayName.orEmpty().startsWith("Screenshot", ignoreCase = true) ||
            folderOf(it.relativePath).equals("Screenshots", ignoreCase = true)
    }
    if (screenshots.isEmpty()) return emptyList()
    val apps = screenshots.mapNotNull {
        SCREENSHOT_APPS[it.displayName.orEmpty().substringBeforeLast('.').substringAfterLast('_')]
    }
    return listOf("截圖") + apps
}

private fun holidayName(date: LocalDate): String? = when (date.monthValue to date.dayOfMonth) {
    12 to 24, 12 to 25 -> "聖誕節"
    12 to 31, 1 to 1 -> "跨年"
    2 to 14 -> "情人節"
    10 to 31 -> "萬聖節"
    else -> null
}

private fun seasonName(date: LocalDate): String = when (date.monthValue) {
    in 3..5 -> "春天"
    in 6..8 -> "夏天"
    in 9..11 -> "秋天"
    else -> "冬天"
}
