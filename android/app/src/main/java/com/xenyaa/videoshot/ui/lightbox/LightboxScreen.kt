package com.xenyaa.videoshot.ui.lightbox

import com.xenyaa.videoshot.core.hd.HD_NEIGHBORS
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import androidx.compose.foundation.background
import android.graphics.BitmapFactory
import androidx.compose.foundation.clickable
import androidx.compose.material3.ripple
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.zoomable
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import com.xenyaa.videoshot.R
import com.xenyaa.videoshot.ui.common.openSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.xenyaa.videoshot.ui.common.ChipKind
import com.xenyaa.videoshot.ui.common.chineseDate
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.ui.icons.VsIcons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.ui.common.ButtonVariant
import com.xenyaa.videoshot.ui.common.VsButton
import com.xenyaa.videoshot.ui.theme.OnDarkColors
import com.xenyaa.videoshot.ui.theme.AppTheme
import com.xenyaa.videoshot.ui.theme.focusRing
import com.xenyaa.videoshot.ui.thumb.ThumbImage
import com.xenyaa.videoshot.ui.thumb.ThumbLoader
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onLongClick
import com.xenyaa.videoshot.wizard.DetailField

/**
 * Lightbox 的動作。`onPlay`／`onAddToFolder` 依賴階段 9／階段 8，
 * 在那兩階段完工前由呼叫端接成「說明還沒做」的 snackbar（見 `AppRoot`）。
 */
data class LightboxActions(
    val onPlay: (ShotRow) -> Unit = {},
    val onAddToFolder: (ShotRow) -> Unit = {},
    /**
     * 【截圖】：影片畫面那一格的原尺寸 JPEG，存到手機相簿（2026-11-16 取代【分享】），回傳存成功沒有。
     * 截不到時給 null。第三個參數是截到時還停在這一張：是的話成功由畫面播動畫；
     * 已經滑走或關掉 Lightbox 時由呼叫端跳「已存到相簿」。失敗都由呼叫端跳提示
     */
    val onCapture: suspend (ShotRow, ByteArray?, Boolean) -> Boolean = { _, _, _ -> false },
    /** 改一個欄位：長按日期／地點、底部【標籤】【描述】各開自己的抽屜（2026-11-14 拿掉【詳細資料】）。 */
    val onEdit: (ShotRow, DetailField) -> Unit = { _, _ -> },
    val onDelete: (ShotRow) -> Unit = {},
)

/**
 * Lightbox 的 720p 大圖與【截圖】（規格第七節「720p 大圖」「截圖工作」）。
 * 正式版由 `AppContainer` 用 `HdLoader`＋`HdCapture` 實作
 */
interface LightboxHd {
    /** 只查記憶體、不讀檔：給一頁的第一幀用 */
    fun peek(shotId: Long): ImageBitmap?

    /** 記憶體或硬碟上的 720p；沒有回 null */
    suspend fun image(shot: ShotRow): ImageBitmap?

    /** 硬碟上有 720p 就先讀進記憶體，滑過去時第一幀就是 720p；不算看過 */
    suspend fun preload(shot: ShotRow)

    /** 停在這一張、它還沒有 720p：請截圖工作截。null＝離開了 */
    fun view(shot: ShotRow?)

    /** 停下那張的前後幾張，近的先：背景補圖的第 2 級；離開時給空 */
    fun neighbors(shots: List<ShotRow>)

    /** 【截圖】：最高畫質的那一格 JPEG；截不到回 null */
    suspend fun screenshot(shot: ShotRow): ByteArray?

    /** 寫好 720p 的照片編號 */
    val written: Flow<Long>

    /** 正在看的那張被 YouTube 擋住的照片編號 */
    val blocked: Flow<Long>

    /** 被擋的提示這次開 app 第一次問回 true，之後都回 false */
    fun takeBlockedNotice(): Boolean

    /** 原片播放、剪輯、取圖開著時暫停截圖工作 */
    fun setPaused(paused: Boolean)

