package com.xenyaa.videoshot.core.clipinfo

import com.xenyaa.videoshot.core.timeline.ClipDraft
import com.xenyaa.videoshot.core.timeline.ClipOrientation
import com.xenyaa.videoshot.core.timeline.ClipSource
import com.xenyaa.videoshot.core.timeline.EditHistory
import com.xenyaa.videoshot.core.timeline.Segment
import com.xenyaa.videoshot.core.timeline.SourceKind
import com.xenyaa.videoshot.core.timeline.Timeline
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureHintsTest {

    private val zone = ZoneId.of("Asia/Taipei")

    private fun source(id: Long, kind: SourceKind, hour: Int = 10, day: Int = 20) = ClipSource(
        id = id,
        uri = "content://$id",
        kind = kind,
        takenAtMs = LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli(),
        durationMs = if (kind == SourceKind.VIDEO) 10_000 else null,
        width = 1920,
        height = 1080,
        rotation = 0,
    )

    /** 三段：照片 0～3000、影片 1000～6000、照片 0～3000 */
    private fun draft(video: ClipSource = source(2, SourceKind.VIDEO)) = ClipDraft(
        ClipOrientation.LANDSCAPE,
        listOf(source(1, SourceKind.PHOTO), video),
        EditHistory(Timeline(listOf(Segment(1, 0, 3000), Segment(2, 1000, 6000), Segment(1, 0, 3000)))),
    )

    private val twoPlaces = mapOf<Long, String?>(1L to "礁溪", 2L to "羅東")

    private fun hints(
        places: Map<Long, String?> = twoPlaces,
        tags: List<String> = emptyList(),
        draft: ClipDraft = draft(),
    ) = captureHints(draft, places, tags, zone)

    @Test
    fun 同地同日的段落合併() {
        val result = hints(places = mapOf(1L to "礁溪", 2L to "礁溪"))
        assertEquals(listOf(HintSpan(0, 11000, "礁溪", "2026-12-20")), result.spans)
    }

    @Test
    fun 不同地點分開() {
        assertEquals(
            listOf(
                HintSpan(0, 3000, "礁溪", "2026-12-20"),
                HintSpan(3000, 8000, "羅東", "2026-12-20"),
                HintSpan(8000, 11000, "礁溪", "2026-12-20"),
            ),
            hints().spans,
        )
    }

    @Test
    fun 不同拍攝日分開() {
        // 台北時間 12/21 凌晨 1 點，UTC 還是 12/20：日期要照傳入的時區
        val result = hints(
            places = mapOf(1L to "礁溪", 2L to "礁溪"),
            draft = draft(video = source(2, SourceKind.VIDEO, hour = 1, day = 21)),
        )
        assertEquals(listOf("2026-12-20", "2026-12-21", "2026-12-20"), result.spans.map { it.eventDate })
    }

    @Test
    fun 沒有地點的段落() {
        val result = hints(places = mapOf(1L to "礁溪"))
        assertEquals(listOf("礁溪", null, "礁溪"), result.spans.map { it.place })
    }

    @Test
    fun 標籤去掉地點同名() {
        assertEquals(listOf("溫泉"), hints(tags = listOf("礁溪", "溫泉")).tags)
    }

    @Test
    fun 標籤比對不分大小寫與頭尾空白且保持原順序() {
        val result = hints(
            places = mapOf(1L to "Jiaoxi", 2L to "羅東"),
            tags = listOf("溫泉", " jiaoxi ", "旅行", "羅東 ", "DJI"),
        )
        assertEquals(listOf("溫泉", "旅行", "DJI"), result.tags)
    }

    @Test
    fun spanAt() {
        val result = hints()
        assertEquals("礁溪", result.spanAt(2999)?.place)
        assertEquals("羅東", result.spanAt(3000)?.place)
        assertEquals(result.spans.last(), result.spanAt(11000))
        assertNull(result.spanAt(-1))
    }

    @Test
    fun 編碼來回不變() {
        val result = hints(places = mapOf(1L to "礁溪"), tags = listOf("溫泉"))
        assertEquals(result, CaptureHintsCodec.decode(CaptureHintsCodec.encode(result)))
    }

    @Test
    fun 壞掉的字串回null() {
        assertNull(CaptureHintsCodec.decode("{ 這不是 json"))
        assertNull(CaptureHintsCodec.decode(""))
        assertNull(CaptureHintsCodec.decode("{}"))
        assertNull(CaptureHintsCodec.decode(null))
    }
}
