package com.xenyaa.videoshot.ui.clip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.core.clipinfo.SuggestionKind
import com.xenyaa.videoshot.core.clipinfo.TagSuggestion
import com.xenyaa.videoshot.ui.common.ButtonVariant
import com.xenyaa.videoshot.ui.common.ChipKind
import com.xenyaa.videoshot.ui.common.VsButton
import com.xenyaa.videoshot.ui.common.VsFieldLabel
import com.xenyaa.videoshot.ui.common.VsSkeletonArea
import com.xenyaa.videoshot.ui.common.VsSkeletonBlock
import com.xenyaa.videoshot.ui.common.VsTagChip
import com.xenyaa.videoshot.ui.common.VsTextField
import com.xenyaa.videoshot.ui.theme.AppTheme

/** 比對標籤用的鍵：不分大小寫。 */
internal fun tagKey(name: String): String = name.trim().lowercase()

/** 畫面上的小標籤：建議在前，自己加的接在後面（跟建議同名的不重複列）。 */
internal fun exportTagChips(suggested: List<TagSuggestion>, custom: List<String>): List<TagSuggestion> {
    val keys = suggested.mapTo(HashSet()) { tagKey(it.name) }
    return suggested + custom.filter { tagKey(it) !in keys }.map { TagSuggestion(it, SuggestionKind.TAG) }
}

/** 骨架的三個灰塊寬度：看起來像長短不一的小標籤。 */
private val SkeletonWidths = listOf(56.dp, 72.dp, 48.dp)

/**
 * 導出抽屜的標籤區（規格第十九節「導出」的「標籤」）：欄位標籤「標籤」、沒有照片位置權限時的【允許】那一行、
 * 一排可切換的小標籤（地點用地點的樣式）、「新增標籤」文字框、下面一行小字。
 *
 * 選取狀態由呼叫端保存（[selected] 是 [tagKey]）；這裡只保存打到一半的字。
 * [loading]（建議還在讀）時在小標籤後面畫 3 個骨架；讀完沒有建議就只剩自己加的與「新增標籤」欄。
 * 「新增標籤」按鍵盤的完成：修剪空白後是空的就只收鍵盤，否則交給 [onAdd] 並清空欄位。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExportTags(
    chips: List<TagSuggestion>,
    loading: Boolean,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onAdd: (String) -> Unit,
    locationPermissionNeeded: Boolean,
    onRequestLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var input by rememberSaveable { mutableStateOf("") }
    Column(modifier.fillMaxWidth()) {
        VsFieldLabel("標籤", labelAccent = null)
        if (locationPermissionNeeded) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
            ) {
                Text(
                    "允許讀取照片位置，就能建議拍攝地點",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.textDim,
                    modifier = Modifier.weight(1f),
                )
                VsButton("允許", onRequestLocation, variant = ButtonVariant.Quiet)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2)) {
            chips.forEach { chip ->
                val key = tagKey(chip.name)
                VsTagChip(
                    name = chip.name,
                    kind = if (chip.kind == SuggestionKind.PLACE) ChipKind.PLACE else ChipKind.TAG,
                    selected = key in selected,
                    isToggle = true,
                    onClick = { onToggle(key) },
                )
            }
            if (loading) {
                // 跟可點的小標籤一樣高（觸控區 44dp、膠囊置中），讀完換成小標籤時版面不跳
                VsSkeletonArea(Modifier.height(AppTheme.spacing.tap).testTag("exportTagsSkeleton")) {
                    Row(
                        Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
                    ) {
                        SkeletonWidths.forEach { VsSkeletonBlock(Modifier.size(it, 26.dp)) }
                    }
                }
            }
        }
        VsTextField(
            value = input,
            onValueChange = { input = it },
            placeholder = "新增標籤",
            semanticLabel = "新增標籤",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (input.isBlank()) {
                    defaultKeyboardAction(ImeAction.Done)
                } else {
                    onAdd(input.trim())
                    input = ""
                }
            }),
            modifier = Modifier.padding(top = AppTheme.spacing.s1),
        )
        Text(
            "選了的標籤也會以 #標籤 附在說明最後面",
            style = MaterialTheme.typography.bodySmall,
            color = AppTheme.colors.textDim,
            modifier = Modifier.padding(top = AppTheme.spacing.s1),
        )
    }
}
