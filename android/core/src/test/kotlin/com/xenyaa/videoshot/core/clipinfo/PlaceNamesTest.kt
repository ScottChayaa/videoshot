package com.xenyaa.videoshot.core.clipinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceNamesTest {

    @Test
    fun 對到圖庫別名用圖庫名稱() {
        val address = AddressParts("礁溪村", null, "礁溪鄉", "宜蘭縣")

        assertEquals("礁溪", pickPlaceName(address, listOf(KnownName("礁溪", listOf("礁溪鄉")))))
    }

    @Test
    fun 四層都有圖庫對不到用subAdminArea() {
        assertEquals("大雅區", pickPlaceName(AddressParts("某村", "上雅里", "大雅區", "臺中市"), emptyList()))
    }

    @Test
    fun 對不到且沒有subAdminArea用locality() {
        assertEquals("板橋區", pickPlaceName(AddressParts(null, "板橋區", null, "新北市"), emptyList()))
    }

    @Test
    fun 沒有locality用subAdminArea() {
        assertEquals("礁溪鄉", pickPlaceName(AddressParts("某村", null, "礁溪鄉", "宜蘭縣"), emptyList()))
    }

    @Test
    fun subAdminArea與locality都沒有用adminArea() {
        assertEquals("臺中市", pickPlaceName(AddressParts("某村", null, null, "臺中市"), emptyList()))
    }

    @Test
    fun 全空回null() {
        assertNull(pickPlaceName(AddressParts(null, null, null, null), emptyList()))
    }

    @Test
    fun parseIso6709() {
        assertEquals(25.033 to 121.5654, parseIso6709("+25.0330+121.5654/"))
        assertEquals(-33.8688 to 151.2093, parseIso6709("-33.8688+151.2093+012.000/"))
        assertNull(parseIso6709("+00.0000+000.0000/"))
        assertNull(parseIso6709("abc"))
    }
}
