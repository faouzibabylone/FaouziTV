package com.faouzi.tv.util

import kotlin.math.abs
import kotlin.math.roundToInt

/** Choix du mode d'affichage qui correspond à la fréquence d'image d'un film (24p → 24 Hz, 25p → 50 Hz…). */
object FrameRate {
    data class Mode(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

    /**
     * Renvoie l'id du mode à demander, ou null s'il n'y a rien à changer (fréquence inconnue, mode actuel déjà bon,
     * ou aucun mode compatible à la même résolution).
     */
    fun pick(modes: List<Mode>, current: Mode, fps: Float): Int? {
        if (fps < 10f || fps > 121f) return null
        fun multiple(rate: Float): Int? {
            val k = rate / fps
            val r = k.roundToInt()
            return if (r in 1..3 && abs(k - r) < 0.01f) r else null
        }
        if (multiple(current.refreshRate) != null) return null
        return modes.asSequence()
            .filter { it.width == current.width && it.height == current.height }
            .mapNotNull { m -> multiple(m.refreshRate)?.let { m to it } }
            .sortedWith(compareBy<Pair<Mode, Int>> { it.second }.thenBy { abs(it.first.refreshRate / it.second - fps) })
            .firstOrNull()?.first?.id
    }
}
