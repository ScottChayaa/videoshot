package com.xenyaa.videoshot.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.ui.icons.VsIcons
import com.xenyaa.videoshot.ui.theme.AppTheme

/** 選單裡一列的高度：一列一個選項，長輩也點得準 */
val OptionRowHeight = 56.dp

/**
 * 選單的一列：左邊 [kind] 的圖示、中間名稱、右邊勾勾，整列可點。
 * 多選是圓角方形勾勾（核取方塊語意），[single] 單選是圓形（圓鈕語意）；選取時藍底白勾，同相簿多選的勾勾。
 * [query] 不是空白時，名稱裡第一個符合的片段加粗；只靠別名符合時不標
 */
@Composable
fun VsOptionRow(
    name: String,
    kind: ChipKind,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    single: Boolean = false,
    query: String = "",
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = OptionRowHeight)
            .selectable(selected = selected, role = if (single) Role.RadioButton else Role.Checkbox, onClick = onClick)
            .padding(horizontal = AppTheme.spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s3),
    ) {
        Icon(kind.icon, contentDescription = null, tint = kind.color, modifier = Modifier.size(20.dp))
        Text(
            highlighted(name, query),
            style = MaterialTheme.typography.bodyLarge,
            color = AppTheme.colors.text,
            modifier = Modifier.weight(1f),
        )
        CheckMark(selected, single)
    }
}

@Composable
private fun CheckMark(selected: Boolean, single: Boolean) {
    val shape = if (single) CircleShape else RoundedCornerShape(6.dp)
    val colors = AppTheme.colors
    Box(
        Modifier
            .size(24.dp)
            .then(
                if (selected) Modifier.background(colors.selectedMark, shape)
                else Modifier.border(1.5.dp, colors.borderStrong, shape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(VsIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

private fun highlighted(name: String, query: String): AnnotatedString {
    val q = query.trim()
    val at = if (q.isEmpty()) -1 else name.indexOf(q, ignoreCase = true)
    if (at < 0) return AnnotatedString(name)
    return buildAnnotatedString {
        append(name)
        addStyle(SpanStyle(fontWeight = FontWeight.Bold), at, at + q.length)
    }
}

/** 選單最上面的「新增「某某」」：打的字不在清單裡時才出現（篩選沒有這一列，只能選已有的） */
@Composable
fun VsCreateOptionRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = OptionRowHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = AppTheme.spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s3),
    ) {
        Icon(VsIcons.Plus, contentDescription = null, tint = AppTheme.colors.accent, modifier = Modifier.size(20.dp))
        Text(
            "新增「$text」",
            style = MaterialTheme.typography.bodyLarge,
            color = AppTheme.colors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 選單的搜尋框：已選的項目以 [VsRemovableTag] 放在框裡（點了移除），後面接著打字的地方。
 * 沒有已選時左邊是搜尋圖示與 [placeholder]；[mixedPlaceholder] 時提示字斜體（各張的值不一致，同 [VsTextField]）。
 * 鍵盤右下角是「完成」，按了先呼叫 [onDone]（例如把打的字加成新標籤），再收起鍵盤
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VsPickerSearchBox(
    selected: List<String>,
    kind: ChipKind,
    query: String,
    onQuery: (String) -> Unit,
    onRemove: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    mixedPlaceholder: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val shape = RoundedCornerShape(AppTheme.radii.sm)
    var focused by remember { mutableStateOf(false) }
    FlowRow(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppTheme.spacing.field)
            .background(colors.surface, shape)
            .border(1.dp, if (focused) colors.accent else colors.borderStrong, shape)
            .padding(horizontal = AppTheme.spacing.s3),
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        selected.forEach { name -> VsRemovableTag(name, onRemove = { onRemove(name) }, kind = kind) }
        if (selected.isEmpty()) {
            Icon(
                VsIcons.Search,
                contentDescription = null,
                tint = colors.textDim,
                modifier = Modifier.size(20.dp).align(Alignment.CenterVertically),
            )
        }
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 80.dp)
                .heightIn(min = AppTheme.spacing.tap)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = placeholder },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
            singleLine = true,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                onDone?.invoke()
                defaultKeyboardAction(ImeAction.Done)
            }),
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = AppTheme.spacing.tap), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty() && selected.isEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontStyle = if (mixedPlaceholder) FontStyle.Italic else FontStyle.Normal,
                            ),
                            color = if (mixedPlaceholder) colors.textDim else colors.textFaint,
                        )
                    }
                    inner()
                }
            },
        )
    }
}
