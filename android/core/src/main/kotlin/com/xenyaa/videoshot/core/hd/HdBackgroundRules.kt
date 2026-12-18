package com.xenyaa.videoshot.core.hd

/** 背景補圖每天最多換幾支影片（規格第七節「720p 大圖」） */
const val HD_DAILY_VIDEO_LIMIT = 100

/** Lightbox 正在看的那張前後各幾張 */
const val HD_NEIGHBORS = 2

/** 背景預取只補最新的幾張；容量超過上限時這幾張也不刪 */
const val HD_PREFETCH_LIMIT = 1_000

/** app 開起來後等多久才開始背景預取 */
const val HD_PREFETCH_START_DELAY_MS = 10_000L

/** 720p 大圖的容量上限 */
const val HD_CACHE_LIMIT_BYTES = 2L * 1024 * 1024 * 1024

/** 新加的照片在這段時間內排在背景預取最前面 */
const val HD_FRESH_SEC = 86_400L

/** 換下一支影片前等多久：5～10 秒，`random` 是 0～1 */
fun hdVideoGapMs(random: Double): Long = 5_000L + (random.coerceIn(0.0, 1.0) * 5_000).toLong()

/** 某一天換過幾支影片 */
data class HdDaily(val day: String, val count: Int)

/** 今天換過幾支影片；記的是別天就是 0 */
fun HdDaily?.countOn(today: String): Int = if (this != null && day == today) count else 0

/** 背景補一張照片的結果 */
enum class HdOutcome {
    /** 存到 720p */
    WRITTEN,

    /** 沒存到但記下了原因（影片不能播、不能嵌入） */
    RECORDED,

    /** 不用補了（已經有、或照片不在了） */
    NOT_WANTED,

    /** 有網路但拿不到 watch page */
    NO_PAGE,

    /** YouTube 限制連線 */
    BLOCKED,

    /** 分不出原因 */
    FAILED,
}

/** 結果之後要不要停下來冷卻、那支影片要不要排到後面 */
data class HdStep(val cooldown: Boolean, val toBack: Boolean)

fun hdStep(outcome: HdOutcome): HdStep = when (outcome) {
    HdOutcome.WRITTEN, HdOutcome.RECORDED, HdOutcome.NOT_WANTED -> HdStep(cooldown = false, toBack = false)
    HdOutcome.NO_PAGE -> HdStep(cooldown = false, toBack = true)
    HdOutcome.BLOCKED -> HdStep(cooldown = true, toBack = false)
    HdOutcome.FAILED -> HdStep(cooldown = true, toBack = true)
}

/** 一張已存的 720p：`seenAt` 是最後一次在 Lightbox 看到的時間，沒看過是 null */
data class HdCacheRow(val shotId: Long, val videoId: String, val seenAt: Long?, val bytes: Long)

/**
 * 超過容量上限時要刪哪幾張：不在 `keep` 裡的，從最久沒看過的刪起（沒看過的最先），
 * 刪到剩下的不超過上限、或只剩 `keep` 為止
 */
fun hdEvictions(rows: List<HdCacheRow>, keep: Set<Long>, limitBytes: Long): List<HdCacheRow> {
    var total = rows.sumOf { it.bytes }
    if (total <= limitBytes) return emptyList()
    val out = mutableListOf<HdCacheRow>()
    for (r in rows.filter { it.shotId !in keep }.sortedWith(compareBy(nullsFirst()) { r: HdCacheRow -> r.seenAt }.thenBy { it.shotId })) {
        if (total <= limitBytes) break
        out += r
        total -= r.bytes
    }
    return out
}
