package com.xenyaa.videoshot.thumbs

import com.xenyaa.videoshot.data.repo.model.ShotRow
import java.io.File

/**
 * 一張圖從哪裡來。畫面只管畫，不必知道背後是檔案、BLOB 還是降級的替代圖
 * （規格第三節模組邊界第 2 條）。
 */
sealed interface ThumbSource {
    /** storyboard 裁出來的單格，存在 thumbs/ 底下 */
    data class LocalFile(val file: File) : ThumbSource

    /** 手動補圖，存在 library.db 的 shot_image */
    data class Bytes(val webp: ByteArray) : ThumbSource {
        override fun equals(other: Any?): Boolean =
            this === other || (other is Bytes && webp.contentEquals(other.webp))

        override fun hashCode(): Int = webp.contentHashCode()
    }

    /**
     * 縮圖還沒回填：畫面先畫骨架，回填寫好這支影片時再讀一次（[ThumbLoader] 的 `revision`）。
     * 不拿影片封面頂著：封面跟那一秒的畫面無關，整面牆都是同一張封面只會誤導
     */
    data object Pending : ThumbSource

    /** 無法取回：顯示預留圖（規格第七節、第十一節的 lost 狀態） */
    data object Placeholder : ThumbSource
}

/** **縮圖的讀寫只走這裡**（規格第三節模組邊界第 2 條）。 */
interface Thumbs {
    suspend fun thumbFor(shot: ShotRow): ThumbSource
    fun fileOf(key: ThumbKey): File
    fun exists(key: ThumbKey): Boolean

    /** 刪一格的縮圖檔。檔案不存在不算錯（可能本來就還沒回填）。 */
    suspend fun delete(key: ThumbKey)

    /** 刪整支影片的縮圖目錄（最後一張收藏被刪、或刪整支收藏時）。 */
    suspend fun deleteVideo(videoId: String)
}

/** 封面圖的網址。無簽章、不會過期（規格第五節）；取圖第一步的歷史紀錄用。 */
fun coverUrl(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
