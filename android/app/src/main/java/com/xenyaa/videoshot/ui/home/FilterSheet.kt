package com.xenyaa.videoshot.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.data.repo.model.FilterOption
import com.xenyaa.videoshot.ui.common.ButtonVariant
import com.xenyaa.videoshot.ui.common.ChipKind
import com.xenyaa.videoshot.ui.common.ChipSize
import com.xenyaa.videoshot.ui.common.OptionRowHeight
import com.xenyaa.videoshot.ui.common.TopBarIconButton
import com.xenyaa.videoshot.ui.common.VsBottomSheet
import com.xenyaa.videoshot.ui.common.VsButton
import com.xenyaa.videoshot.ui.common.VsOptionRow
import com.xenyaa.videoshot.ui.common.VsPickerSearchBox
import com.xenyaa.videoshot.ui.common.VsSheetHeader
import com.xenyaa.videoshot.ui.common.VsSkeletonArea
import com.xenyaa.videoshot.ui.common.VsSkeletonBlock
import com.xenyaa.videoshot.ui.common.VsTagChip
import com.xenyaa.videoshot.ui.common.VsTextAction
import com.xenyaa.videoshot.ui.icons.VsIcons
import com.xenyaa.videoshot.ui.theme.AppTheme

/** 第一層欄位列最多直接列出幾個已選，多的寫「＋N」 */
private const val FIELD_MAX_SHOWN = 2

