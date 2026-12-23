package com.xenyaa.videoshot.core.clipinfo

import kotlin.math.abs

/** 圖庫裡既有的標籤或地點：名稱與它的別名。 */
data class KnownName(val name: String, val aliases: List<String>)

/** 地址的各層，由細到粗（對應 Android `Address` 的同名欄位）。 */
data class AddressParts(
    val subLocality: String?,
    val locality: String?,
    val subAdminArea: String?,
    val adminArea: String?,
)

/** 名稱或別名對到 [name]（去頭尾空白、不分大小寫）的第一個圖庫名稱。 */
internal fun List<KnownName>.libraryName(name: String): String? = firstOrNull { known ->
    (known.aliases + known.name).any { it.trim().equals(name.trim(), ignoreCase = true) }
}?.name

/**
 * 從地址取地名：由細到粗找第一個圖庫裡有的地點（用圖庫的名稱）；
 * 都沒有就用 `subAdminArea`（區、鄉鎮），再來 `locality`、`adminArea`——
 * 台灣的 `locality` 常是「里」，太細。
 */
fun pickPlaceName(address: AddressParts, knownPlaces: List<KnownName>): String? {
    fun String?.clean() = this?.trim()?.takeIf { it.isNotEmpty() }
    val levels = listOfNotNull(
        address.subLocality.clean(),
        address.locality.clean(),
        address.subAdminArea.clean(),
        address.adminArea.clean(),
    )
    return levels.firstNotNullOfOrNull { knownPlaces.libraryName(it) }
        ?: address.subAdminArea.clean()
        ?: address.locality.clean()
        ?: address.adminArea.clean()
}

private val ISO_6709 = Regex("""([+-]\d+(?:\.\d+)?)([+-]\d+(?:\.\d+)?)(?:[+-]\d+(?:\.\d+)?)?/?""")

/**
 * 解析影片的位置字串（ISO 6709 的十進位度數，例如 `+25.0330+121.5654/`，高度忽略），回傳緯度到經度。
 * 格式不對、超出範圍或 `0,0`（沒有定位時常見的填值）回 null。
 */
fun parseIso6709(value: String): Pair<Double, Double>? {
    val match = ISO_6709.matchEntire(value.trim()) ?: return null
    val latitude = match.groupValues[1].toDouble()
    val longitude = match.groupValues[2].toDouble()
    if (abs(latitude) > 90 || abs(longitude) > 180) return null
    if (latitude == 0.0 && longitude == 0.0) return null
    return latitude to longitude
}
