package com.xenyaa.videoshot.core.clipinfo

import com.xenyaa.videoshot.core.timeline.ClipOrientation
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagSuggestionsTest {

    private val zone = ZoneId.of("Asia/Taipei")

    private fun fact(path: String? = null, name: String? = null, date: String = "2026-04-10", place: String? = null) =
        SourceFacts(
            sourceId = 1,
            takenAtMs = LocalDate.parse(date).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            relativePath = path,
            displayName = name,
            place = place,
        )

    private fun suggest(
        vararg facts: SourceFacts,
        orientation: ClipOrientation = ClipOrientation.LANDSCAPE,
        knownTags: List<KnownName> = emptyList(),
        knownPlaces: List<KnownName> = emptyList(),
    ) = suggestTags(facts.toList(), orientation, knownTags, knownPlaces, zone)

    private fun names(vararg facts: SourceFacts) = suggest(*facts).map { it.name }

    @Test
    fun 相簿名稱() {
        val result = suggest(fact("Pictures/Gallery/owner/重訓/"))

        assertTrue(TagSuggestion("重訓", SuggestionKind.TAG) in result)
    }

    @Test
    fun 通用資料夾不建議() {
        val result = names(fact("DCIM/Camera/"))

        assertFalse("Camera" in result)
        assertFalse("DCIM" in result)
    }

    @Test
    fun DJI資料夾() {
        val result = names(fact("DCIM/DJI Album/"))

        assertTrue("DJI" in result)
        assertFalse("DJI Album" in result)
    }

    @Test
    fun 日期資料夾與AndroidMedia跳過() {
        // 只剩季節與年份，沒有相簿建議
        assertEquals(listOf("春天", "2026"), names(fact("Pictures/2026_2_21/")))
        assertEquals(listOf("春天", "2026"), names(fact("Android/media/com.google.android.apps.maps/Google Maps/")))
    }

    @Test
    fun 截圖與app名稱() {
        val known = names(fact("DCIM/Screenshots/", "Screenshot_2026-12-01-10-00-00-123_com.instagram.android.jpg"))
        val unknown = names(fact("DCIM/Screenshots/", "Screenshot_2026-12-01-10-00-00-123_com.example.app.jpg"))

        assertEquals(listOf("截圖", "Instagram", "春天", "2026"), known)
        assertEquals(listOf("截圖", "春天", "2026"), unknown)
    }

    @Test
    fun 節日季節年份() {
        val christmas = names(fact(date = "2026-12-25"))
        val summer = names(fact(date = "2026-07-01"))

        assertEquals(listOf("聖誕節", "冬天", "2026"), christmas)
        assertEquals(listOf("夏天", "2026"), summer)
    }

    @Test
    fun 旅行要兩天兩地() {
        val twoPlaces = names(fact(date = "2026-12-20", place = "礁溪"), fact(date = "2026-12-21", place = "羅東"))
        val onePlace = names(fact(date = "2026-12-20", place = "礁溪"), fact(date = "2026-12-21", place = "礁溪"))

        assertTrue("旅行" in twoPlaces)
        assertFalse("旅行" in onePlace)
    }

    @Test
    fun Shorts只在直式() {
        assertTrue("Shorts" in suggest(fact(), orientation = ClipOrientation.PORTRAIT).map { it.name })
        assertFalse("Shorts" in suggest(fact(), orientation = ClipOrientation.LANDSCAPE).map { it.name })
    }

    @Test
    fun 地點排最前() {
        val result = suggest(fact("Pictures/重訓/"), fact(place = "礁溪"))

        assertEquals(TagSuggestion("礁溪", SuggestionKind.PLACE), result.first())
    }

    @Test
    fun 用圖庫的寫法() {
        val result = suggest(fact("Pictures/line/"), knownTags = listOf(KnownName("LINE", emptyList()))).map { it.name }

        assertTrue("LINE" in result)
        assertFalse("line" in result)
    }

    @Test
    fun 對到別名用圖庫名稱且不重複() {
        val result = suggest(
            fact("Pictures/健身/", place = "礁溪鄉"),
            fact("Pictures/重訓/", place = "礁溪"),
            knownTags = listOf(KnownName("重訓", listOf("健身"))),
            knownPlaces = listOf(KnownName("礁溪", listOf("礁溪鄉"))),
        )

        assertEquals(listOf("礁溪", "重訓", "春天", "2026"), result.map { it.name })
    }

    @Test
    fun 最多20個() {
        val facts = (1..30).map { fact("Pictures/相簿$it/") }

        assertEquals(20, suggest(*facts.toTypedArray()).size)
    }
}