/**
 * 首頁的地點與標籤篩選抽屜。純顯示元件——勾選、搜尋字都在 [FilterDraft]（`HomeViewModel` 管），
 * 這裡只畫 [FilterLists.visible] 算出來的結果。
 *
 * **兩層**：第一層只有「地點」「標籤」兩列（列出已選的），點了進到那一區的選單：
 * 搜尋框（已選的膠囊放在框裡）＋一列一個選項（[VsOptionRow]，核取方塊語意）。
 * 一打開不會看到幾十顆按鈕，長輩也用得了（2026-12-18 scott）。
 *
 * **從選單返回就生效**：【完成】、標題列的返回鈕、系統返回鍵都呼叫 [onCommit] 再回到第一層；
 * 第一層的【清除】按了馬上生效；抽屜關掉（[onDismiss]）時剛勾的也照樣生效（`HomeViewModel.dismissFilter`）。
 * 沒有【套用】。
 *
 * 清單用 [LazyColumn]，只畫看得到的列，候選再多也不必分幀或骨架。
 * `skipPartiallyExpanded = true`：理由同 [MonthPickerSheet]，也讓 Robolectric 不必等展開動畫。
 *
 * @param options 候選（地點與標籤混在一起，這裡依 `isPlace` 分兩區）
 * @param status 候選讀取中：選單裡已勾選的照樣列出，後面接骨架；讀取失敗：清單上方「讀取失敗」＋【重試】
 *        （[onRetry] 只重讀候選，草稿不動）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(
    options: List<FilterOption>,
    draft: FilterDraft,
    onToggle: (FilterOption) -> Unit,
    onQuery: (isPlace: Boolean, text: String) -> Unit,
    onClear: () -> Unit,
    onCommit: () -> Unit,
    onDismiss: () -> Unit,
    status: FilterOptionsStatus = FilterOptionsStatus.READY,
    onRetry: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // null＝第一層；true＝地點選單；false＝標籤選單
    var openSection by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val back = {
        onCommit()
        openSection = null
    }
    VsBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        val section = openSection
        if (section == null) {
            FieldsLevel(draft, onClear) { openSection = it }
        } else {
            BackHandler(onBack = back)
            OptionsLevel(section, options, draft, status, onToggle, onQuery, onRetry, back)
        }
    }
}

@Composable
private fun FieldsLevel(draft: FilterDraft, onClear: () -> Unit, onOpen: (isPlace: Boolean) -> Unit) {
    // 有勾選才能按【清除】（主色＋底線），沒勾選時灰字不可點
    VsSheetHeader("篩選") {
        VsTextAction("清除", onClear, enabled = draft.places.isNotEmpty() || draft.tags.isNotEmpty())
    }
    Column(Modifier.padding(bottom = AppTheme.spacing.s4)) {
        FilterFieldRow("地點", draft.places.sorted(), ChipKind.PLACE) { onOpen(true) }
        FilterFieldRow("標籤", draft.tags.sorted(), ChipKind.TAG) { onOpen(false) }
    }
}

/**
 * 第一層的一列：左邊欄位名稱、中間已選的（最多 [FIELD_MAX_SHOWN] 個，多的寫「＋N」；沒選寫「全部」）、右邊箭頭。
 * 「＋N」固定放在箭頭左邊，不跟膠囊一起排，名稱再長也不會被擠掉
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterFieldRow(label: String, selected: List<String>, kind: ChipKind, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = OptionRowHeight)
            .semantics(mergeDescendants = true) { contentDescription = "篩選$label" }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = AppTheme.spacing.s4, vertical = AppTheme.spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s3),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textDim)
        if (selected.isEmpty()) {
            Text("全部", style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textDim, modifier = Modifier.weight(1f))
        } else {
            // 最多兩行：前兩個可能很長（「加勒比海無人島」），一行放不下就換行，名稱太長單行加省略號
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
                itemVerticalAlignment = Alignment.CenterVertically,
                maxLines = 2,
            ) {
                selected.take(FIELD_MAX_SHOWN).forEach { VsTagChip(it, kind, size = ChipSize.Mini, singleLine = true) }
            }
            if (selected.size > FIELD_MAX_SHOWN) {
                Text(
                    "＋${selected.size - FIELD_MAX_SHOWN}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
        Icon(VsIcons.ChevronRight, contentDescription = null, tint = AppTheme.colors.textDim, modifier = Modifier.size(20.dp))
    }
}

/** 一區的選單：標題列（返回鈕）→ 搜尋框 → 選項清單 → 【完成】 */
@Composable
private fun OptionsLevel(
    isPlace: Boolean,
    options: List<FilterOption>,
    draft: FilterDraft,
    status: FilterOptionsStatus,
    onToggle: (FilterOption) -> Unit,
    onQuery: (Boolean, String) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val noun = if (isPlace) "地點" else "標籤"
    val kind = if (isPlace) ChipKind.PLACE else ChipKind.TAG
    val query = draft.query[isPlace].orEmpty()
    val shown = FilterLists.visible(options, isPlace, draft)
    val selected = (if (isPlace) draft.places else draft.tags).sorted()
    VsSheetHeader(noun, leading = { TopBarIconButton(VsIcons.Back, "返回", onBack) })
    Column(
        Modifier.padding(top = AppTheme.spacing.s3, bottom = AppTheme.spacing.s2),
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
    ) {
        VsPickerSearchBox(
            selected = selected,
            kind = kind,
            query = query,
            onQuery = { onQuery(isPlace, it) },
            onRemove = { onToggle(FilterOption(it, isPlace, emptyList())) },
            placeholder = "搜尋$noun",
            modifier = Modifier.padding(horizontal = AppTheme.spacing.s4),
        )
        // fill = false：內容少時抽屜只長到內容那麼高，多時才被限制在可用高度內、清單自己捲；【完成】在清單外面，一直看得到
        LazyColumn(Modifier.weight(1f, fill = false)) {
            if (status == FilterOptionsStatus.FAILED) {
                item {
                    Row(Modifier.padding(horizontal = AppTheme.spacing.s4), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "讀取失敗",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.textDim,
                            modifier = Modifier.weight(1f),
                        )
                        VsButton("重試", onRetry, variant = ButtonVariant.Quiet)
                    }
                }
            }
            items(shown, key = { it.name }) { option ->
                VsOptionRow(option.name, kind, draft.isSelected(option), { onToggle(option) }, query = query)
            }
            when {
                // 讀取中：已勾選的在上面照樣列出，骨架接在後面，不說「這段時間沒有…」（其實還沒讀到）
                status == FilterOptionsStatus.LOADING -> item { RowsSkeleton() }
                shown.isEmpty() && status == FilterOptionsStatus.READY -> item {
                    Text(
                        if (query.isBlank()) "這段時間沒有$noun" else "找不到「${query.trim()}」",
                        style = MaterialTheme.typography.bodyLarge,
                        color = AppTheme.colors.textDim,
                        modifier = Modifier.padding(horizontal = AppTheme.spacing.s4, vertical = AppTheme.spacing.s3),
                    )
                }
            }
        }
        VsButton(
            "完成",
            onBack,
            Modifier.fillMaxWidth().padding(horizontal = AppTheme.spacing.s4),
            variant = ButtonVariant.Primary,
        )
    }
}

/** 候選讀取中：三列灰塊，跟選項列一樣高 */
@Composable
private fun RowsSkeleton() {
    VsSkeletonArea(Modifier.fillMaxWidth(), description = "讀取中") {
        Column(Modifier.padding(horizontal = AppTheme.spacing.s4)) {
            repeat(3) {
                Row(Modifier.heightIn(min = OptionRowHeight), verticalAlignment = Alignment.CenterVertically) {
                    VsSkeletonBlock(Modifier.fillMaxWidth(0.5f).heightIn(min = 16.dp))
                }
            }
        }
    }
}
