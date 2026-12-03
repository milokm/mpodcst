package com.meupodcast.app

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class PState(
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val art: String = "",
    val playing: Boolean = false,
    val pos: Long = 0L,
    val dur: Long = 0L,
    val speed: Float = 1f,
)

/** Fala com o PlaybackService através de um MediaController. */
object PlayerController {
    private var controller: MediaController? = null
    private var started = false
    val state = MutableStateFlow(PState())

    fun connect(ctx: Context) {
        if (started) return
        started = true
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = try {
                future.get()
            } catch (e: Exception) {
                started = false
                return@addListener
            }
            controller = c
            c.setPlaybackSpeed(Repo.speed)
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    refresh()
                    if (!player.isPlaying) savePosition()
                }
            })
            refresh()
        }, ContextCompat.getMainExecutor(ctx))

        CoroutineScope(Dispatchers.Main).launch {
            var tick = 0
            while (true) {
                delay(500)
                refresh()
                if (++tick % 10 == 0) savePosition()
            }
        }
    }

    private fun refresh() {
        val c = controller ?: return
        val item = c.currentMediaItem
        val md = c.mediaMetadata
        state.value = PState(
            mediaId = item?.mediaId?.takeIf { it.isNotEmpty() },
            title = md.title?.toString() ?: "",
            artist = md.artist?.toString() ?: "",
            art = md.artworkUri?.toString() ?: "",
            playing = c.isPlaying,
            pos = c.currentPosition.coerceAtLeast(0L),
            dur = if (c.duration == C.TIME_UNSET) 0L else c.duration.coerceAtLeast(0L),
            speed = c.playbackParameters.speed,
        )
    }

    private fun savePosition() {
        val s = state.value
        val id = s.mediaId ?: return
        if (s.pos > 0) Repo.setPos(id, s.pos)
    }

    /** Toca o episódio; se já for o atual, alterna play/pause. */
    fun play(e: Episode) {
        val c = controller ?: return
        if (c.currentMediaItem?.mediaId == e.id) {
            if (c.isPlaying) c.pause() else c.play()
            return
        }
        savePosition()
        val local = Repo.downloads.value[e.id]
        val uri = if (local != null) Uri.fromFile(File(local)) else Uri.parse(e.audioUrl)
        val meta = MediaMetadata.Builder()
            .setTitle(e.title)
            .setArtist(e.podcastTitle)
            .apply { if (e.image.isNotBlank()) setArtworkUri(Uri.parse(e.image)) }
            .build()
        val item = MediaItem.Builder()
            .setMediaId(e.id)
            .setUri(uri)
            .setMediaMetadata(meta)
            .build()
        c.setMediaItem(item, Repo.getPos(e.id))
        c.setPlaybackSpeed(Repo.speed)
        c.prepare()
        c.play()
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
    }

    fun back() {
        controller?.seekBack()
    }

    fun forward() {
        controller?.seekForward()
    }

    fun setSpeed(s: Float) {
        Repo.speed = s
        controller?.setPlaybackSpeed(s)
        refresh()
    }
}
