package com.xenyaa.videoshot.ui.shell

import com.xenyaa.videoshot.ui.lightbox.LightboxHd
import com.xenyaa.videoshot.backfill.YoutubeCooldown
import androidx.compose.ui.graphics.ImageBitmap
import com.xenyaa.videoshot.backup.RemoteBackup
import com.xenyaa.videoshot.backup.RestoreResult
import com.xenyaa.videoshot.capture.Capture
import com.xenyaa.videoshot.capture.ManualImageStore
import com.xenyaa.videoshot.core.youtube.WatchPage
import com.xenyaa.videoshot.data.FacetUsage
import com.xenyaa.videoshot.data.ShotDeleter
import com.xenyaa.videoshot.data.repo.LibraryRepo
import com.xenyaa.videoshot.data.settings.ShellSettings
import com.xenyaa.videoshot.player.Player
import com.xenyaa.videoshot.query.QueryResolver
import com.xenyaa.videoshot.ui.account.AccountDeps
import com.xenyaa.videoshot.ui.clip.ClipDeps
import com.xenyaa.videoshot.ui.clip.NoClipDeps
import com.xenyaa.videoshot.ui.thumb.ThumbLoader
import com.xenyaa.videoshot.wizard.Haptics
import com.xenyaa.videoshot.wizard.LoadedVideo
import com.xenyaa.videoshot.wizard.WizardData
import com.xenyaa.videoshot.wizard.frames.FrameSource

/**
 * `AppRoot` 用得到的組裝點。窄介面而不是直接收 `AppContainer`——`AppContainer` 是
 * 具體類別，建構就會牽動 Room（兩個資料庫）、OkHttp、DataStore、WebView，Robolectric
 * 測試沒辦法便宜地造一個，也不該為了測試去造一個真的（規格第十三節：儀器測試才碰真的
 * DB／網路）。
 *
 * `AppContainer` 實作這個介面，production 的組裝點仍然只有它一個（`AppContainer` 的
 * KDoc：「階段 2 決定不用 Hilt」）——`MainActivity` 照樣把它整個傳進來，只是 `AppRoot`
 * 收到的型別收斂成這裡列出的幾樣，其餘的（Room、OkHttp……）它本來就用不到。
 *
 * 每一樣成員本身已經是介面或是只靠介面組成的小型具體類別（`ShotDeleter`／`ThumbLoader`
 * 都只收 `LibraryRepo`／`Thumbs`／`CacheRepo` 這些介面），所以測試可以直接用假實作組出
 * 一份真正能動的 `AppRootDeps`，不必再假一層。
 */
interface AppRootDeps {
    val libraryRepo: LibraryRepo
    val thumbLoader: ThumbLoader
    val shotDeleter: ShotDeleter

    /** 篩選候選的最近使用排序與記錄（規格第六節「首頁」）。 */
    val facetUsage: FacetUsage

    val wizardData: WizardData
    val haptics: Haptics
    val settings: ShellSettings
    val accountDeps: AccountDeps

    /**
     * 還原挑選流程（規格第十節、Task 11）。**兩個函式而不是整個 `RestoreManager`** ——
     * 那個具體類別的建構子需要真的 `LibraryDatabase`（Room），直接把它整個放進這個介面的話,
     * 用假實作組出 `AppRootDeps` 的既有測試（`AppRootLightboxTest`／`AppRootWizardFinishTest`，
     * 兩者都跟還原完全無關）也要背一個真的 Room 資料庫殼才能實作這個介面 —— 跟
     * `RestoreViewModel` 建構子不直接依賴 `RestoreManager` 的理由完全一樣（見它的 KDoc）。
     */
    suspend fun listBackups(): List<RemoteBackup>

    /** 見 [listBackups] 的 KDoc——同一個理由。 */
    suspend fun restore(backup: RemoteBackup): RestoreResult

    /** 文字查詢解析（規格第八節）：Gemini 優先，無金鑰或逾時退回規則式。 */
    val queryResolver: QueryResolver

    /** 精靈第二步的縮圖來源。見 `AppContainer.frameSourceFor` 的 KDoc。 */
    fun frameSourceFor(video: LoadedVideo): FrameSource

    /** 這支影片的手動補圖存放處。見 `AppContainer.manualImagesFor` 的 KDoc。 */
    fun manualImagesFor(videoId: String): ManualImageStore

    /** 播放器接上之後建對應的截圖器。見 `AppContainer.captureFor` 的 KDoc。 */
    fun captureFor(player: Player): Capture?

    /**
     * 原片播放拖曳預覽的圖來源（規格第六節）；沒有 storyboard 回 null。
     * 預設回 null：只有 `AppContainer` 握著 `Youtube` 與快取目錄，各測試的假實作不必管這件事。
     */
    fun previewFramesFor(videoId: String, page: WatchPage): (suspend (Double) -> ImageBitmap?)? = null

    /**
     * 剪輯功能（選素材）的組裝點。預設是什麼都沒有的替身：只有 `AppContainer` 握著
     * `ContentResolver`，各測試的假實作不必管這件事。
     */
    val clipDeps: ClipDeps get() = NoClipDeps

    /**
     * Lightbox【截圖】存進手機相簿（`Pictures/videoshot/`），成功回 content URI、失敗回 null。
     * 預設回 null：只有 `AppContainer` 握著 `ContentResolver`。
     */
    suspend fun saveImage(jpeg: ByteArray, name: String): String? = null

    /**
     * Lightbox 的 720p 大圖與【截圖】（規格第七節）。預設沒有：只有 `AppContainer` 握著藏起來的播放器與截圖工作
     */
    val lightboxHd: LightboxHd? get() = null

    /** 被 YouTube 擋住時的冷卻（說明抽屜要寫下次重試時間）。預設沒有 */
    val youtubeCooldown: YoutubeCooldown? get() = null
}