    /** 刪了照片之後清掉記憶體裡的圖：照片編號可能被之後的新照片用到 */
    fun evict(shotId: Long)
}

/** 縮放上限：有 720p 時 3 倍；只有長邊 320 的小圖時 1.5 倍，再大只會更糊 */
private const val HD_MAX_ZOOM = 3f
private const val THUMB_MAX_ZOOM = 1.5f

/** 點兩下放大到的倍數（不超過上限） */
private const val DOUBLE_TAP_ZOOM = 2.5f

/** 720p 拿到之後疊上去的淡入時間 */
private const val HD_FADE_MS = 200

/**
 * 全屏檢視器。
 *
 * **背景不透明**（手冊 §三第一條）——「半透明 0.97」在真機上仍然透得出底層的月份標題，
 * 那會讓人以為自己還在清單上。
 *
 * 上下滑動的範圍是**進來時的清單**（規格第六節）：首頁目前已載入的那一份。
 * 看圖時不顯示第幾張（規格第六節，2026-10-07 決定）；滑到尾端就去載下一頁。
 *
 * 大圖是 320×180 放大置中，全屏會偏軟，這是儲存尺寸的天生限制（規格附錄 A-6）。
 *
 * **系統列的安全區**：`MainActivity` 呼叫了 `enableEdgeToEdge()`，視窗本來就畫到系統列下面，
 * 而 Lightbox 又刻意畫在 `AppShell` 外面（連底部導覽都要蓋掉），所以沒有 `Scaffold` 替它讓開
 * 系統列——上排與下排這兩條**互動用的**列各自用 `statusBarsPadding()`／`navigationBarsPadding()`
 * 讓開，背景（`lightboxBg`）跟中間的大圖不用讓，全螢幕不透明才顧得到手冊 §三第一條。
 */
