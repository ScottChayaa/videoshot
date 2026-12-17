package com.xenyaa.videoshot.ui.lightbox

import androidx.compose.ui.graphics.ImageBitmap
import com.xenyaa.videoshot.data.repo.model.ShotRow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow

/** 假的 720p：[disk] 是「硬碟上有」的圖，[image] 讀到就放進 [memory]（[peek] 看得到） */
class FakeLightboxHd : LightboxHd {
    val disk = mutableMapOf<Long, ImageBitmap>()
    val memory = mutableMapOf<Long, ImageBitmap>()
    val viewed = mutableListOf<ShotRow?>()
    val paused = mutableListOf<Boolean>()

    /** 【截圖】等它才回 */
    var shot: CompletableDeferred<ByteArray?> = CompletableDeferred()
    override val written = MutableSharedFlow<Long>(extraBufferCapacity = 8)

    override fun peek(shotId: Long): ImageBitmap? = memory[shotId]

    override suspend fun image(shot: ShotRow): ImageBitmap? = disk[shot.id]?.also { memory[shot.id] = it }

    override fun view(shot: ShotRow?) {
        viewed += shot
    }

    override suspend fun screenshot(shot: ShotRow): ByteArray? = this.shot.await()

    override fun setPaused(paused: Boolean) {
        this.paused += paused
    }

    override fun evict(shotId: Long) {
        memory.remove(shotId)
    }
}
