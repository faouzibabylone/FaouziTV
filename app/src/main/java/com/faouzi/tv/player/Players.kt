package com.faouzi.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.faouzi.tv.data.XtreamApi

object Players {
    @OptIn(UnstableApi::class)
    fun create(context: Context, live: Boolean): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(XtreamApi.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val extractors = DefaultExtractorsFactory()
            .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
            .setConstantBitrateSeekingEnabled(true)
        // Mémoire tampon plafonnée en octets : sans plafond, Media3 peut garder jusqu'à ~140 Mo de vidéo d'avance
        // dans la mémoire de l'appli. Sur la Fire TV Stick (256 Mo pour l'appli, catalogue déjà chargé), ça faisait
        // ramer puis fermer l'appli en plein épisode. Les TV avec plus de mémoire gardent une marge plus large.
        val heapMb = Runtime.getRuntime().maxMemory() shr 20
        val capMb = when {
            heapMb <= 300 -> if (live) 16 else 32
            else -> if (live) 32 else 64
        }
        val loadControl = if (live) {
            DefaultLoadControl.Builder().setBufferDurationsMs(10_000, 40_000, 1_500, 3_000)
                .setTargetBufferBytes(capMb * 1024 * 1024).setPrioritizeTimeOverSizeThresholds(false).build()
        } else {
            DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 2_500, 5_000)
                .setTargetBufferBytes(capMb * 1024 * 1024).setPrioritizeTimeOverSizeThresholds(false).build()
        }
        // EXTENSION_RENDERER_MODE_ON : FFmpeg ne sert que si la Fire TV ne sait pas décoder la piste (DTS, TrueHD…)
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http, extractors))
            .setLoadControl(loadControl)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
    }
}

/** Classe une erreur Media3 : HTTP (avec son code), réseau, format, ou autre. */
@OptIn(UnstableApi::class)
fun classifyError(e: androidx.media3.common.PlaybackException): Pair<com.faouzi.tv.util.PlayErrorKind, Int?> {
    var c: Throwable? = e
    while (c != null) {
        if (c is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
            return com.faouzi.tv.util.PlayErrorKind.HTTP to c.responseCode
        }
        c = c.cause
    }
    val code = e.errorCode
    return when {
        code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> com.faouzi.tv.util.PlayErrorKind.HTTP to null
        code in 2000..2999 -> com.faouzi.tv.util.PlayErrorKind.NETWORK to null
        code in 4000..4999 -> com.faouzi.tv.util.PlayErrorKind.FORMAT to null // décodeur absent (DTS…)
        else -> com.faouzi.tv.util.PlayErrorKind.OTHER to null
    }
}
