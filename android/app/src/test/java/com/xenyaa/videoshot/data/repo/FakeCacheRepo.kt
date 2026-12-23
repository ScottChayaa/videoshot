package com.xenyaa.videoshot.data.repo

import com.xenyaa.videoshot.core.hd.HdCacheRow
import com.xenyaa.videoshot.core.timeline.ClipDraft
import com.xenyaa.videoshot.core.timeline.EditHistory
import com.xenyaa.videoshot.data.cache.entity.DraftEntity
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.model.EditTask
import com.xenyaa.videoshot.data.repo.model.EditTaskState
import com.xenyaa.videoshot.data.repo.model.EditTaskStep
import com.xenyaa.videoshot.data.repo.model.FacetRef
import com.xenyaa.videoshot.data.repo.model.UploadPrivacy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * `CacheRepo` 的記憶體版測試替身（比照 `FakeLibraryRepo` 的風格：`open class`，
 * 各方法用最直白的資料結構實作，測試需要特殊行為時繼承後覆寫單一方法）。
 */
open class FakeCacheRepo : CacheRepo {
    private val states = mutableMapOf<Long, ThumbStateEntity>()
    private var draft: DraftEntity? = null
    private var clipDraft: ClipDraft? = null

    /** `saveClipDraft` 被叫過幾次（測試用）。 */
    var clipDraftSaveCount: Int = 0
        private set
    private val recent = mutableMapOf<FacetRef, Long>()

    /** 輸出任務，編號小的在前（對外的 [editTasks] 再反過來）。 */
    private val tasks = MutableStateFlow<List<EditTask>>(emptyList())
    private var nextTaskId = 1L

    /** 同正式版：已經有的列只換小圖那幾欄，`hd_*` 留著 */
    override suspend fun putThumbStates(states: List<ThumbStateEntity>) {
        states.forEach { new ->
            val old = this.states[new.shotId]
            this.states[new.shotId] = old?.let { new.copy(hdState = it.hdState, hdSeenAt = it.hdSeenAt, hdBytes = it.hdBytes) } ?: new
        }
    }

    override suspend fun setHd(base: ThumbStateEntity, hdState: String, seenAt: Long?, bytes: Long) {
        states[base.shotId] = (states[base.shotId] ?: base).copy(hdState = hdState, hdSeenAt = seenAt, hdBytes = bytes)
    }

    override suspend fun touchHdSeen(shotId: Long, seenAt: Long) {
        states[shotId]?.let { states[shotId] = it.copy(hdSeenAt = seenAt) }
    }

    override suspend fun hdUnplayableToNone(videoId: String) {
        states.replaceAll { _, s -> if (s.videoId == videoId && s.hdState == "unplayable") s.copy(hdState = "none") else s }
    }

    override suspend fun hdOkRows(): List<HdCacheRow> =
        states.values.filter { it.hdState == "ok" }.map { HdCacheRow(it.shotId, it.videoId, it.hdSeenAt, it.hdBytes) }

    override suspend fun hdBytesTotal(): Long = hdOkRows().sumOf { it.bytes }

    override suspend fun thumbState(shotId: Long): ThumbStateEntity? = states[shotId]

    override suspend fun thumbStates(shotIds: List<Long>): List<ThumbStateEntity> = shotIds.mapNotNull { states[it] }

    override suspend fun forgetVideoThumbs(videoId: String) {
        states.values.filter { it.videoId == videoId }.forEach { states.remove(it.shotId) }
    }

    override suspend fun forgetThumb(shotId: Long) {
        states.remove(shotId)
    }

    override suspend fun countByState(state: String): Int = states.values.count { it.state == state }

    override suspend fun lostThumbs(): List<ThumbStateEntity> = states.values.filter { it.state == "lost" }

    override suspend fun resetLostToMissing(now: Long) {
        states.values.filter { it.state == "lost" }.forEach {
            states[it.shotId] =
                it.copy(state = "missing", attempts = 0, nextTryAt = now, lostReason = null)
        }
    }

    override suspend fun saveDraft(draft: DraftEntity) { this.draft = draft }
    override suspend fun currentDraft(): DraftEntity? = draft
    override suspend fun clearDraft() { draft = null }

    override suspend fun saveClipDraft(draft: ClipDraft, now: Long) {
        clipDraft = draft
        clipDraftSaveCount++
    }
    override suspend fun currentClipDraft(): ClipDraft? = clipDraft
    override suspend fun clearClipDraft() { clipDraft = null }

    override suspend fun startEditTask(draft: ClipDraft, title: String, autoUpload: Boolean, now: Long, privacy: UploadPrivacy, recordingDate: String?, description: String, tags: List<String>, captureHints: com.xenyaa.videoshot.core.clipinfo.CaptureHints?): Long {
        val id = nextTaskId++
        val task = EditTask(
            id = id,
            state = EditTaskState.QUEUED,
            progress = 0,
            title = title,
            draft = draft.copy(history = EditHistory(draft.timeline)),
            autoUpload = autoUpload,
            failReason = null,
            skippedSources = 0,
            galleryUri = null,
            createdAt = now,
            privacy = privacy,
            recordingDate = recordingDate,
            description = description,
            tags = tags,
            captureHints = captureHints,
        )
        tasks.update { it + task }
        clipDraft = null
        return id
    }

