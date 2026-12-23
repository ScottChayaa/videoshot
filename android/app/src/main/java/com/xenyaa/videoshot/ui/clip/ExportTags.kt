package com.xenyaa.videoshot.ui.clip

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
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

private const val PLACEHOLDER = "選擇或新增標籤"

/** 標籤選擇器的選項：素材推出的建議在前、圖庫既有標籤在後，不分大小寫去重、保留先出現的寫法 */
internal fun exportTagOptions(suggested: List<TagSuggestion>, library: List<String>): List<String> =
    (suggested.map { it.name } + library).distinctBy { it.trim().lowercase() }

/**
 * 導出抽屜的標籤區（規格第十九節「導出」的「標籤」）：欄位標籤「標籤」、
 * 一個可點的欄位（跟錄影日期、公開狀態同一種框；列出已選的迷你標籤，沒選時寫提示字）、下面一行小字、
 * 沒有照片位置權限時再接【允許】那一行（34dp 高的小按鈕，比原本 44dp 的文字按鈕矮）；
 * 有權限時改接 [locationNote]（按過【允許】後的讀取結果，讀屏會唸），null 就什麼都不接。
 * 點欄位呼叫 [onClick]，由呼叫端開標籤選擇器。
 */
@Composable
internal fun ExportTags(
    tags: List<String>,
    onClick: () -> Unit,
    locationPermissionNeeded: Boolean,
    onRequestLocation: () -> Unit,
    modifier: Modifier = Modifier,
    locationNote: String? = null,
) {
    val shape = RoundedCornerShape(AppTheme.radii.sm)
    Column(modifier.fillMaxWidth()) {
        VsFieldLabel("標籤", labelAccent = null)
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
                TwoLineTags(tags, Modifier.weight(1f))
            }
            Icon(VsIcons.ChevronRight, contentDescription = null, tint = AppTheme.colors.textDim, modifier = Modifier.size(20.dp))
        }
        Text(
            "選的標籤也會以 #標籤 附在『說明』欄位底部",
            style = MaterialTheme.typography.bodySmall,
            color = AppTheme.colors.textDim,
            modifier = Modifier.padding(top = AppTheme.spacing.s1),
        )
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
                VsButton("允許", onRequestLocation, variant = ButtonVariant.Secondary, compact = true)
            }
        } else if (locationNote != null) {
            Text(
                locationNote,
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.textDim,
                modifier = Modifier.padding(top = AppTheme.spacing.s1).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/**
 * 已選的迷你標籤由左到右排，最多兩行：放得下的全列，放不下的在第二行尾端寫「＋N」（N＝沒列出的數量）。
 * 單一名稱太長加省略號。Compose 的 `FlowRow` 溢出指示（`FlowRowOverflow`）1.8 起已棄用，所以自己排
 */
@Composable
private fun TwoLineTags(tags: List<String>, modifier: Modifier = Modifier) {
    val gap = AppTheme.spacing.s2
    val moreStyle = MaterialTheme.typography.bodyMedium
    val moreColor = AppTheme.colors.textDim
    SubcomposeLayout(modifier) { constraints ->
        val maxWidth = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val chips = subcompose("chips") {
            tags.forEach { VsTagChip(it, ChipKind.TAG, size = ChipSize.Mini, singleLine = true) }
        }.map { it.measure(loose) }

        // 依序排進兩行，第二行尾端留 [reserve] 給「＋N」；回傳每個排進去的 (行, x)
        fun pack(reserve: Int): List<Pair<Int, Int>> {
            val spots = mutableListOf<Pair<Int, Int>>()
            var line = 0
            var x = 0
            for (chip in chips) {
                val limit = if (line == 0) maxWidth else maxWidth - reserve
                val start = if (x == 0) 0 else x + gapPx
                if (start + chip.width <= limit) {
                    spots += line to start
                    x = start + chip.width
                } else if (line == 0) {
                    line = 1
                    x = 0
                    if (chip.width > maxWidth - reserve) break
                    spots += line to 0
                    x = chip.width
                } else {
                    break
                }
            }
            return spots
        }

        var spots = pack(0)
        var more: Placeable? = null
        if (spots.size < chips.size) {
            // 第二行尾端留的寬度用最大可能的 N（全部都沒列出）量一次，排完再畫實際的「＋N」；
            // 不依 N 反覆重量——數字不等寬的字型可能來回跳、停不下來
            @Composable
            fun MoreText(count: Int) = Text("＋$count", style = moreStyle, color = moreColor, maxLines = 1, overflow = TextOverflow.Clip)
            val reserve = subcompose("reserve") { MoreText(chips.size) }.single().measure(loose).width
            spots = pack(reserve + gapPx)
            more = subcompose("more") { MoreText(chips.size - spots.size) }.single().measure(loose)
        }

        val lineHeights = IntArray(2)
        spots.forEachIndexed { i, (line, _) -> lineHeights[line] = maxOf(lineHeights[line], chips[i].height) }
        more?.let { lineHeights[1] = maxOf(lineHeights[1], it.height) }
        val height = lineHeights.sum()
        layout(maxWidth, height) {
            spots.forEachIndexed { i, (line, x) ->
                val top = if (line == 0) 0 else lineHeights[0]
                chips[i].placeRelative(x, top + (lineHeights[line] - chips[i].height) / 2)
            }
            more?.let { indicator ->
                val lastOnSecond = spots.indices.lastOrNull { spots[it].first == 1 }
                val x = lastOnSecond?.let { spots[it].second + chips[it].width + gapPx } ?: 0
                indicator.placeRelative(x, lineHeights[0] + (lineHeights[1] - indicator.height) / 2)
            }
        }
    }
}
