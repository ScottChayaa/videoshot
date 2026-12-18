package com.xenyaa.videoshot.thumbs

import com.xenyaa.videoshot.data.repo.model.ShotRow
import java.io.File

/**
 * 一張圖從哪裡來。畫面只管畫，不必知道背後是哪一種檔案、還是降級的替代圖
 * （規格第三節模組邊界第 2 條）。
 */
sealed interface ThumbSource {
    /** thumbs/ 底下的檔：storyboard 裁出來的單格、或手動補圖的 S 檔 */
    data class LocalFile(val file: File) : ThumbSource

    /**
     * 縮圖還沒回填：畫面先畫骨架，回填寫好這支影片時再讀一次（[ThumbLoader] 的 `revision`）。
     * 不拿影片封面頂著：封面跟那一秒的畫面無關，整面牆都是同一張封面只會誤導
     */
    data object Pending : ThumbSource

    /** 無法取回：顯示預留圖（規格第七節、第十一節的 lost 狀態） */
    data object Placeholder : ThumbSource
}

/**
 * 一張照片目前用的縮圖格（`thumb_state` 的 `sb_level`／`frame_index`），與是否已判定 lost。
 * 手動補圖、或照片自己的層級已經不在時，回填拿最接近收藏秒數的那一格頂著（規格第十一節）
 */
data class ThumbUse(val level: Int?, val frameIndex: Int?, val lost: Boolean)

/** **縮圖的讀寫只走這裡**（規格第三節模組邊界第 2 條）。 */
interface Thumbs {
    suspend fun thumbFor(shot: ShotRow): ThumbSource
    fun fileOf(key: ThumbKey): File
    fun exists(key: ThumbKey): Boolean

    /** 刪一格的縮圖檔。檔案不存在不算錯（可能本來就還沒回填）。 */
    suspend fun delete(key: ThumbKey)

    /** 刪整支影片的縮圖目錄（最後一張收藏被刪、或刪整支收藏時）。 */
    suspend fun deleteVideo(videoId: String)

    /** 手動補圖的小圖 `{videoId}/S{shotId}.webp`（規格第四節） */
    fun manualFileOf(videoId: String, shotId: Long): File

    /** 精靈完成時把草稿裡的手動補圖搬成 S 檔。草稿檔不在、或搬不過去回 false，交給回填 */
    suspend fun adoptManual(videoId: String, shotId: Long, draftFile: File): Boolean

    suspend fun deleteManual(videoId: String, shotId: Long)

    /** 還原用：S 檔以照片編號命名，還原較舊的備份時會對到別張照片，全部刪掉；L 開頭的縮圖以格號命名，留著 */
    suspend fun clearManual()
}

/**
 * 720p 大圖與從它換下來的小圖（規格第七節「720p 大圖」）。跟 [Thumbs] 同一個模組、同一個實作（`FileThumbs`），
 * 分成另一個介面只是因為照片牆那些畫面用不到它們
 */
interface HdThumbs {
    /** `hd720/{videoId}/{shotId}.webp`，放在系統快取資料夾：被清掉就重截 */
    fun hdFileOf(videoId: String, shotId: Long): File

    /** 寫 720p，先寫暫存檔再改名（同時有人讀檔才不會讀到寫一半的圖）；回傳檔案大小 */
    suspend fun writeHd(videoId: String, shotId: Long, webp: ByteArray): Long

    suspend fun deleteHd(videoId: String, shotId: Long)

    /** 還原用：720p 以照片編號命名，還原較舊的備份時會對到別張照片，整個刪掉 */
    suspend fun clearHd()

    /** 刪掉寫到一半被打斷留下的暫存檔（`*.tmp`） */
    suspend fun clearHdTemp()

    /** 檔案在就把修改時間改成 [atSec]（epoch 秒）；不在不建 */
    suspend fun touchHd(videoId: String, shotId: Long, atSec: Long)

    /** 照片自己的小圖：手動補圖 `S{id}`，一般照片 `L{level}/{frame}`；欄位缺了回 null */
    fun ownFileOf(shot: ShotRow): File?

    /** 換小圖：寫到 [ownFileOf]，不寫頂著用的那一格（那是別的層級的格，可能別張也在用）；先寫暫存再改名 */
    suspend fun writeSmall(shot: ShotRow, webp: ByteArray)
}

/** 封面圖的網址。無簽章、不會過期（規格第五節）；取圖第一步的歷史紀錄用。 */
fun coverUrl(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
