package com.xenyaa.videoshot.data

import androidx.room.Room
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xenyaa.videoshot.core.timeline.ClipDraftCodec
import com.xenyaa.videoshot.core.timeline.ClipOrientation
import com.xenyaa.videoshot.core.timeline.ClipSource
import com.xenyaa.videoshot.core.timeline.SourceKind
import com.xenyaa.videoshot.core.timeline.newClipDraft
import com.xenyaa.videoshot.data.cache.CACHE_MIGRATIONS
import com.xenyaa.videoshot.data.cache.CacheDatabase
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.RoomCacheRepo
import com.xenyaa.videoshot.data.repo.model.EditTaskState
import com.xenyaa.videoshot.data.repo.model.FacetRef
import com.xenyaa.videoshot.data.repo.model.UploadPrivacy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** 真的拿一份 v1 的 cache.db，用正式的 Room 設定打開：縮圖回填狀態與草稿一筆不少，新表可以用。 */
@RunWith(AndroidJUnit4::class)
class CacheMigrationTest {

    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: CacheDatabase

    @Before fun setUp() {
        val file = File(tmp.root, "cache.db")
        // v1 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/1.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`video_id` TEXT NOT NULL, `sb_level` INTEGER NOT NULL, `frame_index` INTEGER NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, PRIMARY KEY(`video_id`, `sb_level`, `frame_index`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("INSERT INTO thumb_state VALUES ('v1', 3, 0, 'missing', 2, 50, NULL)")
                c.execSQL("INSERT INTO draft VALUES ('v1', 2, '{}', 100, 1)")
                c.execSQL("PRAGMA user_version = 1")
            } finally {
                c.close()
            }
        }
        db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
    }

    @After fun tearDown() { db.close() }

    @Test fun 草稿還在_縮圖狀態清空_新表可以寫() = runTest {
        val repo = RoomCacheRepo(db, Dispatchers.IO)
        // v7→v8 清空重建 thumb_state（改成每張照片一列），回填會重掃
        assertEquals(0, repo.countByState("missing"))
        assertEquals("v1", repo.currentDraft()!!.videoId)
        repo.touchFacets(listOf(FacetRef(1, 7)), usedAt = 123)
        assertEquals(mapOf(FacetRef(1, 7) to 123L), repo.facetRecent())
    }

    @Test fun 二升三新增剪輯草稿表而且舊資料還在() = runTest {
        val file = File(tmp.root, "cache-v2.db")
        // v2 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/2.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`video_id` TEXT NOT NULL, `sb_level` INTEGER NOT NULL, `frame_index` INTEGER NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, PRIMARY KEY(`video_id`, `sb_level`, `frame_index`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("INSERT INTO draft VALUES ('v2', 3, '{}', 100, 1)")
                c.execSQL("INSERT INTO facet_recent VALUES (1, 7, 456)")
                c.execSQL("PRAGMA user_version = 2")
            } finally {
                c.close()
            }
        }
        val v2db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v2db, Dispatchers.IO)
            assertEquals("v2", repo.currentDraft()!!.videoId)
            assertEquals(mapOf(FacetRef(1, 7) to 456L), repo.facetRecent())
            // 新表可以寫可以讀
            assertNull(repo.currentClipDraft())
            val draft = newClipDraft(
                ClipOrientation.LANDSCAPE,
                listOf(ClipSource(1, "content://media/1", SourceKind.PHOTO, 1000, null, 1080, 1920, 0)),
            )
            repo.saveClipDraft(draft, now = 9)
            assertEquals(draft, repo.currentClipDraft())
        } finally {
            v2db.close()
        }
    }

    @Test fun 三升四新增輸出任務表而且舊資料還在() = runTest {
        val file = File(tmp.root, "cache-v3.db")
        // v3 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/3.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`video_id` TEXT NOT NULL, `sb_level` INTEGER NOT NULL, `frame_index` INTEGER NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, PRIMARY KEY(`video_id`, `sb_level`, `frame_index`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("INSERT INTO draft VALUES ('v3', 3, '{}', 100, 1)")
                c.execSQL("INSERT INTO facet_recent VALUES (1, 7, 789)")
                c.execSQL("PRAGMA user_version = 3")
            } finally {
                c.close()
            }
        }
        val v3db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v3db, Dispatchers.IO)
            assertEquals("v3", repo.currentDraft()!!.videoId)
            assertEquals(mapOf(FacetRef(1, 7) to 789L), repo.facetRecent())
            // 新表可以寫可以讀
            assertEquals(emptyList<Long>(), repo.pendingEditTaskIds())
            val draft = newClipDraft(
                ClipOrientation.PORTRAIT,
                listOf(ClipSource(1, "content://media/1", SourceKind.PHOTO, 1000, null, 1080, 1920, 0)),
            )
            val id = repo.startEditTask(draft, "標題", autoUpload = true, now = 9)
            assertEquals("標題", repo.editTask(id).first()!!.title)
            assertEquals(listOf(id), repo.pendingEditTaskIds())
        } finally {
            v3db.close()
        }
    }

    @Test fun v4升到v5保留任務並多三欄() = runTest {
        val file = File(tmp.root, "cache-v4.db")
        // v4 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/4.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`video_id` TEXT NOT NULL, `sb_level` INTEGER NOT NULL, `frame_index` INTEGER NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, PRIMARY KEY(`video_id`, `sb_level`, `frame_index`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `state` TEXT NOT NULL, `progress` INTEGER NOT NULL, `title` TEXT NOT NULL, `orientation` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `payload` TEXT NOT NULL, `auto_upload` INTEGER NOT NULL, `fail_reason` TEXT, `skipped_sources` INTEGER NOT NULL, `gallery_uri` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)")
                val payload = ClipDraftCodec.encode(
                    newClipDraft(
                        ClipOrientation.PORTRAIT,
                        listOf(ClipSource(1, "content://media/1", SourceKind.PHOTO, 1000, null, 1080, 1920, 0)),
                    )
                )
                c.execSQL("INSERT INTO edit_task VALUES (7, 'rendered', 100, '舊任務', 'PORTRAIT', 3000, '${payload.replace("'", "''")}', 1, NULL, 0, 'content://media/9', 50, 60)")
                c.execSQL("PRAGMA user_version = 4")
            } finally {
                c.close()
            }
        }
        val v4db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v4db, Dispatchers.IO)
            val old = repo.editTask(7).first()!!
            assertEquals(EditTaskState.RENDERED, old.state)
            assertEquals("舊任務", old.title)
            assertEquals("content://media/9", old.galleryUri)
            assertEquals(60L, old.updatedAt)
            assertNull(old.failedStep)
            assertNull(old.uploadUrl)
            assertNull(old.videoId)
            // 新欄位可以寫可以讀
            repo.setEditTaskUploadUrl(7, "https://upload/7", now = 70)
            assertEquals("https://upload/7", repo.editTask(7).first()!!.uploadUrl)
        } finally {
            v4db.close()
        }
    }

    @Test fun v5升到v6舊任務當成非公開() = runTest {
        val file = File(tmp.root, "cache-v5.db")
        // v5 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/5.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`video_id` TEXT NOT NULL, `sb_level` INTEGER NOT NULL, `frame_index` INTEGER NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, PRIMARY KEY(`video_id`, `sb_level`, `frame_index`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `state` TEXT NOT NULL, `progress` INTEGER NOT NULL, `title` TEXT NOT NULL, `orientation` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `payload` TEXT NOT NULL, `auto_upload` INTEGER NOT NULL, `fail_reason` TEXT, `skipped_sources` INTEGER NOT NULL, `gallery_uri` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `failed_step` TEXT, `upload_url` TEXT, `video_id` TEXT)")
                val payload = ClipDraftCodec.encode(
                    newClipDraft(
                        ClipOrientation.PORTRAIT,
                        listOf(ClipSource(1, "content://media/1", SourceKind.PHOTO, 1000, null, 1080, 1920, 0)),
                    )
                )
                c.execSQL("INSERT INTO edit_task VALUES (7, 'uploading', 40, '上傳中', 'PORTRAIT', 3000, '${payload.replace("'", "''")}', 1, NULL, 0, NULL, 50, 60, NULL, 'https://upload/7', NULL)")
                c.execSQL("PRAGMA user_version = 5")
            } finally {
                c.close()
            }
        }
        val v5db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v5db, Dispatchers.IO)
            val old = repo.editTask(7).first()!!
            assertEquals(EditTaskState.UPLOADING, old.state)
            assertEquals("https://upload/7", old.uploadUrl)
            assertEquals(UploadPrivacy.UNLISTED, old.privacy)
            // 新欄位可以寫可以讀
            val id = repo.startEditTask(old.draft, "私人的", autoUpload = true, now = 9, privacy = UploadPrivacy.PRIVATE)
            assertEquals(UploadPrivacy.PRIVATE, repo.editTask(id).first()!!.privacy)
        } finally {
            v5db.close()
        }
    }

    @Test fun v6升到v7舊任務沒有錄影日期() = runTest {
        val file = File(tmp.root, "cache-v6.db")
        // v6 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/6.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`video_id` TEXT NOT NULL, `sb_level` INTEGER NOT NULL, `frame_index` INTEGER NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, PRIMARY KEY(`video_id`, `sb_level`, `frame_index`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `state` TEXT NOT NULL, `progress` INTEGER NOT NULL, `title` TEXT NOT NULL, `orientation` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `payload` TEXT NOT NULL, `auto_upload` INTEGER NOT NULL, `fail_reason` TEXT, `skipped_sources` INTEGER NOT NULL, `gallery_uri` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `failed_step` TEXT, `upload_url` TEXT, `video_id` TEXT, `privacy` TEXT NOT NULL DEFAULT 'unlisted')")
                val payload = ClipDraftCodec.encode(
                    newClipDraft(
                        ClipOrientation.PORTRAIT,
                        listOf(ClipSource(1, "content://media/1", SourceKind.PHOTO, 1000, null, 1080, 1920, 0)),
                    )
                )
                c.execSQL("INSERT INTO edit_task VALUES (8, 'queued', 0, '排隊中', 'PORTRAIT', 3000, '${payload.replace("'", "''")}', 1, NULL, 0, NULL, 50, 60, NULL, NULL, NULL, 'public')")
                c.execSQL("PRAGMA user_version = 6")
            } finally {
                c.close()
            }
        }
        val v6db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v6db, Dispatchers.IO)
            val old = repo.editTask(8).first()!!
            assertEquals(UploadPrivacy.PUBLIC, old.privacy)
            assertEquals(null, old.recordingDate)
            // 新欄位可以寫可以讀
            val id = repo.startEditTask(old.draft, "有日期的", autoUpload = true, now = 9, recordingDate = "2026-10-18")
            assertEquals("2026-10-18", repo.editTask(id).first()!!.recordingDate)
        } finally {
            v6db.close()
        }
    }

    @Test fun v7升到v8縮圖狀態清空且新欄位可寫() = runTest {
        val file = File(tmp.root, "cache-v7.db")
        // v7 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/7.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`video_id` TEXT NOT NULL, `sb_level` INTEGER NOT NULL, `frame_index` INTEGER NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, PRIMARY KEY(`video_id`, `sb_level`, `frame_index`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `state` TEXT NOT NULL, `progress` INTEGER NOT NULL, `title` TEXT NOT NULL, `orientation` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `payload` TEXT NOT NULL, `auto_upload` INTEGER NOT NULL, `fail_reason` TEXT, `skipped_sources` INTEGER NOT NULL, `gallery_uri` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `failed_step` TEXT, `upload_url` TEXT, `video_id` TEXT, `privacy` TEXT NOT NULL DEFAULT 'unlisted', `recording_date` TEXT)")
                c.execSQL("INSERT INTO thumb_state VALUES ('v1', 3, 0, 'lost', 2, 50, 'no_storyboard')")
                c.execSQL("INSERT INTO draft VALUES ('v7', 3, '{}', 100, 1)")
                c.execSQL("PRAGMA user_version = 7")
            } finally {
                c.close()
            }
        }
        val v7db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v7db, Dispatchers.IO)
            assertEquals(0, repo.countByState("lost"))
            assertEquals("v7", repo.currentDraft()!!.videoId)
            repo.putThumbStates(listOf(ThumbStateEntity(shotId = 1, videoId = "v1", sbLevel = null, frameIndex = null, state = "missing", attempts = 0, nextTryAt = 0, lostReason = null)))
            val row = repo.thumbState(1)!!
            assertEquals("none", row.hdState)
            assertEquals(0L, row.hdBytes)
            assertNull(row.hdSeenAt)
        } finally {
            v7db.close()
        }
    }

    @Test fun v8升到v9不像與不截改回沒有() = runTest {
        val file = File(tmp.root, "cache-v8.db")
        // v8 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/8.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`shot_id` INTEGER NOT NULL, `video_id` TEXT NOT NULL, `sb_level` INTEGER, `frame_index` INTEGER, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, `hd_state` TEXT NOT NULL DEFAULT 'none', `hd_seen_at` INTEGER, `hd_bytes` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`shot_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `state` TEXT NOT NULL, `progress` INTEGER NOT NULL, `title` TEXT NOT NULL, `orientation` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `payload` TEXT NOT NULL, `auto_upload` INTEGER NOT NULL, `fail_reason` TEXT, `skipped_sources` INTEGER NOT NULL, `gallery_uri` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `failed_step` TEXT, `upload_url` TEXT, `video_id` TEXT, `privacy` TEXT NOT NULL DEFAULT 'unlisted', `recording_date` TEXT)")
                c.execSQL("CREATE INDEX IF NOT EXISTS `index_thumb_state_video_id` ON `thumb_state` (`video_id`)")
                c.execSQL("INSERT INTO thumb_state VALUES (1, 'v1', 3, 0, 'ok', 0, 0, NULL, 'ok', 500, 1234)")
                c.execSQL("INSERT INTO thumb_state VALUES (2, 'v1', 3, 1, 'ok', 0, 0, NULL, 'unlike_once', 500, 0)")
                c.execSQL("INSERT INTO thumb_state VALUES (3, 'v1', 3, 2, 'ok', 0, 0, NULL, 'skip', 500, 0)")
                c.execSQL("INSERT INTO thumb_state VALUES (4, 'v2', 3, 0, 'ok', 0, 0, NULL, 'unplayable', NULL, 0)")
                c.execSQL("PRAGMA user_version = 8")
            } finally {
                c.close()
            }
        }
        val v8db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v8db, Dispatchers.IO)
            assertEquals(listOf("ok", "none", "none", "unplayable"), (1L..4L).map { repo.thumbState(it)!!.hdState })
            assertEquals(1234L, repo.thumbState(1)!!.hdBytes)
        } finally {
            v8db.close()
        }
    }

    @Test fun v9到v10加說明標籤預填() = runTest {
        val file = File(tmp.root, "cache-v9.db")
        val payload = ClipDraftCodec.encode(
            newClipDraft(
                ClipOrientation.PORTRAIT,
                listOf(ClipSource(1, "content://media/1", SourceKind.PHOTO, 1000, null, 1080, 1920, 0)),
            )
        )
        // v9 的建表 SQL 一字不差取自 app/schemas/com.xenyaa.videoshot.data.cache.CacheDatabase/9.json
        BundledSQLiteDriver().open(file.path).let { c ->
            try {
                c.execSQL("CREATE TABLE IF NOT EXISTS `thumb_state` (`shot_id` INTEGER NOT NULL, `video_id` TEXT NOT NULL, `sb_level` INTEGER, `frame_index` INTEGER, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `next_try_at` INTEGER NOT NULL, `lost_reason` TEXT, `hd_state` TEXT NOT NULL DEFAULT 'none', `hd_seen_at` INTEGER, `hd_bytes` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`shot_id`))")
                c.execSQL("CREATE INDEX IF NOT EXISTS `index_thumb_state_video_id` ON `thumb_state` (`video_id`)")
                c.execSQL("CREATE TABLE IF NOT EXISTS `draft` (`video_id` TEXT NOT NULL, `step` INTEGER NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `facet_recent` (`kind` INTEGER NOT NULL, `ref_id` INTEGER NOT NULL, `used_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `ref_id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_draft` (`orientation` TEXT NOT NULL, `payload` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                c.execSQL("CREATE TABLE IF NOT EXISTS `edit_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `state` TEXT NOT NULL, `progress` INTEGER NOT NULL, `title` TEXT NOT NULL, `orientation` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `payload` TEXT NOT NULL, `auto_upload` INTEGER NOT NULL, `fail_reason` TEXT, `skipped_sources` INTEGER NOT NULL, `gallery_uri` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `failed_step` TEXT, `upload_url` TEXT, `video_id` TEXT, `privacy` TEXT NOT NULL DEFAULT 'unlisted', `recording_date` TEXT)")
                c.execSQL("INSERT INTO edit_task VALUES (9, 'uploading', 40, '上傳中', 'PORTRAIT', 3000, '${payload.replace("'", "''")}', 1, NULL, 2, NULL, 50, 60, NULL, 'https://upload/9', NULL, 'public', '2026-10-18')")
                c.execSQL("PRAGMA user_version = 9")
            } finally {
                c.close()
            }
        }
        val v9db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CacheDatabase::class.java, file.path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*CACHE_MIGRATIONS)
            .build()
        try {
            val repo = RoomCacheRepo(v9db, Dispatchers.IO)
            val old = repo.editTask(9).first()!!
            assertEquals("", old.description)
            assertEquals(emptyList<String>(), old.tags)
            assertNull(old.captureHints)
            // 其他欄位不變
            assertEquals(EditTaskState.UPLOADING, old.state)
            assertEquals(40, old.progress)
            assertEquals("上傳中", old.title)
            assertEquals(2, old.skippedSources)
            assertEquals(50L, old.createdAt)
            assertEquals(60L, old.updatedAt)
            assertEquals("https://upload/9", old.uploadUrl)
            assertEquals(UploadPrivacy.PUBLIC, old.privacy)
            assertEquals("2026-10-18", old.recordingDate)
            // 資料庫裡實際的值
            v9db.useWriterConnection { c ->
                c.usePrepared("SELECT description, tags, capture_hints FROM edit_task WHERE id = 9") { s ->
                    s.step()
                    assertEquals("", s.getText(0))
                    assertEquals("[]", s.getText(1))
                    assertTrue(s.isNull(2))
                }
            }
        } finally {
            v9db.close()
        }
    }
}
