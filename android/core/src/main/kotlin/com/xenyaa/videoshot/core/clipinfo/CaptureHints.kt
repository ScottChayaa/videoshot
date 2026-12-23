package com.xenyaa.videoshot.core.clipinfo

import com.xenyaa.videoshot.core.timeline.ClipDraft
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 輸出影片裡 [startMs] 到 [endMs]（毫秒）這一段的拍攝地點與拍攝日（`YYYY-MM-DD`）。 */
@Serializable
data class HintSpan(val startMs: Long, val endMs: Long, val place: String?, val eventDate: String)

/**
 * 給取圖精靈第三步預填的圖資（規格第十九節「完成後」第 4 點）：導出時選的標籤，
 * 與依輸出影片時間排列的地點、拍攝日區間（[spans]）。
 */
@Serializable
data class CaptureHints(val tags: List<String>, val spans: List<HintSpan>) {
    /** 輸出影片第 [atMs] 毫秒所在的區間；交界屬於後一段，超過結尾算最後一段，負數回 null。 */
    fun spanAt(atMs: Long): HintSpan? = spans.lastOrNull { it.startMs <= atMs }
}

/**
 * 由剪輯草稿算出預填圖資：時間軸一段一個區間，相鄰而地點與拍攝日（素材在 [zone] 的日曆日）都一樣的合併；
 * [tags] 去掉跟任一區間地點同名的（去頭尾空白、不分大小寫），其餘照原順序。
 *
 * @param placeBySource 素材 id 到拍攝地名；沒有或空白就是沒有地點
 */
fun captureHints(
    draft: ClipDraft,
    placeBySource: Map<Long, String?>,
    tags: List<String>,
    zone: ZoneId,
): CaptureHints {
    val sources = draft.sources.associateBy { it.id }
    val spans = mutableListOf<HintSpan>()
    var startMs = 0L
    for (segment in draft.timeline.segments) {
        val endMs = startMs + segment.lengthMs
        val place = placeBySource[segment.sourceId]?.trim()?.takeIf { it.isNotEmpty() }
        val takenAtMs = sources.getValue(segment.sourceId).takenAtMs
        val date = Instant.ofEpochMilli(takenAtMs).atZone(zone).toLocalDate().toString()
        val last = spans.lastOrNull()
        if (last != null && last.place == place && last.eventDate == date) {
            spans[spans.lastIndex] = last.copy(endMs = endMs)
        } else {
            spans += HintSpan(startMs, endMs, place, date)
        }
        startMs = endMs
    }
    val places = spans.mapNotNull { it.place?.lowercase() }.toSet()
    return CaptureHints(tags.filterNot { it.trim().lowercase() in places }, spans)
}

/** [CaptureHints] 與 JSON 互轉；解不出來（或沒有內容）回 null、不丟例外。 */
object CaptureHintsCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(h: CaptureHints): String = json.encodeToString(h)

    fun decode(text: String?): CaptureHints? = try {
        text?.let { json.decodeFromString<CaptureHints>(it) }
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }
}
