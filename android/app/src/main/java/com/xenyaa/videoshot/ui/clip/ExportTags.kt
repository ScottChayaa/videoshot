package com.xenyaa.videoshot.ui.clip

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.core.clipinfo.TagSuggestion
import com.xenyaa.videoshot.ui.common.ButtonVariant
import com.xenyaa.videoshot.ui.common.ChipKind
import com.xenyaa.videoshot.ui.common.ChipSize
import com.xenyaa.videoshot.ui.common.VsButton
import com.xenyaa.videoshot.ui.common.VsFieldLabel
import com.xenyaa.videoshot.ui.common.VsTagChip
import com.xenyaa.videoshot.ui.icons.VsIcons
import com.xenyaa.videoshot.ui.theme.AppTheme
import com.xenyaa.videoshot.ui.theme.focusRing

/** 欄位裡最多列幾個已選的標籤，多的寫「＋N」（同首頁篩選抽屜的欄位） */
private const val FIELD_MAX_SHOWN = 2

private const val PLACEHOLDER = "選擇或新增標籤"

/** 標籤選擇器的選項：素材推出的建議在前、圖庫既有標籤在後，不分大小寫去重、保留先出現的寫法 */
internal fun exportTagOptions(suggested: List<TagSuggestion>, library: List<String>): List<String> =
    (suggested.map { it.name } + library).distinctBy { it.trim().lowercase() }

/**
 * 導出抽屜的標籤區（規格第十九節「導出」的「標籤」）：欄位標籤「標籤」、沒有照片位置權限時的【允許】那一行、
 * 一個可點的欄位（跟錄影日期、公開狀態同一種框；列出已選的迷你標籤，沒選時寫提示字）、下面一行小字。
 * 點欄位呼叫 [onClick]，由呼叫端開標籤選擇器。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExportTags(
    tags: List<String>,
    onClick: () -> Unit,
    locationPermissionNeeded: Boolean,
    onRequestLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(AppTheme.radii.sm)
    Column(modifier.fillMaxWidth()) {
        VsFieldLabel("標籤", labelAccent = null)
        if (locationPermissionNeeded) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
            ) {
                Text(
                    "請允許讀取照片權限，將會自動補上建議地點",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.textDim,
                    modifier = Modifier.weight(1f),
                )
                VsButton("允許", onRequestLocation, variant = ButtonVariant.Quiet)
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .focusRing(shape)
                .clip(shape)
                .clickable(role = Role.Button, onClick = onClick)
                // 上方的標籤文字已在這裡唸過，整格唸「標籤：礁溪、重訓」
                .semantics { contentDescription = "標籤：" + (tags.joinToString("、").ifEmpty { PLACEHOLDER }) }
                .background(AppTheme.colors.surface, shape)
                .border(1.dp, AppTheme.colors.borderStrong, shape)
                .defaultMinSize(minHeight = AppTheme.spacing.field)
                .padding(horizontal = AppTheme.spacing.s3, vertical = AppTheme.spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
        ) {
            if (tags.isEmpty()) {
                Text(PLACEHOLDER, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textDim)
            } else {
                // 最多兩行：名稱很長一行放不下就換行，單一名稱太長加省略號（同首頁篩選抽屜的欄位）
                FlowRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    maxLines = 2,
                ) {
                    tags.take(FIELD_MAX_SHOWN).forEach { VsTagChip(it, ChipKind.TAG, size = ChipSize.Mini, singleLine = true) }
                }
                if (tags.size > FIELD_MAX_SHOWN) {
                    Text(
                        "＋${tags.size - FIELD_MAX_SHOWN}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.textDim,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
            Icon(VsIcons.ChevronRight, contentDescription = null, tint = AppTheme.colors.textDim, modifier = Modifier.size(20.dp))
        }
        Text(
            "選的標籤也會以 #標籤 附在『說明』欄位底部",
            style = MaterialTheme.typography.bodySmall,
            color = AppTheme.colors.textDim,
            modifier = Modifier.padding(top = AppTheme.spacing.s1),
        )
    }
}
