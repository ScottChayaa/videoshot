package com.xenyaa.videoshot.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.xenyaa.videoshot.ui.common.ButtonVariant
import com.xenyaa.videoshot.ui.common.ChipKind
import com.xenyaa.videoshot.ui.common.ChipSize
import com.xenyaa.videoshot.ui.common.VsCreateOptionRow
import com.xenyaa.videoshot.ui.common.VsOptionRow
import com.xenyaa.videoshot.ui.common.VsPickerSearchBox
import com.xenyaa.videoshot.ui.common.VsSkeletonArea
import com.xenyaa.videoshot.ui.common.VsSkeletonBlock
import com.xenyaa.videoshot.ui.common.VsSheetHeader
import com.xenyaa.videoshot.ui.common.VsTextAction
import com.xenyaa.videoshot.ui.common.PillStyle
import com.xenyaa.videoshot.ui.common.TopBarNav
import com.xenyaa.videoshot.ui.common.TopBarTitle
import com.xenyaa.videoshot.ui.common.TopBarIconButton
import com.xenyaa.videoshot.ui.common.VsActionDock
import com.xenyaa.videoshot.ui.common.VsBottomNav
import com.xenyaa.videoshot.ui.common.VsButton
import com.xenyaa.videoshot.ui.common.VsIconButton
import com.xenyaa.videoshot.ui.common.VsEmptyState
import com.xenyaa.videoshot.ui.common.VsFieldButton
import com.xenyaa.videoshot.ui.common.VsListRow
import com.xenyaa.videoshot.ui.common.VsNeonFrame
import com.xenyaa.videoshot.ui.common.VsSelectedBadge
import com.xenyaa.videoshot.ui.common.VsUnselectedBadge
import com.xenyaa.videoshot.ui.common.VsRadioRow
import com.xenyaa.videoshot.ui.common.VsSelectField
import com.xenyaa.videoshot.ui.common.VsSettingDivider
import com.xenyaa.videoshot.ui.common.VsSettingGroup
import com.xenyaa.videoshot.ui.common.VsSettingNote
import com.xenyaa.videoshot.ui.common.VsStepper
import com.xenyaa.videoshot.ui.common.VsStepIndicator
import com.xenyaa.videoshot.ui.common.VsTagChip
import com.xenyaa.videoshot.ui.common.VsTextField
import com.xenyaa.videoshot.ui.common.VsToolbarPill
import com.xenyaa.videoshot.ui.common.VsTopBar
import com.xenyaa.videoshot.ui.common.VsUnderlineTabs
import com.xenyaa.videoshot.ui.icons.VsIcons
import com.xenyaa.videoshot.ui.shell.Tab
import com.xenyaa.videoshot.ui.theme.AppTheme

/**
 * 元件總覽頁（開發測試版專用，計畫 15A Task 8）：每個共用元件的每種狀態各擺一份，
 * 實機上逐張對照原型樣式表。用 `Column` ＋ `verticalScroll` 而不是 `LazyColumn`，
 * 讓每一區都一定被組合出來（測試要斷言每區標題都在）。
 * 互動範例各自帶本機狀態，可以在實機上點點看。
 */
@Composable
fun ComponentCatalog(modifier: Modifier = Modifier, topBarActions: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxSize().background(AppTheme.colors.bg).statusBarsPadding()) {
        VsTopBar("元件總覽", actions = topBarActions)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(
                Modifier.fillMaxWidth().padding(AppTheme.spacing.s4),
                verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.s4),
            ) {
                PaletteSection()
                PhotoMarkSection()
                TopBarSection()
                BottomNavSection()
                ChipSection()
                OptionListSection()
                ButtonSection()
                ListRowSection()
                EmptyStateSection()
                StepSection()
                TextFieldSection()
                TabsPillsHintSection()
                SelectFieldSection()
            }
            // 設定群組是滿版（上下 1dp 分隔線），放在 16dp 內距的 Column 之外
            SettingSection()
            DockSection()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = AppTheme.colors.textDim,
    )
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2)) {
        SectionTitle(title)
        content()
    }
}

