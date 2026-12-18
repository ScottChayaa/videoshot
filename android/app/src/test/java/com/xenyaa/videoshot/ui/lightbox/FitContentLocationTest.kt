package com.xenyaa.videoshot.ui.lightbox

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class FitContentLocationTest {
    private val area = Size(1080f, 1500f)

    @Test
    fun 橫的圖撐滿寬並上下置中() {
        assertEquals(Rect(0f, 446.25f, 1080f, 1053.75f), FitContentLocation(16f / 9f).location(area, LayoutDirection.Ltr))
    }

    @Test
    fun 直的圖撐滿高並左右置中() {
        assertEquals(Rect(118.125f, 0f, 961.875f, 1500f), FitContentLocation(9f / 16f).location(area, LayoutDirection.Ltr))
    }

    @Test
    fun 小圖也會放大撐滿() {
        assertEquals(1080f, FitContentLocation(320f / 180f).location(area, LayoutDirection.Ltr).width, 0.01f)
    }

    @Test
    fun 沒有圖用十六比九() {
        assertEquals(
            FitContentLocation(16f / 9f).location(area, LayoutDirection.Ltr),
            fitLocationFor(null).location(area, LayoutDirection.Ltr),
        )
    }
}
