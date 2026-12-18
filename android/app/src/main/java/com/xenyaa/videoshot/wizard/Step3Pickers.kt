package com.xenyaa.videoshot.wizard

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.xenyaa.videoshot.ui.common.VsPickerSearchBox
import com.xenyaa.videoshot.ui.common.VsOptionRow
import com.xenyaa.videoshot.ui.common.VsCreateOptionRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.xenyaa.videoshot.core.details.Common
import com.xenyaa.videoshot.core.details.DetailsPatch
import com.xenyaa.videoshot.core.details.eventDateFromUtcMillis
import com.xenyaa.videoshot.core.details.eventDateToUtcMillis
import com.xenyaa.videoshot.core.details.normalizeTags
import com.xenyaa.videoshot.ui.common.ButtonVariant
import com.xenyaa.videoshot.ui.common.ChipKind
import com.xenyaa.videoshot.ui.common.VsBottomSheet
import com.xenyaa.videoshot.ui.common.VsButton
import com.xenyaa.videoshot.ui.common.VsSheetHeader
import com.xenyaa.videoshot.ui.common.VsTextField
import com.xenyaa.videoshot.ui.theme.AppTheme

/** 各張的值不一致時的佔位字樣（同 `VsTextField` 的 mixedPlaceholder）。 */
private const val MIXED = "〈多個值〉"

/**
 * 取圖第三步與照片編輯抽屜的地點選擇器（規格第五節第三步的欄位表）：搜尋框（已選的地點放在框裡）＋一列一個地點（單選）。
 * 打的字不在清單裡時，最上面多一列「新增「某某」」；鍵盤的完成鍵也一樣（打的字跟既有地點只差大小寫時選既有的）。
 *
 * **動過才送**：選的跟起始值一樣就當沒動過，按【確定】只關抽屜 —— 全選後打開看一眼就按確定，不能把各張不同的地點洗成一樣。
 * 沒選地點時【確定】不能按：多個值時起始是沒選；要清掉地點按【清除】。
 */
@Composable
internal fun PlacePickerSheet(
    field: Common<String?>,
    count: Int?,
    suggestions: List<String>,
    onConfirm: (DetailsPatch) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = (field as? Common.One<String?>)?.value?.takeIf { it.isNotBlank() }
    var selected by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    fun pick(raw: String) {
        val name = raw.trim()
        if (name.isNotEmpty()) selected = existing(name, suggestions) ?: name
        query = ""
    }
    PickerSheet(
        title = "地點",
        count = count,
        canClear = field.hasAnyValue(),
        canConfirm = selected != null,
        onClear = { onConfirm(DetailsPatch(place = "")) },
        onConfirm = { selected.let { if (it == initial || it == null) onDismiss() else onConfirm(DetailsPatch(place = it)) } },
        onDismiss = onDismiss,
        list = true,
    ) {
        val mixed = field is Common.Mixed && selected == null
        val rows = remember(suggestions, selected, query) {
            listOfNotNull(selected?.takeIf { it !in suggestions }) + suggestions.matching(query)
        }
        OptionList(
            selected = listOfNotNull(selected),
            kind = ChipKind.PLACE,
            query = query,
            onQuery = { query = it },
            onRemove = { selected = null },
            placeholder = if (mixed) MIXED else "搜尋或新增地點",
            mixedPlaceholder = mixed,
            create = query.trim().takeIf { it.isNotEmpty() && existing(it, rows) == null },
            onCreate = ::pick,
            // 鍵盤完成鍵只選「只差大小寫」的既有地點，其他情況只收鍵盤：很多人按完成鍵只是要收鍵盤，
            // 打到一半的字（「礁」）不能就這樣變成新地點、蓋掉原本的值；要新地點點「新增「某某」」那一列
            onDone = {
                existing(query.trim(), suggestions)?.let(::pick)
                keyboard?.hide()
            },
            rows = rows,
            isSelected = { it == selected },
            onRowClick = ::pick,
            single = true,
        )
    }
}

