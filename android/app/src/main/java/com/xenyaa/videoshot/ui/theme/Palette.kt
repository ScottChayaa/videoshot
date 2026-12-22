package com.xenyaa.videoshot.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 一個色系的全部顏色。
 *
 * 欄位名綁**語意**不綁顏色 —— `danger` 而不是 `red`。這是「紅色只用在破壞性動作」（手冊 §零）
 * 能在換色系之後仍然成立的原因：畫面寫的是「這個動作是破壞性的」，不是「這裡塗紅色」。
 *
 * 少填一個欄位就編譯不過，所以新增色系不可能漏掉某個狀態色。
 * 色值的來源是 `mockups/uiux-v2/styles.css`，那份 CSS 仍然是視覺參考。
 */
@Immutable
data class Palette(
    // ── 底層 ──
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val border: Color,
    val borderStrong: Color,

    // ── 文字（三階）──
    val text: Color,
    val textDim: Color,
    /** 只用在卡片（surface）上的極次要資訊；放在 bg 上會過不了 AA。 */
    val textFaint: Color,

    // ── 主色系 ──
    val accent: Color,
    /** 主色上面的字。 */
    val accentInk: Color,
    val accentWeak: Color,
    val accentLine: Color,

    // ── 副色系（帳號頁 hero 漸層，階段 11 會用到）──
    val hero1: Color,
    val hero2: Color,

    // ── 語意色 ──
    val danger: Color,
    /** 破壞色上面的字。 */
    val dangerInk: Color,
    val dangerWeak: Color,
    val warn: Color,
    val warnWeak: Color,
    val ok: Color,
    val okWeak: Color,

    // ── 覆蓋層（半透明，不參與對比檢查）──
    val overlay: Color,
    val scrim: Color,
    /** Lightbox 的底。**必須不透明**（規格第六節）。 */
    val lightboxBg: Color,
    val focusRing: Color,

    // ── 種類 ──
    /**
     * 地點與標籤小膠囊的圖示色（兩者同色，靠地圖針／`#` 分辨）。
     * 2026-12-20 從固定的 `KindColors` 移進色系：地點與標籤同色後已不是「辨識種類」的編碼，跟著色系走才配得起來。
     */
    val kind: Color,

    // ── 選取 ──
    /** 已選標記（左上白邊圓＋白勾）的底色。不跟主色走：主色深的色系疊在照片上不明顯。 */
    val selectedMark: Color,
    /** 完成勾勾（取圖第三步底部欄位右上的白勾綠圓）的底色。比 [ok] 亮：只是圖示、不當文字，要的是一眼看到。 */
    val doneMark: Color,

    // ── 播放器 ──
    /** 進度條已播放的部分與把手。畫在影片上，不跟主色走：主色深的色系在影片上會看不見。 */
    val playerProgress: Color,
)

/**
 * 一個「色系」＝一套配色。app 沒有深色模式：開起來就是使用者選的色系，不跟系統的淺色／深色設定走。
 *
 * @param id 存進 DataStore 的識別碼，**不可更動**（改了使用者選過的主題會失效）
 * @param label 設定頁顯示的名稱（階段 11 的帳號頁）
 */
@Immutable
data class ThemeSpec(
    val id: String,
    val label: String,
    val palette: Palette,
)
