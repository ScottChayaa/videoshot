package com.xenyaa.videoshot.data.cache.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 每張照片的縮圖在**這台裝置**上的狀態（規格第四節 cache.db），一張照片一列。
 * 之所以不放 library.db：縮圖在不在是每台裝置各自不同的事實，跟著備份過去會騙到新裝置。
 *
 * `sb_level`／`frame_index` 是**用的縮圖格**：一般就是照片自己的格；手動補圖、或照片自己的層級已經不在時，
 * 回填拿最接近收藏秒數的那一格頂著，記在這裡（規格第十一節）。
 */
@Entity(tableName = "thumb_state", indices = [Index("video_id")])
data class ThumbStateEntity(
    @PrimaryKey @ColumnInfo(name = "shot_id") val shotId: Long,
    @ColumnInfo(name = "video_id") val videoId: String,
    /** 用的縮圖格；null＝還沒有（手動補圖還沒回填） */
    @ColumnInfo(name = "sb_level") val sbLevel: Int?,
    @ColumnInfo(name = "frame_index") val frameIndex: Int?,
    /** 'missing'（待回填）| 'ok' | 'lost'（無法取回）| 'capture'（手動補圖沒有逐段縮圖，等截圖工作補） */
    @ColumnInfo(name = "state") val state: String,
    @ColumnInfo(name = "attempts") val attempts: Int,
    /** 退避用的下次重試時間，Unix 秒 */
    @ColumnInfo(name = "next_try_at") val nextTryAt: Long,
    /** 'video_unavailable' | 'no_storyboard' | 'retries_exhausted'；state 不是 lost 時為 null */
    @ColumnInfo(name = "lost_reason") val lostReason: String?,
    /** 720p 大圖：'none' | 'ok' | 'skip' | 'unplayable'（規格第七節「720p 大圖」） */
    @ColumnInfo(name = "hd_state", defaultValue = "'none'") val hdState: String = "none",
    /** 720p 最後看過時間（最後一次點開或截到），Unix 秒 */
    @ColumnInfo(name = "hd_seen_at") val hdSeenAt: Long? = null,
    /** 720p 檔案大小；算總量、挑要刪的只查這裡，不掃資料夾 */
    @ColumnInfo(name = "hd_bytes", defaultValue = "0") val hdBytes: Long = 0,
)

/**
 * `thumb_state` 裡小圖那幾欄（不含 `hd_*`）。回填寫回時只更新這幾欄：
 * 回填是整批讀出來、改完再寫回，中間截圖工作寫的 720p 狀態才不會被手上的舊列蓋掉
 */
data class ThumbSmallPart(
    @ColumnInfo(name = "shot_id") val shotId: Long,
    @ColumnInfo(name = "video_id") val videoId: String,
    @ColumnInfo(name = "sb_level") val sbLevel: Int?,
    @ColumnInfo(name = "frame_index") val frameIndex: Int?,
    @ColumnInfo(name = "state") val state: String,
    @ColumnInfo(name = "attempts") val attempts: Int,
    @ColumnInfo(name = "next_try_at") val nextTryAt: Long,
    @ColumnInfo(name = "lost_reason") val lostReason: String?,
)

/**
 * 取圖精靈草稿。**永遠只有一列**（最近一支影片）—— 用固定主鍵達成，
 * 存新的就覆蓋舊的，不必先刪再插。
 */
@Entity(tableName = "draft")
data class DraftEntity(
    @ColumnInfo(name = "video_id") val videoId: String,
    /** 1 | 2 | 3 */
    @ColumnInfo(name = "step") val step: Int,
    /** JSON：已勾選的 frame_index、手動補圖清單、第三步已套用的圖資（不存 dHash 指紋，見 `DraftPayload` 的註解） */
    @ColumnInfo(name = "payload") val payload: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    @PrimaryKey
    @ColumnInfo(name = "id")
    var id: Int = ONLY_ROW

    companion object { const val ONLY_ROW = 1 }
}

/**
 * 地點與標籤最近一次被「使用」的時間（規格第四節 cache.db；首頁篩選抽屜的排序用）。
 * kind／ref_id 同統計表：1＝地點（place.id）、2＝標籤（tag.id）。
 * 不進備份：是使用習慣不是圖資，掉了只是抽屜順序退回張數排序。
 */
