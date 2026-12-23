package com.xenyaa.videoshot.ui.clip

import com.xenyaa.videoshot.core.clipinfo.AddressParts
import com.xenyaa.videoshot.core.clipinfo.KnownName
import com.xenyaa.videoshot.core.clipinfo.SuggestionKind
import com.xenyaa.videoshot.core.clipinfo.TagSuggestion
import com.xenyaa.videoshot.core.timeline.ClipDraft
import com.xenyaa.videoshot.core.timeline.ClipOrientation
import com.xenyaa.videoshot.core.timeline.ClipSource
import com.xenyaa.videoshot.core.timeline.EditHistory
import com.xenyaa.videoshot.core.timeline.Segment
import com.xenyaa.videoshot.core.timeline.SourceKind
import com.xenyaa.videoshot.core.timeline.Timeline
import com.xenyaa.videoshot.media.MediaFactsReader
import com.xenyaa.videoshot.media.PlaceNamer
import com.xenyaa.videoshot.media.RawSourceFacts
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class ExportSuggestionsLoaderTest {

    private val zone = ZoneId.of("Asia/Taipei")

    /** 2026-07-01 中午（台北），夏天。 */
    private val summer = 1_782_878_400_000L

    private fun source(id: Long, takenAtMs: Long = summer, kind: SourceKind = SourceKind.PHOTO) =
        ClipSource(id, "content://media/external/images/media/$id", kind, takenAtMs, null, 1920, 1080, 0)

    private fun draft(sources: List<ClipSource>, usedIds: List<Long> = sources.map { it.id }) = ClipDraft(
        orientation = ClipOrientation.LANDSCAPE,
        sources = sources,
        history = EditHistory(Timeline(usedIds.map { Segment(it, 0, 3000) })),
    )

    /** 照 [MediaFactsReader] 的約定：`withLocation` 是 false 時照片不給位置，影片照給。 */
    private class FakeReader(private val facts: Map<Long, RawSourceFacts>) : MediaFactsReader {
        val calls = mutableListOf<Pair<List<Long>, Boolean>>()
        override suspend fun read(sources: List<ClipSource>, withLocation: Boolean): List<RawSourceFacts> {
            calls += sources.map { it.id } to withLocation
            return sources.mapNotNull { source ->
                facts[source.id]?.let { if (withLocation || source.kind == SourceKind.VIDEO) it else it.copy(latLng = null) }
            }
        }
    }

    private class FakeNamer(private val answer: (Double, Double) -> AddressParts?) : PlaceNamer {
        var calls = 0
        override suspend fun address(lat: Double, lng: Double): AddressParts? {
            calls++
            return answer(lat, lng)
        }
    }

    private fun raw(id: Long, latLng: Pair<Double, Double>? = null, path: String = "DCIM/Camera/") =
        RawSourceFacts(id, path, "IMG_$id.jpg", latLng)

    private fun loader(
        reader: MediaFactsReader,
        namer: PlaceNamer,
        knownPlaces: List<KnownName> = emptyList(),
        knownTags: List<KnownName> = emptyList(),
    ) = ExportSuggestionsLoader(reader, namer, { knownTags }, { knownPlaces }, zone)

    @Test
    fun 同一座標只查一次地名() = runTest {
        val reader = FakeReader(mapOf(1L to raw(1, 25.0331 to 121.5651), 2L to raw(2, 25.0334 to 121.5654)))
        val namer = FakeNamer { _, _ -> AddressParts(null, "信義區", null, "臺北市") }

        val result = loader(reader, namer).load(draft(listOf(source(1), source(2))), withLocation = true)

        assertEquals(1, namer.calls)
        assertNotNull(result.placeBySource[1])
        assertEquals(result.placeBySource[1], result.placeBySource[2])
    }

    @Test
    fun 地名對到圖庫地點() = runTest {
        val reader = FakeReader(mapOf(1L to raw(1, 24.827 to 121.771)))
        val namer = FakeNamer { _, _ -> AddressParts(null, "玉田村", "礁溪鄉", "宜蘭縣") }

        val result = loader(reader, namer, knownPlaces = listOf(KnownName("礁溪", listOf("礁溪鄉"))))
            .load(draft(listOf(source(1))), withLocation = true)

        assertEquals("礁溪", result.placeBySource[1])
        assertEquals(TagSuggestion("礁溪", SuggestionKind.PLACE), result.tags.first())
    }

    @Test
    fun 沒有位置權限只查讀到的位置() = runTest {
        // 照片 1 沒權限讀不到位置，影片 2 讀得到
        val reader = FakeReader(mapOf(1L to raw(1, 25.0331 to 121.5651), 2L to raw(2, 24.827 to 121.771)))
        val namer = FakeNamer { _, _ -> AddressParts(null, "礁溪鄉", null, "宜蘭縣") }

        val result = loader(reader, namer)
            .load(draft(listOf(source(1), source(2, kind = SourceKind.VIDEO))), withLocation = false)

        assertEquals(listOf(listOf(1L, 2L) to false), reader.calls)
        assertEquals(1, namer.calls)
        assertEquals(null, result.placeBySource[1])
        assertEquals("礁溪鄉", result.placeBySource[2])
    }

    @Test
    fun 讀圖庫失敗照樣有建議() = runTest {
        val reader = FakeReader(mapOf(1L to raw(1, 25.0331 to 121.5651, path = "DCIM/礁溪之旅/")))
        val namer = FakeNamer { _, _ -> AddressParts(null, "信義區", null, "臺北市") }
        val loader = ExportSuggestionsLoader(
            reader, namer,
            knownTags = { throw IllegalStateException("資料庫壞了") },
            knownPlaces = { throw IllegalStateException("資料庫壞了") },
            zone = zone,
        )

        val result = loader.load(draft(listOf(source(1))), withLocation = true)

        assertEquals("信義區", result.placeBySource[1])
        assertTrue(TagSuggestion("信義區", SuggestionKind.PLACE) in result.tags)
        assertTrue(TagSuggestion("礁溪之旅", SuggestionKind.TAG) in result.tags)
    }

    @Test
    fun 查地名失敗照樣有其他建議() = runTest {
        val reader = FakeReader(
            mapOf(
                1L to raw(1, 25.0331 to 121.5651, path = "DCIM/礁溪之旅/"),
                2L to raw(2, 24.0 to 121.0, path = "DCIM/礁溪之旅/"),
            ),
        )
        val namer = FakeNamer { _, _ -> throw java.io.IOException("沒有網路") }

        val result = loader(reader, namer).load(draft(listOf(source(1), source(2))), withLocation = true)

        assertTrue(TagSuggestion("礁溪之旅", SuggestionKind.TAG) in result.tags)
        assertEquals(setOf(1L, 2L), result.placeBySource.keys)
        assertTrue(result.placeBySource.values.all { it == null })
    }

    @Test
    fun 查地名超過5秒當作查不到() = runTest {
        val reader = FakeReader(
            mapOf(
                1L to raw(1, 25.0331 to 121.5651, path = "DCIM/礁溪之旅/"),
                2L to raw(2, 24.827 to 121.771),
            ),
        )
        val namer = PlaceNamer { lat, _ ->
            if (lat > 25) {
                delay(10_000) // 地理編碼服務卡住
                AddressParts(null, "信義區", null, "臺北市")
            } else {
                AddressParts(null, "礁溪鄉", null, "宜蘭縣")
            }
        }

        val result = loader(reader, namer).load(draft(listOf(source(1), source(2))), withLocation = true)

        assertEquals(5_000L, currentTime)
        assertTrue(1L in result.placeBySource)
        assertEquals(null, result.placeBySource[1])
        assertEquals("礁溪鄉", result.placeBySource[2])
        assertTrue(TagSuggestion("礁溪之旅", SuggestionKind.TAG) in result.tags)
    }

    @Test
    fun 查不到的素材略過() = runTest {
        val reader = FakeReader(mapOf(1L to raw(1, 25.0331 to 121.5651)))
        val namer = FakeNamer { _, _ -> AddressParts(null, "信義區", null, "臺北市") }

        val result = loader(reader, namer).load(draft(listOf(source(1), source(2))), withLocation = true)

        assertEquals("信義區", result.placeBySource[1])
        assertFalse(2L in result.placeBySource)
    }

    @Test
    fun 只看時間軸上用到的素材() = runTest {
        val reader = FakeReader(mapOf(1L to raw(1), 2L to raw(2), 3L to raw(3)))
        val namer = FakeNamer { _, _ -> null }

        loader(reader, namer).load(draft(listOf(source(1), source(2), source(3)), usedIds = listOf(1, 3)), withLocation = true)

        assertEquals(listOf(1L, 3L), reader.calls.single().first)
    }

    @Test
    fun 地點依時間軸上出現的順序() = runTest {
        // 拍攝時間 1 比 2 早，但時間軸上 2 在前
        val reader = FakeReader(mapOf(1L to raw(1, 25.0 to 121.5), 2L to raw(2, 24.8 to 121.7)))
        val namer = FakeNamer { lat, _ ->
            if (lat > 24.9) AddressParts(null, "信義區", null, "臺北市") else AddressParts(null, "礁溪鄉", null, "宜蘭縣")
        }

        val result = loader(reader, namer).load(
            draft(listOf(source(1, summer), source(2, summer + 60_000)), usedIds = listOf(2, 1)),
            withLocation = true,
        )

        assertEquals(
            listOf("礁溪鄉", "信義區"),
            result.tags.filter { it.kind == SuggestionKind.PLACE }.map { it.name },
        )
    }
}
