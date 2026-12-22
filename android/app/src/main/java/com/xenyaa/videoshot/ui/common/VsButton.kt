package com.xenyaa.videoshot.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.ui.theme.AppTheme
import com.xenyaa.videoshot.ui.theme.focusRing

/** 原型 `.btn` 的五個變體。Danger／DangerQuiet 是全 app 唯二可以出現紅色的按鈕（手冊 §零）。 */
enum class ButtonVariant { Primary, Secondary, Quiet, Danger, DangerQuiet }

/**
 * 全 app 共用按鈕（原型「按鈕（單一基底＋變體）」）。底層借 Material3 的 [Button] 處理
 * 按壓、停用與語意，外觀全部由這裡指定。
 *
 * [dimmed]：外觀同停用、但按得下去 —— 給「還不能做，按了要說為什麼」的情況（取圖第三步的【完成】）。
 * [compact]：放在頂欄右側用的小尺寸（看起來 34dp 高、15 字級）。觸控範圍仍由 Material 的最小互動尺寸撐到 48dp。
 */
@Composable
fun VsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    dimmed: Boolean = false,
    compact: Boolean = false,
) {
    VsButtonBase(
        onClick = onClick,
        variant = variant,
        enabled = enabled,
        dimmed = dimmed,
        contentPadding = if (compact) PaddingValues(horizontal = AppTheme.spacing.s3)
        else PaddingValues(horizontal = AppTheme.spacing.s4, vertical = AppTheme.spacing.s2),
        modifier = if (compact) modifier.height(34.dp) else modifier.defaultMinSize(minHeight = AppTheme.spacing.tap),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            // 小尺寸的圖示貼近文字一點（剪輯頁頂欄的【＋ 新增】）
            Spacer(Modifier.width(if (compact) AppTheme.spacing.s1 else AppTheme.spacing.s2))
        }
        Text(text, style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge) // 15／17 Medium
    }
}

/**
 * 只有圖示的方形按鈕：外框與 [VsButton] 同一套變體、同高（44dp 見方），放在底部列跟文字按鈕並排。
 * [contentDescription] 必填 —— 沒有文字，TalkBack 只能唸這個。
 * [tint] 只換圖示顏色（例如次要鈕的圖示用主色）；停用時一律用停用色。
 */
@Composable
fun VsIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Secondary,
    tint: Color? = null,
    enabled: Boolean = true,
) {
    VsButtonBase(
        onClick = onClick,
        variant = variant,
        enabled = enabled,
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.size(AppTheme.spacing.tap),
    ) {
        val color = if (enabled && tint != null) tint else LocalContentColor.current
        Icon(icon, contentDescription = contentDescription, tint = color, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun VsButtonBase(
    onClick: () -> Unit,
    variant: ButtonVariant,
    enabled: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier,
    dimmed: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val c = AppTheme.colors
    val (bg, fg, line) = when (variant) {
        ButtonVariant.Primary -> Triple(c.accent, c.accentInk, Color.Transparent)
        ButtonVariant.Secondary -> Triple(c.surface, c.text, c.borderStrong)
        ButtonVariant.Quiet -> Triple(Color.Transparent, c.textDim, Color.Transparent)
        ButtonVariant.Danger -> Triple(c.danger, c.dangerInk, Color.Transparent)
        ButtonVariant.DangerQuiet -> Triple(Color.Transparent, c.danger, c.danger)
    }
    // 淡化：顏色照停用的那一套，但 Button 仍是 enabled（按得下去、TalkBack 不唸「已停用」）
    val (bgShown, fgShown, lineShown) = if (dimmed) Triple(c.surface2, c.textFaint, c.border) else Triple(bg, fg, line)
    val shape = RoundedCornerShape(AppTheme.radii.sm)
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        border = BorderStroke(1.dp, if (enabled) lineShown else c.border),
        colors = ButtonDefaults.buttonColors(
            containerColor = bgShown,
            contentColor = fgShown,
            disabledContainerColor = c.surface2,
            disabledContentColor = c.textFaint,
        ),
        contentPadding = contentPadding,
        elevation = null,
        modifier = modifier.focusRing(shape),
        content = content,
    )
}
