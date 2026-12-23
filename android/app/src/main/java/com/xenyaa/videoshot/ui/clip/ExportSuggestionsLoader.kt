package com.xenyaa.videoshot.ui.clip

import com.xenyaa.videoshot.core.clipinfo.KnownName
import com.xenyaa.videoshot.core.clipinfo.SourceFacts
import com.xenyaa.videoshot.core.clipinfo.TagSuggestion
import com.xenyaa.videoshot.core.clipinfo.pickPlaceName
import com.xenyaa.videoshot.core.clipinfo.suggestTags
import com.xenyaa.videoshot.core.timeline.ClipDraft
import com.xenyaa.videoshot.media.MediaFactsReader
import com.xenyaa.videoshot.media.PlaceNamer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId
import kotlin.math.roundToLong

/** 導出抽屜的標籤建議，與每個素材取到的地名（讀不到的素材不在 [placeBySource] 裡；沒有地點是 null）。 */
data class ExportSuggestions(val tags: List<TagSuggestion>, val placeBySource: Map<Long, String?>)

/**
 * 讀時間軸上用到的素材資訊、把拍攝位置換成地名，跟圖庫的地點與標籤組成導出抽屜的建議（規格第十九節「導出」）。
 * 查地名失敗（沒網路、服務出錯、超過 5 秒）那個位置就當沒有地點；讀圖庫的標籤或地點失敗就當圖庫沒有；其他建議照樣出來。
 */
class ExportSuggestionsLoader(
    private val reader: MediaFactsReader,
    private val namer: PlaceNamer,
    private val knownTags: suspend () -> List<KnownName>,
    private val knownPlaces: suspend () -> List<KnownName>,
    private val zone: ZoneId,
) {
    suspend fun load(draft: ClipDraft, withLocation: Boolean): ExportSuggestions {
        // 依時間軸上第一次出現的順序：地點建議的順序靠它
        val byId = draft.sources.associateBy { it.id }
        val sources = draft.timeline.segments.map { it.sourceId }.distinct().mapNotNull(byId::get)
        val raws = reader.read(sources, withLocation).associateBy { it.sourceId }
        val places = orEmpty(knownPlaces)

        // 座標四捨五入到小數 3 位（約 100 公尺）共用一次查詢；查不到或失敗的也記下，不重查
        val names = HashMap<Pair<Long, Long>, String?>()
        val facts = sources.mapNotNull { source ->
            val raw = raws[source.id] ?: return@mapNotNull null
            val place = raw.latLng?.let { (lat, lng) ->
                val key = (lat * 1000).roundToLong() to (lng * 1000).roundToLong()
                if (key in names) names[key] else placeName(key.first / 1000.0, key.second / 1000.0, places).also { names[key] = it }
            }
            SourceFacts(source.id, source.takenAtMs, raw.relativePath, raw.displayName, place)
        }
        return ExportSuggestions(
            tags = suggestTags(facts, draft.orientation, orEmpty(knownTags), places, zone),
            placeBySource = facts.associate { it.sourceId to it.place },
        )
    }

    private suspend fun orEmpty(read: suspend () -> List<KnownName>): List<KnownName> = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun placeName(lat: Double, lng: Double, places: List<KnownName>): String? = try {
        // 地理編碼服務卡住時不拖住其他建議：每個座標最多等 5 秒，逾時當作查不到
        withTimeoutOrNull(PLACE_TIMEOUT_MS) { namer.address(lat, lng) }?.let { pickPlaceName(it, places) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val PLACE_TIMEOUT_MS = 5_000L
    }
}
