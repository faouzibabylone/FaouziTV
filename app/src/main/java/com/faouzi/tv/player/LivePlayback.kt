package com.faouzi.tv.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.faouzi.tv.data.Catalog
import com.faouzi.tv.data.LiveChannel
import com.faouzi.tv.data.UserStore

/** Lecteur TV en direct partagé (aperçu + plein écran), avec reconnexion automatique. */
class LivePlayback(private val context: Context, private val store: UserStore, private val catalog: Catalog) {

    private var _player: ExoPlayer? = null
    val player: ExoPlayer
        get() = _player ?: Players.create(context, live = true).also { p ->
            _player = p
            p.addListener(listener)
        }

    var current by mutableStateOf<LiveChannel?>(null)
        private set
    var status by mutableStateOf("")
        private set

    /** Chaîne regardée juste avant (touche ← en plein écran). */
    var previous: LiveChannel? = null
        private set
    private var lastPlayed: LiveChannel? = null

    private val handler = Handler(Looper.getMainLooper())
    private var retries = 0
    private var formatIndex = 0
    private var workingFormat: String? = null
    private var lastError: String? = null

    private fun formats(): List<String> = when (store.streamFormat) {
        "ts" -> listOf("ts")
        "hls" -> listOf("m3u8")
        else -> listOfNotNull(workingFormat).plus(listOf("ts", "m3u8")).distinct()
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) {
                retries = 0; status = ""
                if (store.streamFormat == "auto") workingFormat = formats().getOrNull(formatIndex)
            }
            if (state == Player.STATE_ENDED) scheduleRetry()
        }

        override fun onPlayerError(error: PlaybackException) {
            val (kind, http) = classifyError(error)
            lastError = com.faouzi.tv.util.ProviderErrors.message(kind, http)
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                player.seekToDefaultPosition(); player.prepare(); return
            }
            // En auto : on essaie d'abord l'autre format
            val fmts = formats()
            if (retries == 0 && formatIndex + 1 < fmts.size) {
                formatIndex++
                start(current ?: return, keepFormatIndex = true)
                return
            }
            scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        val ch = current ?: return
        if (retries >= 6) { status = (lastError ?: "Flux indisponible.") + " Change de chaîne ou réessaie plus tard."; return }
        retries++
        status = "Reconnexion… ($retries/6)"
        val delay = 1000L * (1 shl (retries - 1)).coerceAtMost(16)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ if (current?.id == ch.id) { formatIndex = 0; start(ch, keepFormatIndex = true) } }, delay)
    }

    fun play(ch: LiveChannel) {
        if (current?.id == ch.id && player.playbackState != Player.STATE_IDLE && player.playerError == null) {
            player.playWhenReady = true; return
        }
        lastPlayed?.let { if (it.id != ch.id) previous = it }
        lastPlayed = ch
        retries = 0; formatIndex = 0; lastError = null
        handler.removeCallbacksAndMessages(null)
        start(ch, keepFormatIndex = false)
        store.lastLiveChannel = ch.id
        store.addRecentChannel(ch.id)
    }

    private fun start(ch: LiveChannel, keepFormatIndex: Boolean) {
        if (!keepFormatIndex) formatIndex = 0
        current = ch
        val api = catalog.api ?: return
        val ext = formats().getOrElse(formatIndex) { "ts" }
        val item = MediaItem.Builder()
            .setUri(api.liveUrl(ch.id, ext))
            .setMimeType(if (ext == "m3u8") MimeTypes.APPLICATION_M3U8 else MimeTypes.VIDEO_MP2T)
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(4_000).build())
            .build()
        status = if (retries == 0) "" else status
        player.setMediaItem(item)
        player.prepare()
        player.playWhenReady = true
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        _player?.stop()
        current = null
        status = ""
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        _player?.release()
        _player = null
        current = null
    }
}
