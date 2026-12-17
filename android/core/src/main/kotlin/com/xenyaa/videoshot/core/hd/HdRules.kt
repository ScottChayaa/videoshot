package com.xenyaa.videoshot.core.hd

/** 短邊不超過 720 的畫質，由高到低（YouTube 的畫質名稱以短邊命名，直式影片也一樣） */
private val HD_QUALITY_ORDER = listOf("hd720", "large", "medium", "small", "tiny")

/**
 * 720p 大圖要固定的畫質：這支影片有的畫質裡，短邊不超過 720 的最高一級（規格第七節「截圖工作」）；
 * 影片最高只有 480p 就是 480p。一個都對不上回 null，交給 YouTube 自己挑
 */
fun pickHdQuality(available: List<String>): String? = HD_QUALITY_ORDER.firstOrNull { it in available }
