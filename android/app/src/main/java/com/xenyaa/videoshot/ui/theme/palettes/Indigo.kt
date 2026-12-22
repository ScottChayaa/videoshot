package com.xenyaa.videoshot.ui.theme.palettes

import androidx.compose.ui.graphics.Color
import com.xenyaa.videoshot.ui.theme.Palette
import com.xenyaa.videoshot.ui.theme.ThemeSpec

/**
 * 預設色系「霧白深海」（2026-12-21 起，依 12/15 定案的錄影鍵 V 與隱私權頁：霧白底＋深海藍字與主色，珊瑚紅只當地點／標籤圖示；
 * 之前是中性灰階＋炭黑主色、「夕陽海灘」的深海藍、更早是靛藍）。範例頁 `mockups/palette/brand-2026-12.html`。
 * 檔名與 `id` 沿用靛藍時代的 `indigo`（`id` 存在 DataStore，不可改）。
 *
 * **要新增別的色系就複製這個檔案改色值**，然後在 `Palettes.ALL` 裡多列一行 —— 其他地方都不必動。
 */
private val Colors = Palette(
    // 霧白底、薰衣草灰的線（同隱私權頁的 --mist／--sand）
    bg = Color(0xFFF5F4F9),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFFAF9FC),
    border = Color(0xFFE3E1EC),
    borderStrong = Color(0xFFC9C6D6),

    // 深海藍的字（對底色 12.9:1），次要字同隱私權頁的 --muted
    text = Color(0xFF1E2A4A),
    textDim = Color(0xFF4A4F68),
    textFaint = Color(0xFF646880),

    // 主色＝深海藍（logo 底色）
    accent = Color(0xFF1E2A4A),
    accentInk = Color(0xFFFFFFFF),
    accentWeak = Color(0xFFE8E7F1),
    accentLine = Color(0xFFB9B7CC),

    // 帳號頁頭像：深海藍 → 深紫，同 logo 底色（頭像上是白色字母）
    hero1 = Color(0xFF1E2A4A),
    hero2 = Color(0xFF3B1F4F),

    danger = Color(0xFFC62B48),
    dangerInk = Color(0xFFFFFFFF),
    dangerWeak = Color(0xFFF9EAED),
    warn = Color(0xFFCD393C),
    warnWeak = Color(0xFFFAF0DC),
    ok = Color(0xFF0F7B55),
    okWeak = Color(0xFFE2EFEB),

    overlay = Color(0x6B1E2A4A),
    scrim = Color(0x9E000000),
    lightboxBg = Color(0xFF0A0A0B),
    focusRing = Color(0x8C1E2A4A),

    // 地點／標籤圖示＝珊瑚紅（logo 錄影鍵在淺底的顏色；圖示對卡片 3.6:1）
    kind = Color(0xFFE8590C),
    // 已選的勾＝亮藍（iOS 系統藍）：跟主色同色的深海藍疊在暗照片上看不見
    selectedMark = Color(0xFF0A84FF),
    doneMark = Color(0xFF16A34A),
    playerProgress = Color(0xFFFFFFFF),
)

val Indigo = ThemeSpec(id = "indigo", label = "霧白深海（預設）", palette = Colors)
