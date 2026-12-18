package com.xenyaa.videoshot.ui.lightbox

import androidx.compose.ui.graphics.ImageBitmap
import com.xenyaa.videoshot.data.repo.model.ShotRow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow

/** 假的 720p：[disk] 是「硬碟上有」的圖，[image]、[preload] 讀到就放進 [memory]（[peek] 看得到）；[seen] 記 [image] 讀過的（算看過） */
class FakeLightboxHd : LightboxHd {
    val disk = mutableMapOf<Long, ImageBitmap>()
    val memory = mutableMapOf<Long, ImageBitmap>()
    val viewed = mutableListOf<ShotRow?>()
    val seen = mutableListOf<Long>()
    val paused = mutableListOf<Boolean>()

    /** 每次告訴背景的前後張（照片編號） */
    val nearby = mutableListOf<List<Long>>()

    /** 【截圖】等它才回 */
    var shot: CompletableDeferred<ByteArray?> = CompletableDeferred()
    override val written = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    override val blocked = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    private var noticeTaken = false

    override fun takeBlockedNotice(): Boolean = !noticeTaken.also { noticeTaken = true }

    override fun peek(shotId: Long): ImageBitmap? = memory[shotId]

    override suspend fun image(shot: ShotRow): ImageBitmap? = disk[shot.id]?.also {
        seen += shot.id
        memory[shot.id] = it
    }

    override suspend fun preload(shot: ShotRow) {
        disk[shot.id]?.let { memory[shot.id] = it }
    }

    override fun view(shot: ShotRow?) {
        viewed += shot
    }

    override suspend fun screenshot(shot: ShotRow): ByteArray? = this.shot.await()

    override fun neighbors(shots: List<ShotRow>) {
        nearby += shots.map { it.id }
    }

    override fun setPaused(paused: Boolean) {
        this.paused += paused
    }

    override fun evict(shotId: Long) {
        memory.remove(shotId)
    }
}