// 目前色系的主要顏色（右上角調色盤調主色時跟著換）
@Composable
private fun PaletteSection() = Section("配色") {
    val c = AppTheme.colors
    val swatches = listOf(
        "底色" to c.bg, "卡片" to c.surface, "文字" to c.text, "次要字" to c.textDim,
        "主色" to c.accent, "淡底" to c.accentWeak, "地點標籤" to c.kind, "已選" to c.selectedMark,
        "刪除" to c.danger, "完成" to c.doneMark, "分隔線" to c.border, "頭像" to c.hero2,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2)) {
        for ((name, color) in swatches) {
            Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().height(40.dp)
                        .background(color, RoundedCornerShape(AppTheme.radii.sm))
                        .border(1.dp, c.border, RoundedCornerShape(AppTheme.radii.sm)),
                )
                Text(name, style = MaterialTheme.typography.bodySmall, color = c.text, textAlign = TextAlign.Center)
                Text(
                    "#%06X".format(color.toArgb() and 0xFFFFFF),
                    style = MaterialTheme.typography.bodySmall, color = c.textFaint,
                )
            }
        }
    }
}

/** 假照片：幾種顏色的漸層，看徽章與外框疊在照片上的樣子。 */
private val FakePhotos = listOf(
    0xFF3D6B8F to 0xFF9CC3D6, 0xFF7A5C3A to 0xFFE0B77E, 0xFF2F5A3A to 0xFFA8CF8A,
    0xFF6A3A5C to 0xFFE49AB5, 0xFF8D6A2F to 0xFFF2D58A, 0xFF40404A to 0xFFA5A5B2,
    0xFF5A2F2F to 0xFFE0907A, 0xFF2E3F69 to 0xFFC2C9EF, 0xFF283040 to 0xFF7C8AA8,
).map { (a, b) -> Brush.linearGradient(listOf(Color(a), Color(b))) }