@Composable
fun LightboxScreen(
    items: List<ShotRow>,
    /** 已載入的清單後面還有沒有下一頁；剩不到 5 張且還有下一頁就先去要。 */
    hasMore: Boolean,
    startIndex: Int,
    loader: ThumbLoader,
    onClose: () -> Unit,
    onLoadMore: () -> Unit,
    onIndexChange: (Int) -> Unit,
    actions: LightboxActions,
    modifier: Modifier = Modifier,
    /** 一張圖的標籤名。讀不到就回空清單，標籤列留白，不擋看圖。 */
    tagsOf: suspend (ShotRow) -> List<String> = { emptyList() },
    /** 就地編輯存檔後遞增：標籤改了但 [ShotRow] 不含標籤、比不出差異，靠它重讀標籤列。 */
    tagsRefreshKey: Int = 0,
    /** 720p 大圖；null＝只看小圖，【截圖】一律截不到 */
    hd: LightboxHd? = null,
    onHdBlocked: () -> Unit = {},
    /** 【截圖】在這裡等結果：要比 Lightbox 活得久，關掉了也要存完（AppRoot 給自己的 scope） */
    captureScope: CoroutineScope = rememberCoroutineScope(),
) {
    if (items.isEmpty()) {
        // 刪到最後一張時會走到這裡（案例 17）
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val pager = rememberPagerState(
        initialPage = startIndex.coerceIn(0, items.lastIndex),
        pageCount = { items.size },
    )

    LaunchedEffect(pager, items.size) {
        snapshotFlow { pager.currentPage }.collect { page ->
            onIndexChange(page)
            // 剩不到 5 張就先去要下一頁，滑動才不會停在「已載入的最後一張」
            if (page >= items.size - 5 && hasMore) onLoadMore()
        }
    }

    // 頂列的「⋯」與底部動作列共用同一張圖，所以在 Column 最上面算一次（Task 10 步驟 3 的備註）
    val shot = items[pager.currentPage.coerceAtMost(items.lastIndex)]
    val currentShot by rememberUpdatedState(shot)
    // 關掉之後【截圖】才回來：只存，不播動畫
    val showing = remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { showing.value = false } }
    val capturingIds = remember { mutableSetOf<Long>() }
    // 【截圖】成功還停在這一張：遞增它，目前那頁先縮回原大小再飛
    var zoomResetTick by remember { mutableIntStateOf(0) }

    // 720p（規格第七節）：停在哪一張就讀那張，沒有就請截圖工作截；前後各一張先讀進記憶體，滑動途中也是 720p。
    // 拖動時不放下手上的截圖（同一支影片停下時接著截），離開時才告訴它不看了。
    // 讀到新的就遞增 hdTick，各頁重新查記憶體
    var hdTick by remember { mutableIntStateOf(0) }
    if (hd != null) {
        val settled = if (pager.isScrollInProgress) null else shot
        LaunchedEffect(hd, settled?.id) {
            if (settled == null) return@LaunchedEffect
            if (hd.image(settled) != null) hdTick++ else hd.view(settled)
            val at = items.indexOfFirst { it.id == settled.id }
            listOfNotNull(items.getOrNull(at - 1), items.getOrNull(at + 1)).forEach { hd.preload(it) }
            hdTick++
            hd.neighbors((1..HD_NEIGHBORS).flatMap { listOfNotNull(items.getOrNull(at - it), items.getOrNull(at + it)) })
        }
        LaunchedEffect(hd) {
            hd.written.collect { id ->
                // 小圖也換了：回照片牆時要重讀
                loader.evict(id)
                if (id == currentShot.id && hd.image(currentShot) != null) hdTick++
            }
        }
        // 正在看的那張被 YouTube 擋住：這次開 app 只跳一次提示條（規格第六節「大圖」第 4 點）。
        // 先比編號再拿旗標，滑走的那張被擋不會用掉這一次
        val blockedCallback by rememberUpdatedState(onHdBlocked)
        LaunchedEffect(hd) {
            hd.blocked.collect { id -> if (id == currentShot.id && hd.takeBlockedNotice()) blockedCallback() }
        }
        DisposableEffect(hd) {
            onDispose {
                hd.view(null)
                hd.neighbors(emptyList())
            }
        }
    }
    var menuOpen by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    var confirmingDelete by remember { mutableStateOf(false) }
    val iconShape = RoundedCornerShape(AppTheme.radii.sm)
    val flight = remember { CaptureFlight() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val haptic = LocalHapticFeedback.current
    val tags by produceState(emptyList<String>(), shot.id, tagsRefreshKey) {
        value = emptyList()
        // 輔助資訊：讀不到就沒有標籤列，不擋看圖
        value = try {
            tagsOf(shot)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            emptyList()
        }
    }

    Box(modifier.fillMaxSize().background(AppTheme.colors.lightboxBg).onGloballyPositioned { origin = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize()) {
            Row(
                // 下緣不留白：標籤列緊貼在頂列下方
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(start = AppTheme.spacing.s2, end = AppTheme.spacing.s2, top = AppTheme.spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 圖示色用 OnDarkColors：Lightbox 底色不隨主題變，前景也不能隨主題變
                IconButton(onClick = onClose, modifier = Modifier.size(AppTheme.spacing.tap).focusRing(iconShape)) {
                    Icon(VsIcons.Back, contentDescription = "返回", tint = OnDarkColors.primary)
                }
                Text(
                    chineseDate(shot.eventDate),
                    // 20sp，跟其他頁面頂欄標題同級（2026-10-12 scott 要求放大，原本 15sp）
                    style = MaterialTheme.typography.titleMedium,
                    color = OnDarkColors.primary,
                    maxLines = 1,
                    modifier = Modifier.onLongPress("修改時間") { actions.onEdit(shot, DetailField.DATE) },
                )
                // 地點小膠囊佔掉日期與「⋯」之間剩下的寬度；名稱太長就在這一格裡左右滑，不換行。
                // 長按整格都算（沒有地點時也長按得到）
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = AppTheme.spacing.tap)
                        .onLongPress("修改地點") { actions.onEdit(shot, DetailField.PLACE) }
                        .padding(start = AppTheme.spacing.s2)
                        .horizontalScroll(remember(shot.id) { ScrollState(0) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    shot.place?.let { OnDarkChip(it, ChipKind.PLACE) }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(AppTheme.spacing.tap).focusRing(iconShape)) {
                        Icon(VsIcons.More, contentDescription = "更多", tint = OnDarkColors.primary)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        // 交給系統開：有裝 YouTube app 就在 app 裡從這張的秒數播，沒有就開瀏覽器
                        DropdownMenuItem(
                            text = { Text("以 YouTube 開啟") },
                            leadingIcon = { Image(painterResource(R.drawable.ic_youtube), contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                uriHandler.openSafely("https://youtu.be/${shot.videoId}?t=${shot.atSec.toInt()}")
                            },
                        )
                        DropdownMenuItem(
                            // 破壞性動作：唯一用 danger 色的地方（手冊 §零第二條）
                            text = { Text("刪除", color = AppTheme.colors.danger) },
                            leadingIcon = { Icon(VsIcons.Trash, contentDescription = null, tint = AppTheme.colors.danger) },
                            onClick = { menuOpen = false; confirmingDelete = true },
                        )
                    }
                }
            }

            // 標籤列：只有一列，放不下就左右滑，不換行。沒有標籤也保留這一列的高度——
            // 滑到有標籤／沒標籤的圖時，大圖才不會跟著上下跳
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = TAG_ROW_MIN_HEIGHT)
                    // 換一張圖就從頭開始，不沿用上一張滑到的位置
                    .horizontalScroll(remember(shot.id) { ScrollState(0) })
                    .padding(horizontal = AppTheme.spacing.s4),
                horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tags.forEach { OnDarkChip(it, ChipKind.TAG) }
            }

            // 大圖跟一次性提示放同一個 Box：提示用 BottomCenter 貼著**這個 Box 的下緣**，
            // 也就是描述／動作列開始的地方，不是螢幕的物理下緣 —— 系統導覽列多高都不會蓋到它。
            // 上緣留一段距離：直的照片撐滿高時才不會緊貼在標籤列下面
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(top = AppTheme.spacing.s4)
                    .onGloballyPositioned { flight.area = it.boundsInRoot() },
            ) {
                // 上下滑換張（2026-10-15 由左右滑改成上下滑）：往上滑＝下一張
                VerticalPager(
                    state = pager,
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = "收藏的大圖" },
                ) { page ->
                    val pageShot = items[page]
                    // 縮放（規格第六節「縮放」）：倍數以等比撐滿大圖區為 1 倍
                    // 720p 在放大途中換上來，上限跟著變、目前的縮放不還原（rememberZoomableState 每次重組都套用新的 zoomSpec）
                    val hasHd = remember(pageShot.id, hdTick) { hd?.peek(pageShot.id) != null }
                    val maxZoom = if (hasHd) HD_MAX_ZOOM else THUMB_MAX_ZOOM
                    // 跟著照片編號記：刪除是就地拔掉那一列，同一頁換成下一張時不能沿用上一張的縮放
                    val zoom = key(pageShot.id) { rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = maxZoom)) }
                    // 圖的寬高比量小圖框：它照圖本身的比例排版，拿不到圖時是 16:9 的預留框；720p 是同一支影片、比例一樣
                    var aspect by remember(pageShot.id) { mutableFloatStateOf(16f / 9f) }
                    zoom.setContentLocation(FitContentLocation(aspect))
                    // 滑走的那頁立刻還原：縮放狀態會被保存，不還原的話滑回來還是放大的
                    if (pager.settledPage != page) {
                        LaunchedEffect(Unit) { zoom.resetZoom(animationSpec = SnapSpec()) }
                    }
                    if (page == pager.currentPage) {
                        LaunchedEffect(zoomResetTick) { if (zoomResetTick > 0) zoom.resetZoom() }
                    }
                    Box(
                        Modifier.fillMaxSize().zoomable(
                            zoom,
                            // 上限比 2.5 倍小（只有小圖）時點兩下放到上限；不取小的話放不到 2.5 倍，就永遠還原不了
                            onDoubleClick = DoubleClickToZoomListener.cycle(minOf(DOUBLE_TAP_ZOOM, maxZoom)),
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        ThumbImage(
                            shot = pageShot,
                            loader = loader,
                            contentDescription = pageShot.description,
                            // Lightbox 不顯示影片秒數（頂列只有日期，2026-10-12 決定），預留圖也不疊
                            showTimeOnPlaceholder = false,
                            // 照圖本身的寬高比完整顯示：直式影片（Shorts）的圖是直的，裁成 16:9 會只剩中間一條
                            fitImageAspect = true,
                            modifier = Modifier.onSizeChanged { if (it.height > 0) aspect = it.width.toFloat() / it.height },
                        )
                        if (hd != null) HdLayer(pageShot.id, hd, hdTick)
                    }
                }
            }

            // 描述跟動作列一起讓開導覽列（手冊 §三第四條的動作分層）：
            // 這個 Column 不在畫面最下面就不會多吃一段有效內容高度，
            // navigationBarsPadding 的上緣本來就是 0，只會把下緣往上推
            Column(Modifier.navigationBarsPadding()) {
                // 描述固定佔兩行（沒有描述也留著），橫的直的、有沒有描述，底部動作列都在同一個位置
                Text(
                    shot.description.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnDarkColors.primary,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = AppTheme.spacing.s4, end = AppTheme.spacing.s4, top = AppTheme.spacing.s3),
                )

                // 動作分層（手冊 §三第四條）：主要動作只有一顆，其餘是圖示鈕，
                // 破壞性動作（刪除）收在上面的「⋯」，不跟這裡並排
                Row(
                    Modifier.fillMaxWidth().padding(AppTheme.spacing.s4),
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 圖示同取圖第三步底部的欄位按鈕
                    DarkIconButton(VsIcons.Tag, "標籤") { actions.onEdit(shot, DetailField.TAGS) }
                    DarkIconButton(VsIcons.Notes, "描述") { actions.onEdit(shot, DetailField.DESCRIPTION) }
                    DarkIconButton(VsIcons.FolderPlus, "加入相簿") { actions.onAddToFolder(shot) }
                    DarkIconButton(
                        if (flight.saved) VsIcons.Check else VsIcons.Screenshot,
                        "截圖",
                        modifier = Modifier
                            .onGloballyPositioned { flight.button = it.boundsInRoot() }
                            .graphicsLayer { scaleX = flight.bounce.value; scaleY = flight.bounce.value },
                    ) {
                        val target = shot
                        // 同一張還在等就不再排一次；別張可以接著排
                        if (capturingIds.add(target.id)) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            captureScope.launch {
                                try {
                                    val jpeg = hd?.screenshot(target)
                                    val here = showing.value && currentShot.id == target.id
                                    if (jpeg != null && here) zoomResetTick++
                                    capture(target, jpeg, here, flight, actions)
                                } finally {
                                    capturingIds.remove(target.id)
                                }
                            }
                        }
                    }
                    // 主要動作放最右邊（2026-11-15 scott）
                    VsButton(
                        text = "原片播放",
                        onClick = { actions.onPlay(shot) },
                        modifier = Modifier.weight(1f),
                        variant = ButtonVariant.Primary,
                        icon = VsIcons.Play,
                    )
                }
            }
        }

        if (confirmingDelete) {
            AlertDialog(
                onDismissRequest = { confirmingDelete = false },
                title = { Text("刪除這張照片？") },
                text = { Text("YouTube 原片不受影響") },
                confirmButton = {
                    VsButton(
                        text = "刪除",
                        onClick = { confirmingDelete = false; actions.onDelete(shot) },
                        variant = ButtonVariant.Danger,
                    )
                },
                dismissButton = {
                    VsButton(text = "取消", onClick = { confirmingDelete = false }, variant = ButtonVariant.Quiet)
                },
            )
        }

        CaptureFlightOverlay(flight, origin, Modifier.matchParentSize())
    }
}

