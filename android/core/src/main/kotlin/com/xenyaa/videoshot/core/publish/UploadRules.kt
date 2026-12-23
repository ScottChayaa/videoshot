package com.xenyaa.videoshot.core.publish

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId

/** 上傳分段大小：8 MiB（YouTube 要求 256 KiB 的倍數）。 */
const val UPLOAD_CHUNK_BYTES = 8L * 1024 * 1024

/** 上傳時斷網，在工作裡最多等網路回來的時間：10 分鐘。 */
const val NETWORK_WAIT_MS = 600_000L

private const val TITLE_MAX_CODE_POINTS = 100
private const val TITLE_FALLBACK = "videoshot"
private const val DESCRIPTION_MAX_BYTES = 5000
private const val TAGS_MAX_CHARS = 500

/** 說明裡已經寫好的 hashtag，字元範圍同 [hashtagOf]。 */
private val HASHTAG_REGEX = Regex("#[\\p{L}\\p{Nd}_]+")

/**
 * 轉成 YouTube 收得下的標題：`<`、`>` 換成全形（YouTube 不收角括號），去頭尾空白，
 * 超過 100 個字（code point，表情符號不切半）截斷，空的用「videoshot」。
 */
fun youtubeTitle(title: String): String {
    val cleaned = cleanText(title)
    if (cleaned.isEmpty()) return TITLE_FALLBACK
    if (cleaned.codePointCount(0, cleaned.length) <= TITLE_MAX_CODE_POINTS) return cleaned
    val end = cleaned.offsetByCodePoints(0, TITLE_MAX_CODE_POINTS)
    // 截斷後尾端可能剛好是空白，再去一次
    return cleaned.substring(0, end).trimEnd().ifEmpty { TITLE_FALLBACK }
}

/** `<`、`>` 換成全形（YouTube 不收角括號），去頭尾空白。 */
private fun cleanText(text: String): String = text.replace('<', '＜').replace('>', '＞').trim()

/** 標籤轉成 `#名稱`：只留字母、數字與 `_`（hashtag 不能有空白與標點），什麼都不剩回 null。 */
fun hashtagOf(tag: String): String? {
    val name = StringBuilder()
    tag.codePoints()
        .filter { Character.isLetterOrDigit(it) || it == '_'.code }
        .forEach { name.appendCodePoint(it) }
    return if (name.isEmpty()) null else "#$name"
}

/**
 * 轉成 YouTube 收得下的說明：本文清洗後空一行附上 [tags] 的 hashtag（本文已有的不重複、不分大小寫），
 * 超過 5,000 位元組（UTF-8）從本文尾端截（code point 不切半），標籤那行保留。
 */
fun youtubeDescription(body: String, tags: List<String>): String {
    val cleaned = cleanText(body)
    val written = HASHTAG_REGEX.findAll(cleaned).map { it.value.lowercase() }.toSet()
    val hashtags = tags.mapNotNull(::hashtagOf).distinctBy { it.lowercase() }.filterNot { it.lowercase() in written }.joinToString(" ")
    val reserved = if (hashtags.isEmpty()) 0 else hashtags.utf8Size() + 2 // 2 = 空一行的兩個換行
    val head = cleaned.takeUtf8Bytes(DESCRIPTION_MAX_BYTES - reserved).trimEnd()
    return listOf(head, hashtags).filter { it.isNotEmpty() }.joinToString("\n\n")
}

private fun String.utf8Size(): Int = toByteArray(Charsets.UTF_8).size

/** 取開頭最多 [maxBytes] 位元組（UTF-8），不切半個 code point。 */
private fun String.takeUtf8Bytes(maxBytes: Int): String {
    var end = 0
    var bytes = 0
    while (end < length) {
        val next = end + Character.charCount(codePointAt(end))
        bytes += substring(end, next).utf8Size()
        if (bytes > maxBytes) break
        end = next
    }
    return substring(0, end)
}

/**
 * 轉成 `snippet.tags`：去角括號、逗號（半形、全形）換成空白（YouTube 遇到逗號會整支拒收）、去頭尾空白、丟掉空的、不分大小寫去重；
 * 加總超過 500 字元（標籤之間的逗號算 1、有空格的標籤多算 2）後面的不送。
 */
fun youtubeTags(tags: List<String>): List<String> {
    var total = -1 // 第一個標籤前面沒有逗號
    return tags.map { it.replace("<", "").replace(">", "").replace(',', ' ').replace('，', ' ').trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .takeWhile {
            val quotes = if (' ' in it) 2 else 0
            total += it.codePointCount(0, it.length) + quotes + 1
            total <= TAGS_MAX_CHARS
        }
}

enum class UploadErrorKind { AUTH, NO_CHANNEL, QUOTA, CHANNEL_LIMIT, SESSION_GONE, TRANSIENT, FATAL }

/**
 * 先看 body 的 `error.errors[0].reason`（不論狀態碼），沒對到再看狀態碼。body 不是 JSON 不丟例外。
 */
fun classifyUploadError(httpCode: Int, body: String?): UploadErrorKind {
    when (firstReason(body)) {
        "youtubeSignupRequired" -> return UploadErrorKind.NO_CHANNEL
        "quotaExceeded", "dailyLimitExceeded" -> return UploadErrorKind.QUOTA
        "uploadLimitExceeded" -> return UploadErrorKind.CHANNEL_LIMIT
    }
    return when (httpCode) {
        401 -> UploadErrorKind.AUTH
        404, 410 -> UploadErrorKind.SESSION_GONE
        408, 429, in 500..599 -> UploadErrorKind.TRANSIENT
        else -> UploadErrorKind.FATAL
    }
}

private fun firstReason(body: String?): String? {
    if (body.isNullOrBlank()) return null
    return runCatching {
        val error = (Json.parseToJsonElement(body) as? JsonObject)?.get("error") as? JsonObject
        val first = (error?.get("errors") as? JsonArray)?.firstOrNull() as? JsonObject
        (first?.get("reason") as? JsonPrimitive)?.content
    }.getOrNull()
}

/**
 * 等 YouTube 產生 storyboard 的輪詢間隔：前 5 分鐘每 30 秒、之後每 2 分鐘、滿 60 分鐘回 null（逾時）。
 */
fun storyboardPollDelayMs(elapsedMs: Long): Long? = when {
    elapsedMs < 300_000L -> 30_000L
    elapsedMs < 3_600_000L -> 120_000L
    else -> null
}

/** YouTube Data API 的每日額度在美國太平洋時間午夜重置（頻道的每日上限也是隔天恢復）。 */
private val QUOTA_RESET_ZONE: ZoneId = ZoneId.of("America/Los_Angeles")

/** 重置後多等一下再接著傳，免得剛好卡在重置前一刻又撞上限：5 分鐘。 */
private const val QUOTA_RESET_GRACE_MS = 300_000L

/**
 * 撞到每日上傳上限後，什麼時候可以接著傳：[nowMs] 之後的下一個美國太平洋時間午夜，再加 5 分鐘。
 * 剛好是午夜或剛過午夜時是隔天的午夜（今天的額度剛重置又用完了）；夏令時間切換那天照當地日曆算。
 */
fun nextQuotaResetMs(nowMs: Long): Long {
    val today = Instant.ofEpochMilli(nowMs).atZone(QUOTA_RESET_ZONE).toLocalDate()
    return today.plusDays(1).atStartOfDay(QUOTA_RESET_ZONE).toInstant().toEpochMilli() + QUOTA_RESET_GRACE_MS
}