// 取圖第二步縮圖牆：已選徽章、沒選的空圈（照片頁多選）、播放中那一格的流光框
@Composable
private fun PhotoMarkSection() = Section("縮圖上的標記") {
    Column(Modifier.fillMaxWidth(0.6f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        for (r in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            for (col in 0 until 3) {
                val i = r * 3 + col
                Box(Modifier.weight(1f).aspectRatio(1f).background(FakePhotos[i])) {
                    when (i) {
                        0, 5 -> VsSelectedBadge(Modifier.align(Alignment.TopStart))
                        2 -> VsUnselectedBadge(Modifier.align(Alignment.TopStart))
                        4 -> VsNeonFrame(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBarSection() = Section("頂欄") {
    VsTopBar("相簿")
    VsTopBar(
        "加勒比海",
        nav = TopBarNav.Back(onClick = {}),
        actions = {
            TopBarIconButton(VsIcons.Edit, "編輯", onClick = {})
            TopBarIconButton(VsIcons.Trash, "刪除", onClick = {})
        },
    )
    VsTopBar("貼網址", nav = TopBarNav.Close(onClick = {}), titleStyle = TopBarTitle.Small)
    VsTopBar("照片", divider = false) {
        TopBarIconButton(VsIcons.Filter, "依地點與標籤篩選", onClick = {})
        TopBarIconButton(VsIcons.Calendar, "依時間篩選", onClick = {})
    }
    VsTopBar("照片（篩選中）", divider = false) {
        TopBarIconButton(VsIcons.Filter, "依地點與標籤篩選", onClick = {}, active = true, badgeCount = 3)
        TopBarIconButton(VsIcons.Filter, "依地點與標籤篩選", onClick = {}, active = true, badgeCount = 12)
        TopBarIconButton(VsIcons.Calendar, "依時間篩選", onClick = {}, active = true)
    }
}

@Composable
private fun BottomNavSection() = Section("底部導覽") {
    var home by remember { mutableStateOf(Tab.HOME) }
    VsBottomNav(current = home, onSelect = { home = it }, accountInitial = null)
    var account by remember { mutableStateOf(Tab.ACCOUNT) }
    VsBottomNav(current = account, onSelect = { account = it }, accountInitial = 'S')
    // 剪輯格的紅點：已完成、等著開始取圖的個數（1～9 照寫，超過 9 寫 9+）
    var withBadge by remember { mutableStateOf(Tab.CLIP) }
    VsBottomNav(current = withBadge, onSelect = { withBadge = it }, accountInitial = null, clipBadge = 3)
    VsBottomNav(current = withBadge, onSelect = { withBadge = it }, accountInitial = 'S', clipBadge = 12)
}

@Composable
private fun ChipSection() = Section("標籤小膠囊") {
    val s2 = AppTheme.spacing.s2
    FlowRow(horizontalArrangement = Arrangement.spacedBy(s2), verticalArrangement = Arrangement.spacedBy(s2)) {
        VsTagChip("加勒比海", ChipKind.PLACE)
        VsTagChip("夜潛", ChipKind.TAG)
    }
    var picked by remember { mutableStateOf(true) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(s2), verticalArrangement = Arrangement.spacedBy(s2)) {
        VsTagChip("夜潛", ChipKind.TAG, selected = picked, isToggle = true, onClick = { picked = !picked })
        VsTagChip("加勒比海", ChipKind.PLACE, count = 12)
        VsTagChip("阿明", ChipKind.TAG, selected = true, count = 3)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(s2), verticalArrangement = Arrangement.spacedBy(s2)) {
        VsTagChip("加勒比海", ChipKind.PLACE, size = ChipSize.Mini)
        VsTagChip("夜潛", ChipKind.TAG, size = ChipSize.Mini)
    }
    // 可點的迷你小膠囊（首頁月份標籤）：外觀維持迷你，觸控區 44dp
    var miniPicked by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(s2), verticalArrangement = Arrangement.spacedBy(s2)) {
        VsTagChip("加勒比海", ChipKind.PLACE, size = ChipSize.Mini, selected = miniPicked, isToggle = true, onClick = { miniPicked = !miniPicked })
        VsTagChip("夜潛", ChipKind.TAG, size = ChipSize.Mini, onClick = {})
    }
    // 任意形狀的骨架屏（取圖精靈續做時的縮圖牆、抽屜）：區域裡排灰塊，亮光整區掃過
    VsSkeletonArea(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2)) {
            VsSkeletonBlock(Modifier.size(width = 160.dp, height = 14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                repeat(4) { VsSkeletonBlock(Modifier.weight(1f).aspectRatio(1f), shape = RectangleShape) }
            }
        }
    }
    // 底部抽屜的標題列：右邊有沒有按鈕都一樣高
    VsSheetHeader("篩選") { VsTextAction("清除", onClick = {}) }
    VsSheetHeader("篩選（沒有勾選）") { VsTextAction("清除", onClick = {}, enabled = false) }
    VsSheetHeader("只顯示這個月以前")
}

// 選單（篩選、地點與標籤挑選器）：一列一個選項、搜尋框裡放已選的膠囊
@Composable
private fun OptionListSection() = Section("選單") {
    VsPickerSearchBox(emptyList(), ChipKind.PLACE, "", {}, {}, placeholder = "搜尋地點")
    VsPickerSearchBox(listOf("美國", "廣西"), ChipKind.PLACE, "加勒", {}, {}, placeholder = "搜尋地點")
    VsPickerSearchBox(emptyList(), ChipKind.TAG, "", {}, {}, placeholder = "〈多個值〉", mixedPlaceholder = true)
    Column(Modifier.background(AppTheme.colors.surface)) {
        VsCreateOptionRow("宜蘭", onClick = {})
        VsOptionRow("南寧", ChipKind.PLACE, selected = false, onClick = {})
        VsOptionRow("美國", ChipKind.PLACE, selected = true, onClick = {})
        VsOptionRow("加勒比海無人島", ChipKind.PLACE, selected = false, onClick = {}, query = "加勒")
        VsOptionRow("佛羅里達（單選）", ChipKind.PLACE, selected = true, onClick = {}, single = true)
        VsOptionRow("松鼠", ChipKind.TAG, selected = true, onClick = {})
    }
}

@Composable
private fun ButtonSection() = Section("按鈕") {
    VsButton("下一步", onClick = {}, variant = ButtonVariant.Primary)
    VsButton("取消", onClick = {}, variant = ButtonVariant.Secondary)
    VsButton("稍後再說", onClick = {}, variant = ButtonVariant.Quiet)
    VsButton("刪除這張收藏", onClick = {}, variant = ButtonVariant.Danger)
    VsButton("刪除這些收藏", onClick = {}, variant = ButtonVariant.DangerQuiet)
    VsButton("下一步", onClick = {}, enabled = false)
    VsButton("新增圖片", onClick = {}, icon = VsIcons.Plus)
    Row(horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s3)) {
        VsIconButton(VsIcons.ImagesCheck, "全選", onClick = {})
        VsIconButton(VsIcons.Scissors, "截圖", onClick = {})
        VsIconButton(VsIcons.Scissors, "截圖", onClick = {}, enabled = false)
    }
    VsButton("完成", onClick = {}, dimmed = true)
    VsButton("新增剪輯", onClick = {}, compact = true)
    Row {
        VsFieldButton(VsIcons.ImagesCheck, "全選", onClick = {})
        VsFieldButton(VsIcons.Calendar, "時間", onClick = {}, done = true)
        VsFieldButton(VsIcons.MapPin, "地點", onClick = {}, done = false)
        VsFieldButton(VsIcons.Tag, "標籤", onClick = {}, done = false)
        VsFieldButton(VsIcons.Notes, "描述", onClick = {}, enabled = false)
    }
}

@Composable
private fun ListRowSection() = Section("清單列") {
    var clicks by remember { mutableIntStateOf(0) }
    VsListRow(
        "備份（雲）",
        subtitle = if (clicks == 0) "上次備份：剛剛" else "點了 $clicks 次",
        icon = VsIcons.Cloud,
        onClick = { clicks++ },
    )
    VsListRow("刪除全部資料", icon = VsIcons.Trash, danger = true, onClick = {})
    VsListRow("版本", subtitle = "不可點的資訊列")
}

@Composable
private fun EmptyStateSection() = Section("空狀態") {
    VsEmptyState(
        "還沒有任何收藏，先貼一個 YouTube 網址開始挑畫面",
        icon = VsIcons.ImagePlus,
        actionText = "開始取圖",
        onAction = {},
    )
    VsEmptyState(
        "沒有符合的結果",
        icon = VsIcons.Search,
        secondary = "換個條件再試試",
        actionText = "清除條件",
        onAction = {},
        actionVariant = ButtonVariant.Secondary,
    )
}

@Composable
private fun StepSection() = Section("步驟條") {
    val steps = listOf("貼網址", "挑畫面", "填資料") // 元件自己會加「1. 」編號
    VsStepIndicator(steps, current = 0)
    VsStepIndicator(steps, current = 1, onStepClick = {})
    VsStepIndicator(steps, current = 2, onStepClick = {})
    VsStepIndicator(steps, current = 0, furthest = 2, onStepClick = {}) // 已到達過第 3 步，回到第 1 步後可以往後跳
}

@Composable
private fun TextFieldSection() = Section("輸入欄") {
    var place by remember { mutableStateOf("") }
    VsTextField(
        place, { place = it }, label = "地點", placeholder = "例如：加勒比海",
        supporting = "留空就不寫入",
    )
    var title by remember { mutableStateOf("2026/10/20～10/27") }
    VsTextField(title, { title = it }, label = "標題", required = true) // 必填：標籤後面主色「*」
    var dense by remember { mutableStateOf("加勒比海") }
    VsTextField(dense, { dense = it }, label = "地點", labelAccent = true)
    VsTextField(
        "", {}, label = "描述", placeholder = "〈多個值〉", mixedPlaceholder = true,
    )
    var bad by remember { mutableStateOf("12:99") }
    VsTextField(bad, { bad = it }, label = "時間", isError = true, supporting = "格式不對，請輸入 mm:ss")
    var q by remember { mutableStateOf("") }
    VsTextField(q, { q = it }, placeholder = "用文字描述你要找的畫面", leadingIcon = VsIcons.Search, semanticLabel = "描述")
}

@Composable
private fun TabsPillsHintSection() {
    Section("底線分頁") {
        var selected by remember { mutableIntStateOf(0) }
        VsUnderlineTabs(listOf("標籤與地點", "用文字描述"), selected, onSelect = { selected = it })
    }
    Section("工具列小按鈕") {
        val s2 = AppTheme.spacing.s2
        var on by remember { mutableStateOf(false) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(s2), verticalArrangement = Arrangement.spacedBy(s2)) {
            VsToolbarPill("全選", onClick = {})
            VsToolbarPill("隱藏相似", onClick = { on = !on }, icon = VsIcons.Filter, selected = on, isToggle = true)
            VsToolbarPill("已選取", onClick = {}, selected = true, isToggle = true)
            VsToolbarPill("清除", onClick = {}, style = PillStyle.Quiet)
            VsToolbarPill("停用", onClick = {}, enabled = false)
        }
    }
}

@Composable
private fun FullWidthTitle(text: String) {
    Row(Modifier.padding(horizontal = AppTheme.spacing.s4, vertical = AppTheme.spacing.s2)) { SectionTitle(text) }
}

@Composable
private fun SelectFieldSection() = Section("下拉欄位") {
    var picks by remember { mutableIntStateOf(0) }
    val months = listOf("全部日期", "2026 年 9 月", "2026 年 8 月")
    VsSelectField("時間", months[picks % months.size], onClick = { picks++ })
}

@Composable
private fun SettingSection() {
    var strength by remember { mutableIntStateOf(1) }
    var after by remember { mutableIntStateOf(10) }
    FullWidthTitle("設定群組")
    VsSettingGroup(title = "取圖") {
        VsListRow("過濾相似強度", subtitle = "中", icon = VsIcons.Sliders, onClick = {})
        VsSettingDivider()
        VsListRow("版本", subtitle = "不可點的資訊列")
    }
    VsSettingNote("這是群組下方的說明文字，字 15、淺色。")
    FullWidthTitle("單選列")
    VsSettingGroup(title = "過濾相似強度") {
        listOf("低" to "保留多一點，之後自己刪", "中" to "每 3 張留 1", "高" to "只留差異大的").forEachIndexed { i, (name, sub) ->
            if (i > 0) VsSettingDivider()
            VsRadioRow(name, selected = strength == i, onSelect = { strength = i }, subtitle = sub)
        }
    }
    FullWidthTitle("步進器")
    VsSettingGroup {
        VsListRow("往後秒數", trailing = { VsStepper(after, { after = it }, 0..30, label = "往後秒數") }, mergeSemantics = false)
        VsSettingDivider()
        VsListRow("已到上限", trailing = { VsStepper(30, {}, 0..30, label = "上限範例") }, mergeSemantics = false)
    }
}

@Composable
private fun DockSection() {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = AppTheme.spacing.s4, vertical = AppTheme.spacing.s2)) { SectionTitle("底部動作列") }
        VsActionDock(status = { Text("已選 3 張") }) {
            VsButton("下一步", onClick = {})
        }
    }
}
