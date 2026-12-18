package com.xenyaa.videoshot.ui.lightbox

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.LayoutDirection
import me.saket.telephoto.zoomable.ZoomableContentLocation

/**
 * 大圖在大圖區裡的位置：等比撐滿、置中，跟畫面上的 `contain` 一樣（小圖也會放大）。
 * 縮放的倍數因此以「撐滿大圖區」為 1 倍；telephoto 內建的 `scaledInsideAndCenterAligned` 只縮不放，
 * 長邊 320 的小圖會被當成中間一小塊，拖動範圍就算錯了
 */
class FitContentLocation(private val aspect: Float) : ZoomableContentLocation {
    override fun location(layoutSize: Size, direction: LayoutDirection): Rect {
        val width = minOf(layoutSize.width, layoutSize.height * aspect)
        val height = width / aspect
        val left = (layoutSize.width - width) / 2
        val top = (layoutSize.height - height) / 2
        return Rect(left, top, left + width, top + height)
    }
}

/** 拿不到圖時預留框是 16:9（規格第六節） */
fun fitLocationFor(image: ImageBitmap?): FitContentLocation =
    FitContentLocation(if (image != null) image.width.toFloat() / image.height else 16f / 9f)
