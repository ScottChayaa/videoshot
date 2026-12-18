package com.xenyaa.videoshot.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.xenyaa.videoshot.ui.common.VsBottomSheet
import com.xenyaa.videoshot.ui.common.VsButton
import com.xenyaa.videoshot.ui.common.VsSheetHeader
import com.xenyaa.videoshot.ui.theme.AppTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 冷卻停到幾點（冷卻最長到隔天 0 點）：今天只寫時間（[todayLabel] 時寫「今天」），
 * 明天加「明天」，其他（例如改過時鐘）寫日期
 */
internal fun formatHdUntil(sec: Long, todayLabel: Boolean, today: LocalDate = LocalDate.now()): String {
    val at = Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault())
    val time = at.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (at.toLocalDate()) {
        today -> if (todayLabel) "今天 $time" else time
        today.plusDays(1) -> "明天 $time"
        else -> at.format(DateTimeFormatter.ofPattern("M/d HH:mm"))
    }
}

/**
 * 被 YouTube 擋住時的說明（規格第七節「被擋住時的說明」）：Lightbox 提示條的【說明】與帳號頁暫停那一行共用。
 * 只講三件事、寫出下次重試時間；不教使用者去 YouTube 通過驗證。文案與用抽屜 scott 2026-12-18 定稿
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HdBlockedHelpSheet(untilSec: Long, nowSec: Long, onDismiss: () -> Unit) {
    val retry = if (untilSec > nowSec) {
        "app 會自己再試（下次重試：${formatHdUntil(untilSec, todayLabel = true)}），你不用做任何事"
    } else {
        "app 馬上會再試，你不用做任何事"
    }
    VsBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = AppTheme.spacing.s5)) {
            VsSheetHeader("YouTube 暫時限制連線")
            Column(
                Modifier.fillMaxWidth().padding(horizontal = AppTheme.spacing.s4, vertical = AppTheme.spacing.s3),
                verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.s3),
            ) {
                listOf(
                    "清楚的大圖要從 YouTube 影片截取；短時間內開了比較多影片，被 YouTube 暫時限制",
                    retry,
                    "已經存好的大圖和照片牆不受影響；急著看可以用【⋯】→【以 YouTube 開啟】",
                ).forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.text) }
            }
            VsButton("知道了", onDismiss, Modifier.fillMaxWidth().padding(horizontal = AppTheme.spacing.s4))
        }
    }
}
