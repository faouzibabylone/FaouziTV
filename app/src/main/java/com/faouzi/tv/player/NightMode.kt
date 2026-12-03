package com.faouzi.tv.player

import android.media.audiofx.DynamicsProcessing
import android.os.Build

/**
 * Mode nuit : compresse le son (explosions moins fortes, dialogues plus audibles).
 * Fonctionne quand le son est décodé par la Fire TV ; sans effet en sortie Dolby directe (passthrough).
 */
object NightMode {
    private var effect: Any? = null

    fun apply(audioSessionId: Int, on: Boolean) {
        release()
        if (!on || Build.VERSION.SDK_INT < 28 || audioSessionId <= 0) return
        try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                false, 0, false, 0, false, 0, true,
            ).build()
            val dp = DynamicsProcessing(0, audioSessionId, cfg)
            // attaque 5 ms, relâche 200 ms, ratio 4:1 au-dessus de -24 dB, puis +10 dB pour remonter les voix
            dp.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 5f, 200f, 4f, -24f, 10f))
            dp.enabled = true
            effect = dp
        } catch (_: Throwable) { effect = null }
    }

    fun release() {
        try { if (Build.VERSION.SDK_INT >= 28) (effect as? DynamicsProcessing)?.release() } catch (_: Throwable) { }
        effect = null
    }
}