    override fun editTasks(): Flow<List<EditTask>> = tasks.map { it.asReversed() }
    override fun editTask(id: Long): Flow<EditTask?> = tasks.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun pendingEditTaskIds(): List<Long> =
        tasks.value.filter {
            it.state == EditTaskState.QUEUED || it.state == EditTaskState.RENDERING || it.state == EditTaskState.UPLOADING
        }.map { it.id }

    override suspend fun processingEditTaskIds(): List<Long> =
        tasks.value.filter { it.state == EditTaskState.PROCESSING }.map { it.id }

    override suspend fun waitingQuotaEditTaskIds(): List<Long> =
        tasks.value.filter { it.state == EditTaskState.WAITING_QUOTA }.map { it.id }

    override fun doneEditTaskCount(): Flow<Int> =
        tasks.map { list -> list.count { it.state == EditTaskState.DONE } }.distinctUntilChanged()

    /** 改指定任務；編號不存在就什麼都不做。 */
    private fun changeTask(id: Long, change: (EditTask) -> EditTask) =
        tasks.update { list -> list.map { if (it.id == id) change(it) else it } }

    override suspend fun setEditTaskProgress(id: Long, state: EditTaskState, progress: Int, now: Long) =
        changeTask(id) { it.copy(state = state, progress = progress, updatedAt = now) }

    override suspend fun setEditTaskRendered(id: Long, skipped: Int, galleryUri: String?, now: Long) =
        changeTask(id) {
            it.copy(
                state = EditTaskState.RENDERED, progress = 100, skippedSources = skipped, galleryUri = galleryUri,
                failReason = null, updatedAt = now,
            )
        }

    override suspend fun setEditTaskReadyToUpload(id: Long, skipped: Int, now: Long) =
        changeTask(id) { it.copy(state = EditTaskState.UPLOADING, progress = 0, skippedSources = skipped, updatedAt = now) }

    override suspend fun setEditTaskUploadUrl(id: Long, url: String?, now: Long) =
        changeTask(id) { it.copy(uploadUrl = url, updatedAt = now) }

    override suspend fun setEditTaskUploaded(id: Long, videoId: String, now: Long) =
        changeTask(id) {
            it.copy(
                state = EditTaskState.PROCESSING, progress = 100, videoId = videoId, uploadUrl = null,
                failReason = null, failedStep = null, updatedAt = now,
            )
        }

    override suspend fun setEditTaskDone(id: Long, now: Long) =
        changeTask(id) { it.copy(state = EditTaskState.DONE, updatedAt = now) }

    override suspend fun setEditTaskFailed(id: Long, reason: String, step: EditTaskStep, now: Long) =
        changeTask(id) { it.copy(state = EditTaskState.FAILED, failReason = reason, failedStep = step, updatedAt = now) }

    override suspend fun setEditTaskWaitingQuota(id: Long, reason: String, now: Long) =
        changeTask(id) {
            if (it.state == EditTaskState.UPLOADING) it.copy(state = EditTaskState.WAITING_QUOTA, failReason = reason, updatedAt = now) else it
        }

    override suspend fun resumeEditTaskFromQuota(id: Long, now: Long): Boolean {
        if (tasks.value.firstOrNull { it.id == id }?.state != EditTaskState.WAITING_QUOTA) return false
        changeTask(id) { it.copy(state = EditTaskState.UPLOADING, failReason = null, updatedAt = now) }
        return true
    }

    override suspend fun setEditTaskAutoUpload(id: Long, on: Boolean, now: Long) =
        changeTask(id) {
            if (it.state == EditTaskState.QUEUED || it.state == EditTaskState.RENDERING) it.copy(autoUpload = on, updatedAt = now) else it
        }

    override suspend fun requeueEditTask(id: Long, now: Long) =
        changeTask(id) {
            if (it.state == EditTaskState.RENDERING) {
                it.copy(state = EditTaskState.QUEUED, progress = 0, failReason = null, updatedAt = now)
            } else {
                it
            }
        }

    override suspend fun retryEditTask(id: Long, now: Long): EditTaskState? {
        val task = tasks.value.firstOrNull { it.id == id }?.takeIf { it.state == EditTaskState.FAILED } ?: return null
        val next = when (task.failedStep ?: EditTaskStep.RENDER) {
            EditTaskStep.RENDER -> EditTaskState.QUEUED
            EditTaskStep.UPLOAD -> EditTaskState.UPLOADING
            EditTaskStep.STORYBOARD -> EditTaskState.PROCESSING
        }
        changeTask(id) {
            it.copy(
                state = next,
                progress = if (next == EditTaskState.QUEUED) 0 else it.progress,
                failReason = null, failedStep = null, updatedAt = now,
            )
        }
        return next
    }

    override suspend fun deleteEditTask(id: Long) { tasks.update { list -> list.filterNot { it.id == id } } }

    override suspend fun touchFacets(refs: Collection<FacetRef>, usedAt: Long) {
        refs.forEach { recent[it] = usedAt }
    }

    override suspend fun facetRecent(): Map<FacetRef, Long> = recent.toMap()

    override suspend fun mergeFacetRecent(kind: Int, fromId: Long, toId: Long) {
        val from = recent.remove(FacetRef(kind, fromId)) ?: return
        val to = FacetRef(kind, toId)
        recent[to] = maxOf(from, recent[to] ?: Long.MIN_VALUE)
    }

    override suspend fun forgetFacetRecent(kind: Int, id: Long) {
        recent.remove(FacetRef(kind, id))
    }

    override suspend fun clearAll() {
        states.clear()
        draft = null
        recent.clear()
    }
}
