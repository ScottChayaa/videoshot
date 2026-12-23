package com.xenyaa.videoshot.media

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.Log
import com.xenyaa.videoshot.core.clipinfo.AddressParts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToLong

/** 把座標換成地址的各層。 */
fun interface PlaceNamer {
    /** 查不到（沒有結果、手機沒有地理編碼服務）回 null；沒網路或服務出錯丟例外。 */
    suspend fun address(lat: Double, lng: Double): AddressParts?
}

/**
 * 以系統 [Geocoder]（`Locale.TAIWAN`，要網路）實作的 [PlaceNamer]。
 * 座標四捨五入到小數 3 位（約 100 公尺）當鍵，只快取查到的結果、只留在記憶體。
 */
class GeocoderPlaceNamer(
    private val context: Context,
    private val io: CoroutineDispatcher,
) : PlaceNamer {

    private val cache = ConcurrentHashMap<Pair<Long, Long>, AddressParts>()

    override suspend fun address(lat: Double, lng: Double): AddressParts? {
        val key = (lat * 1000).roundToLong() to (lng * 1000).roundToLong()
        cache[key]?.let { return it }
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.TAIWAN)
        val address: Address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        cont.resume(addresses.firstOrNull())
                    }

                    override fun onError(errorMessage: String?) {
                        cont.resumeWithException(IOException(errorMessage))
                    }
                })
            }
        } else {
            // Android 12 以下（API 32 以下）只有同步版，中斷不了：丟到背景執行緒，逾時或取消就不等它、結果丟掉
            suspendCancellableCoroutine { cont ->
                io.asExecutor().execute {
                    @Suppress("DEPRECATION")
                    cont.resumeWith(runCatching { geocoder.getFromLocation(lat, lng, 1)?.firstOrNull() })
                }
            }
        } ?: return null
        val parts = AddressParts(address.subLocality, address.locality, address.subAdminArea, address.adminArea)
        if (cache.putIfAbsent(key, parts) == null) {
            // 實機（台中）：locality＝里、subAdminArea＝區，地名取區
            Log.i(TAG, "subLocality=${parts.subLocality} locality=${parts.locality} subAdminArea=${parts.subAdminArea} adminArea=${parts.adminArea}")
        }
        return parts
    }

    private companion object {
        const val TAG = "VsGeo"
    }
}