/**
 * 【截圖】截到之後：還停在這一張就閃快門、飛進按鈕，同時存相簿，存成功鈕上換成勾勾；
 * 已經滑走或關掉了只存。截不到時不飛，交給 [LightboxActions.onCapture] 跳提示。
 * ⏳ 按下到截到要等 1～2 秒，這段時間畫面先不加任何東西，驗收時給 scott 看再定
 */
private suspend fun capture(
    shot: ShotRow,
    jpeg: ByteArray?,
    here: Boolean,
    flight: CaptureFlight,
    actions: LightboxActions,
) = coroutineScope {
    val fly = jpeg?.takeIf { here }?.let {
        launch {
            val image = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap()
            }
            image?.let { flight.fly(it) }
        }
    }
    val saved = actions.onCapture(shot, jpeg, here)
    fly?.join()
    if (saved && here) flight.confirm()
}

/** 720p 疊在小圖上：這一頁一出現就在記憶體裡的第一幀就畫，之後才拿到的淡入 */
@Composable
private fun HdLayer(shotId: Long, hd: LightboxHd, tick: Int) {
    val initial = remember(shotId) { hd.peek(shotId) }
    val image = remember(shotId, tick) { hd.peek(shotId) } ?: return
    val alpha = remember(shotId, image) { Animatable(if (image === initial) 1f else 0f) }
    LaunchedEffect(alpha) { alpha.animateTo(1f, tween(HD_FADE_MS)) }
    Image(
        image,
        // 只給測試與 TalkBack 分辨，畫面上不加字
        contentDescription = "720p 大圖",
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value },
    )
}

