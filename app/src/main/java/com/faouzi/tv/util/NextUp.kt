package com.faouzi.tv.util

/**
 * Moment où « Épisode suivant dans 10 s » s'affiche à la fin d'un épisode.
 * Kaamelott : des scènes suivent le générique, donc rien ne s'affiche avant la fin
 * et l'épisode suivant ne démarre qu'une fois la vidéo vraiment terminée.
 */
object NextUp {
    private val postCredits = Regex("(?i)kaamelott?")

    /** La série a des scènes après le générique : on laisse l'épisode aller jusqu'au bout. */
    fun playsToEnd(seriesTitle: String): Boolean = postCredits.containsMatchIn(seriesTitle)

    /** Vrai s'il faut lancer le compte à rebours (20 dernières secondes), positions en ms. */
    fun showCountdown(seriesTitle: String, position: Long, duration: Long): Boolean =
        !playsToEnd(seriesTitle) && duration > 60_000 && duration - position in 1..20_000
}
