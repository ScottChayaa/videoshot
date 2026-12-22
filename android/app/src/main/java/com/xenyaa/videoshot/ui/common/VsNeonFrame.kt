package com.xenyaa.videoshot.ui.common

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/**
 * 流光邊框（取圖第二步「播放器目前播到這一格」）：logo 的琥珀→珊瑚，接紫、藍，沿著內緣繞圈，光暈往內側暈開、一亮一暗。
 * 像手機收到通知時螢幕邊緣的呼吸燈。
 *
 * 只畫在自己的範圍**內**（自己裁切）：往外溢的光會被隔壁格子蓋住，有的方向蓋得到、有的蓋不到。
 * 顏色固定、不跟色系走：疊在照片上，主色深的色系會看不見。
 * 手機開「移除動畫」時，無限動畫直接停在終點（最亮、不轉）。
 */
@Composable
fun VsNeonFrame(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "neon")
    val angle by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "spin",
    )
    val glow by transition.animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
    )
    Spacer(
        modifier.clipToBounds().drawWithCache {
            val core = 2.5.dp.toPx()
            val haloWidth = 6.dp.toPx()
            val shader = SweepGradient(size.width / 2, size.height / 2, NeonColors, null)
            val matrix = Matrix()
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = haloWidth
                this.shader = shader
                maskFilter = BlurMaskFilter(8.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = core
                this.shader = shader
            }
            // 光暈中心貼著邊緣，往外那一半被裁掉、往內那一半暈進格子；主線整條畫在格子裡
            val haloRect = RectF(0f, 0f, size.width, size.height)
            val coreRect = RectF(core / 2, core / 2, size.width - core / 2, size.height - core / 2)
            onDrawBehind {
                matrix.setRotate(angle, size.width / 2, size.height / 2)
                shader.setLocalMatrix(matrix)
                haloPaint.alpha = (255 * glow).toInt()
                corePaint.alpha = (255 * (0.75f + 0.25f * glow)).toInt()
                drawIntoCanvas {
                    it.nativeCanvas.drawRect(haloRect, haloPaint)
                    it.nativeCanvas.drawRect(coreRect, corePaint)
                }
            }
        },
    )
}

/** 淺琥珀 → 琥珀 → 珊瑚（logo 的錄影鍵）→ 紫 → 藍，再回到淺琥珀接成一圈。 */
private val NeonColors = intArrayOf(
    Color(0xFFFFD27A).toArgb(),
    Color(0xFFF59E0B).toArgb(),
    Color(0xFFE8590C).toArgb(),
    Color(0xFFB44FD6).toArgb(),
    Color(0xFF4F7BFF).toArgb(),
    Color(0xFFFFD27A).toArgb(),
)