/**
 * 標籤選擇器：搜尋框（已選的標籤放在框裡，點 ✕ 拿掉）＋一列一個標籤（多選，點了加入或拿掉）。
 * 打的字不在清單裡時，最上面多一列「新增「某某」」；鍵盤的完成鍵也一樣。新加的標籤排在清單最前面、已勾選。
 * 【確定】＝**整組取代**勾選那幾張的標籤。新打的標籤當成「其他」（不另外問種類）。
 * 沒有任何標籤時【確定】不能按（多個值時起始是空的、顯示〈多個值〉）；要清掉標籤按【清除】。
 */
@Composable
internal fun TagPickerSheet(
    field: Common<List<String>>,
    count: Int?,
    suggestions: List<String>,
    onConfirm: (DetailsPatch) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = (field as? Common.One<List<String>>)?.value.orEmpty()
    var tags by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    fun add(raw: String) {
        val name = raw.trim()
        if (name.isNotEmpty()) tags = normalizeTags(tags + (existing(name, suggestions + tags) ?: name))
        query = ""
    }
    PickerSheet(
        title = "標籤",
        count = count,
        canClear = field.hasAnyTag(),
        canConfirm = tags.isNotEmpty(),
        onClear = { onConfirm(DetailsPatch(tags = emptyList())) },
        onConfirm = {
            // 「動過」是拿現值跟起始值比：加了又拿掉＝沒動過
            if (normalizeTags(tags) == normalizeTags(initial)) onDismiss() else onConfirm(DetailsPatch(tags = normalizeTags(tags)))
        },
        onDismiss = onDismiss,
        list = true,
    ) {
        val mixed = field is Common.Mixed && tags.isEmpty()
        val rows = remember(suggestions, tags, query) {
            tags.filter { it !in suggestions }.matching(query) + suggestions.matching(query)
        }
        OptionList(
            selected = tags,
            kind = ChipKind.TAG,
            query = query,
            onQuery = { query = it },
            onRemove = { tag -> tags = tags - tag },
            placeholder = if (mixed) MIXED else "搜尋或新增標籤",
            mixedPlaceholder = mixed,
            create = query.trim().takeIf { it.isNotEmpty() && existing(it, suggestions + tags) == null },
            onCreate = ::add,
            onDone = { add(query) },
            rows = rows,
            isSelected = { it in tags },
            onRowClick = { tag -> if (tag in tags) tags = tags - tag else add(tag) },
        )
    }
}

/** 名單裡跟 [name] 只差大小寫的那一個（沒有就 null）：打「coser」選到既有的「Coser」，不另外建一個 */
private fun existing(name: String, names: List<String>): String? = names.firstOrNull { it.equals(name, ignoreCase = true) }

/** 依搜尋字過濾（前後空白去掉、不分大小寫；只有空白＝不過濾） */
private fun List<String>.matching(query: String): List<String> {
    val q = query.trim()
    return if (q.isEmpty()) this else filter { it.contains(q, ignoreCase = true) }
}

/** 地點與標籤選擇器共用的選單：搜尋框 → 新增列（有的話）→ 一列一個選項 */
@Composable
private fun ColumnScope.OptionList(
    selected: List<String>,
    kind: ChipKind,
    query: String,
    onQuery: (String) -> Unit,
    onRemove: (String) -> Unit,
    placeholder: String,
    mixedPlaceholder: Boolean,
    create: String?,
    onCreate: (String) -> Unit,
    onDone: () -> Unit,
    rows: List<String>,
    isSelected: (String) -> Boolean,
    onRowClick: (String) -> Unit,
    single: Boolean = false,
) {
    VsPickerSearchBox(
        selected = selected,
        kind = kind,
        query = query,
        onQuery = onQuery,
        onRemove = onRemove,
        placeholder = placeholder,
        modifier = Modifier.padding(horizontal = AppTheme.spacing.s4),
        mixedPlaceholder = mixedPlaceholder,
        onDone = onDone,
    )
    LazyColumn(Modifier.weight(1f, fill = false)) {
        // key 加前綴：有個標籤剛好叫「create」時，新增列跟它的 key 不能撞（重複的 key 會閃退）
        if (create != null) item(key = "create:") { VsCreateOptionRow(create, { onCreate(create) }) }
        items(rows, key = { "option:$it" }) { name ->
            VsOptionRow(name, kind, isSelected(name), { onRowClick(name) }, single = single, query = query)
        }
    }
}

