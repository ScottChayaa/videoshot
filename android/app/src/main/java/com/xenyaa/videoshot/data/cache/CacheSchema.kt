package com.xenyaa.videoshot.data.cache

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** v1→v2：新增 `facet_recent`（篩選候選的最近使用時間）。`thumb_state` 與 `draft` 不動。SQL 要跟 Room 依 [com.xenyaa.videoshot.data.cache.entity.FacetRecentEntity] 產生的一字不差，否則開檔驗證會失敗。 */
val CACHE_MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, " +
                "`used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))"
        )
    }
}

/** v2→v3：新增 `edit_draft`（剪輯草稿，永遠一列）。其餘三張表不動。SQL 要跟 Room 依 [com.xenyaa.videoshot.data.cache.entity.EditDraftEntity] 產生的一字不差，原因同上。 */
val CACHE_MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, " +
                "`updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
    }
}

/** v3→v4：新增 `edit_task`（剪輯輸出任務）。其餘表不動。SQL 照抄 `4.json`，原因同上。 */
val CACHE_MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `edit_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `state` TEXT NOT NULL, " +
                "`progress` INTEGER NOT NULL, `title` TEXT NOT NULL, `orientation` TEXT NOT NULL, " +
                "`duration_ms` INTEGER NOT NULL, `payload` TEXT NOT NULL, `auto_upload` INTEGER NOT NULL, " +
                "`fail_reason` TEXT, `skipped_sources` INTEGER NOT NULL, `gallery_uri` TEXT, " +
                "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)"
        )
    }
}

/** v4→v5：`edit_task` 加上傳到 YouTube 用的三欄（失敗步驟、上傳網址、影片編號），都可為 null。欄位定義照抄 `5.json`，原因同上。 */
val CACHE_MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `failed_step` TEXT")
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `upload_url` TEXT")
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `video_id` TEXT")
    }
}

/** v5→v6：`edit_task` 加導出時選的公開狀態，舊任務當成非公開。欄位定義照抄 `6.json`，原因同上。 */
val CACHE_MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `privacy` TEXT NOT NULL DEFAULT 'unlisted'")
    }
}

/** v6→v7：`edit_task` 加導出時填的錄影日期，可為 null（舊任務沒有）。欄位定義照抄 `7.json`，原因同上。 */
val CACHE_MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `recording_date` TEXT")
    }
}

/**
 * v7→v8：`thumb_state` 改成每張照片一列（`shot_id` 主鍵、記下用的縮圖格），再加 720p 的三欄。
 * 它不進備份、能由檔案重新推導，所以整張丟掉重建、不搬資料，回填會重掃（規格第四節）。建表照抄 `8.json`，原因同上。
 */
val CACHE_MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("DROP TABLE IF EXISTS `thumb_state`")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `thumb_state` (`shot_id` INTEGER NOT NULL, `video_id` TEXT NOT NULL, " +
                "`sb_level` INTEGER, `frame_index` INTEGER, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, " +
                "`next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, `hd_state` TEXT NOT NULL DEFAULT 'none', " +
                "`hd_seen_at` INTEGER, `hd_bytes` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`shot_id`))"
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_thumb_state_video_id` ON `thumb_state` (`video_id`)")
    }
}

/**
 * v8→v9：拿掉「不像一次」與「不像兩次就不截」（規格第七節「720p 大圖」，2026-12-18），舊的 `unlike_once`、`skip` 改回 `none` 重截。
 * `skip` 分不出是不像還是不能嵌入；不能嵌入的重抓一次影片頁就會再記回來。表結構不變
 */
val CACHE_MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("UPDATE thumb_state SET hd_state = 'none', hd_bytes = 0 WHERE hd_state IN ('unlike_once', 'skip')")
    }
}

/** v9→v10：`edit_task` 加導出時填的說明、選的標籤與取圖精靈的預填圖資。欄位定義照抄 `10.json`，原因同上。 */
val CACHE_MIGRATION_9_10: Migration = object : Migration(9, 10) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `description` TEXT NOT NULL DEFAULT ''")
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `tags` TEXT NOT NULL DEFAULT '[]'")
        connection.execSQL("ALTER TABLE `edit_task` ADD COLUMN `capture_hints` TEXT")
    }
}

/** cache.db 的遷移清單。它不進備份，沒有備份相容性的問題（規格第四節）。 */
val CACHE_MIGRATIONS: Array<Migration> =
    arrayOf(CACHE_MIGRATION_1_2, CACHE_MIGRATION_2_3, CACHE_MIGRATION_3_4, CACHE_MIGRATION_4_5, CACHE_MIGRATION_5_6, CACHE_MIGRATION_6_7, CACHE_MIGRATION_7_8, CACHE_MIGRATION_8_9, CACHE_MIGRATION_9_10)