@Entity(tableName = "facet_recent", primaryKeys = ["kind", "ref_id"])
data class FacetRecentEntity(
    @ColumnInfo(name = "kind") val kind: Int,
    @ColumnInfo(name = "ref_id") val refId: Long,
    /** 最後一次使用的時間，Unix 秒 */
    @ColumnInfo(name = "used_at") val usedAt: Long,
)

/**
 * 剪輯（階段 19）進行中的草稿。**永遠只有一列**，寫法同 [DraftEntity]。
 * `payload` 是 `ClipDraftCodec` 編的 JSON（輸出方向、素材、時間軸與復原重做紀錄）；
 * 裡面引用手機媒體庫的素材編號，是這台裝置的狀態，所以放 cache.db、不進備份。
 */
@Entity(tableName = "edit_draft")
data class EditDraftEntity(
    /** 輸出方向的列舉名稱：'PORTRAIT' | 'LANDSCAPE'。草稿列要顯示方向時不必解整份 payload。 */
    @ColumnInfo(name = "orientation") val orientation: String,
    @ColumnInfo(name = "payload") val payload: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    @PrimaryKey
    @ColumnInfo(name = "id")
    var id: Int = ONLY_ROW

    companion object { const val ONLY_ROW = 1 }
}

/**
 * 剪輯輸出任務（階段 20）。按【開始】時由草稿變來，輸出完成後保留到使用者刪掉。
 * 跟 [EditDraftEntity] 一樣引用這台手機的媒體，放 cache.db、不進備份。
 */
@Entity(tableName = "edit_task")
data class EditTaskEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long,
    /** 'queued' | 'rendering' | 'rendered' | 'uploading' | 'processing' | 'done' | 'failed'（對應 `EditTaskState`） */
    @ColumnInfo(name = "state") val state: String,
    /** 0～100 */
    @ColumnInfo(name = "progress") val progress: Int,
    @ColumnInfo(name = "title") val title: String,
    /** 輸出方向的列舉名稱：'PORTRAIT' | 'LANDSCAPE' */
    @ColumnInfo(name = "orientation") val orientation: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    /** `ClipDraftCodec` 編的 JSON，復原與重做紀錄已清掉、只留目前的時間軸 */
    @ColumnInfo(name = "payload") val payload: String,
    /** 0｜1：輸出完成後是否自動上傳到 YouTube */
    @ColumnInfo(name = "auto_upload") val autoUpload: Int,
    @ColumnInfo(name = "fail_reason") val failReason: String?,
    /** 輸出時已不存在而略過的素材個數 */
    @ColumnInfo(name = "skipped_sources") val skippedSources: Int,
    /** 存進相簿的影片 uri；沒存相簿為 null */
    @ColumnInfo(name = "gallery_uri") val galleryUri: String?,
    /** Unix 毫秒 */
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    /** 失敗在哪一步：'render' | 'upload' | 'storyboard'（對應 `EditTaskStep`）；非失敗或舊資料為 null */
    @ColumnInfo(name = "failed_step") val failedStep: String? = null,
    /** YouTube 可續傳上傳的工作階段網址 */
    @ColumnInfo(name = "upload_url") val uploadUrl: String? = null,
    /** 上傳完成後 YouTube 給的影片編號 */
    @ColumnInfo(name = "video_id") val videoId: String? = null,
    /** 'unlisted' | 'public' | 'private'（對應 `UploadPrivacy`），導出時選的 */
    @ColumnInfo(name = "privacy", defaultValue = "unlisted") val privacy: String = "unlisted",
    /** 錄影日期 `YYYY-MM-DD`，導出時填的；舊任務為 null */
    @ColumnInfo(name = "recording_date") val recordingDate: String? = null,
    /** 導出時填的說明原文；上傳前的轉換不寫回來 */
    @ColumnInfo(name = "description", defaultValue = "''") val description: String = "",
    /** 導出時選的標籤名稱，JSON 字串陣列 */
    @ColumnInfo(name = "tags", defaultValue = "'[]'") val tags: String = "[]",
    /** `CaptureHintsCodec` 編的 JSON：給取圖精靈預填的圖資；舊任務為 null */
    @ColumnInfo(name = "capture_hints") val captureHints: String? = null,
)