/**
 * 描述選擇器：多行輸入框。改過才送；輸入框沒有字時【確定】不能按（多個值時起始是空的、顯示〈多個值〉），要清掉描述按【清除】。
 */
@Composable
internal fun DescriptionPickerSheet(
    field: Common<String?>,
    count: Int?,
    onConfirm: (DetailsPatch) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = (field as? Common.One<String?>)?.value.orEmpty()
    var input by remember { mutableStateOf(initial) }
    PickerSheet(
        title = "描述",
        count = count,
        canClear = field.hasAnyValue(),
        canConfirm = input.isNotBlank(),
        onClear = { onConfirm(DetailsPatch(description = "")) },
        onConfirm = { if (input.trim() == initial.trim()) onDismiss() else onConfirm(DetailsPatch(description = input)) },
        onDismiss = onDismiss,
    ) {
        VsTextField(
            value = input,
            onValueChange = { input = it },
            placeholder = if (field is Common.Mixed) MIXED else null,
            mixedPlaceholder = field is Common.Mixed,
            semanticLabel = "描述",
            lines = 3,
        )
    }
}

/**
 * 日期選擇器（照片 Lightbox 長按日期）。日期一定有值，沒有【清除】；選回原本那天＝沒動過，只關抽屜。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DatePickerSheet(
    initial: String,
    onConfirm: (DetailsPatch) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = eventDateToUtcMillis(initial))
    PickerSheet(
        title = "時間",
        count = null,
        canClear = false,
        canConfirm = state.selectedDateMillis != null,
        onClear = null,
        onConfirm = {
            val picked = state.selectedDateMillis?.let { eventDateFromUtcMillis(it) }
            if (picked == null || picked == initial) onDismiss() else onConfirm(DetailsPatch(eventDate = picked))
        },
        onDismiss = onDismiss,
    ) {
        DatePicker(state, title = null, headline = null, showModeToggle = false)
    }
}

/**
 * 選擇器共用的外框：標題「地點 · 套用到已勾選的 N 張」（[count] 為 null＝只有一張，標題只寫欄位名）、
 * 可捲動的內容、底部【清除】【確定】（[onClear] 為 null＝沒有【清除】）。
 * 鍵盤開著時整塊被頂上去（`imePadding`），按鈕不會被蓋住。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerSheet(
    title: String,
    count: Int?,
    canClear: Boolean,
    canConfirm: Boolean,
    onClear: (() -> Unit)?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    list: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    VsBottomSheet(onDismissRequest = onDismiss) {
        VsSheetHeader(if (count == null) title else "$title · 套用到已勾選的 $count 張")
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(top = AppTheme.spacing.s3, bottom = AppTheme.spacing.s5),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.s3),
        ) {
            // 選單（list）自己用 LazyColumn 捲、每一列自己有左右內距；其他（描述、日期）整塊捲、加左右內距
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .then(if (list) Modifier else Modifier.padding(horizontal = AppTheme.spacing.s4).verticalScroll(rememberScrollState())),
                verticalArrangement = Arrangement.spacedBy(if (list) AppTheme.spacing.s2 else AppTheme.spacing.s3),
                content = content,
            )
            Row(Modifier.padding(horizontal = AppTheme.spacing.s4), horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2)) {
                if (onClear != null) {
                    VsButton("清除", onClick = onClear, modifier = Modifier.weight(1f), variant = ButtonVariant.Secondary, enabled = canClear)
                }
                VsButton("確定", onClick = onConfirm, modifier = Modifier.weight(2f), enabled = canConfirm)
            }
        }
    }
}

/** 勾選的那幾張至少一張有值（【清除】才有東西可清）。 */
private fun Common<String?>.hasAnyValue(): Boolean = when (this) {
    is Common.One -> !value.isNullOrBlank()
    Common.Mixed -> true
    Common.None -> false
}

private fun Common<List<String>>.hasAnyTag(): Boolean = when (this) {
    is Common.One -> value.isNotEmpty()
    Common.Mixed -> true
    Common.None -> false
}