/** 底部動作列的高度：Lightbox 的提示條疊在它上面，不蓋住按鈕（2026-11-16 scott）。 */
val LightboxActionRowHeight = AppTheme.spacing.tap + AppTheme.spacing.s4 * 2

/**
 * 動作列的次要圖示鈕(原型 `.btn.on-dark`)：44×44、白 12% 底、圓角 8、20dp 白色圖示。
 * 按下時整顆方塊一起變白（2026-11-16 scott）：Material 的 IconButton 只在中間畫一圈 40dp 的圓，跟方塊對不上。
 */
@Composable
private fun DarkIconButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(AppTheme.radii.sm)
    Box(
        modifier = modifier
            .size(AppTheme.spacing.tap)
            .clip(shape)
            .background(OnDarkColors.fill)
            .clickable(role = Role.Button, indication = ripple(color = OnDarkColors.primary), interactionSource = null, onClick = onClick)
            .focusRing(shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = OnDarkColors.primary, modifier = Modifier.size(20.dp))
    }
}

/**
 * 長按才觸發（短按不做事、沒有漣漪）：長按時震一下，TalkBack 唸得出 [label] 這個長按動作。
 */
private fun Modifier.onLongPress(label: String, action: () -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val current by rememberUpdatedState(action)
    pointerInput(Unit) {
        detectTapGestures(onLongPress = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            current()
        })
    }.semantics { onLongClick(label) { current(); true } }
}

/** 標籤列的最小高度：迷你小膠囊一列的高度，沒有標籤時也佔住這一列。 */
private val TAG_ROW_MIN_HEIGHT = 28.dp

/**
 * Lightbox 專用的小膠囊：白色 12% 半透明底、無框、白字，跟底部的圖示鈕同一種材質（2026-10-12）。
 * 共用的 [VsTagChip] 是給淺色畫面的白底樣式，放在近黑的底上會比照片還搶眼。
 * 純顯示，不可點；種類圖示保留種類色但調亮，深底上才看得清楚。
 */
@Composable
private fun OnDarkChip(name: String, kind: ChipKind) {
    Row(
        Modifier
            .clip(RoundedCornerShape(AppTheme.radii.sm))
            .background(OnDarkColors.fill)
            .padding(horizontal = AppTheme.spacing.s2, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(kind.icon, contentDescription = null, tint = lerp(kind.color, Color.White, 0.4f), modifier = Modifier.size(14.dp))
        Text(name, style = MaterialTheme.typography.bodySmall, color = OnDarkColors.primary, maxLines = 1)
    }
}
