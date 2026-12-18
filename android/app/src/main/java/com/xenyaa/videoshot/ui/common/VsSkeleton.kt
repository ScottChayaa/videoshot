package com.xenyaa.videoshot.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.ui.theme.AppTheme

/** 亮光掃一趟的時間與亮帶寬度（中心最亮、往兩側各 [ShimmerBandWidth] 淡出）。 */
private const val ShimmerDurationMs = 1200
private val ShimmerBandWidth = 80.dp

/**
 * 一整塊區域的骨架屏（例如取圖精靈續做時的縮圖牆）：[content] 裡用 [VsSkeletonBlock] 排出灰塊，
 * 亮光整區掃過一道。TalkBack 把整塊當成一個節點，唸 [description]。
 */
@Composable
fun VsSkeletonArea(
    modifier: Modifier = Modifier,
    description: String = "載入中…",
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.clearAndSetSemantics { contentDescription = description }.then(shimmer()), content = content)
}

/** 骨架屏裡的一個灰塊。放在 [VsSkeletonArea] 裡才有亮光掃過。 */
@Composable
fun VsSkeletonBlock(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(AppTheme.radii.sm)) {
    Box(modifier.background(AppTheme.colors.border, shape))
}

/**
 * 亮光掃過：整塊畫在離屏圖層上，內容畫完後疊一條漸層、用 `SrcAtop` 只留下落在灰塊上的部分。
 * 位置在繪製階段讀值，不會每一幀重組。
 */
@Composable
private fun shimmer(): Modifier {
    val sweep = rememberInfiniteTransition(label = "skeleton")
    // 0 → 1：亮光從整區左邊外面掃到右邊外面
    val progress = sweep.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(ShimmerDurationMs, easing = LinearEasing), RepeatMode.Restart),
        label = "skeletonSweep",
    )
    val highlight = lerp(AppTheme.colors.border, AppTheme.colors.surface, 0.75f)
    val bandWidthPx = with(LocalDensity.current) { ShimmerBandWidth.toPx() }
    return Modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val x = -bandWidthPx + (size.width + bandWidthPx * 2) * progress.value
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, highlight, Color.Transparent),
                    startX = x - bandWidthPx,
                    endX = x + bandWidthPx,
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
}
