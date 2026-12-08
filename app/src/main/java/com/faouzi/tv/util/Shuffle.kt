package com.faouzi.tv.util

import com.faouzi.tv.data.Episode
import kotlin.random.Random

/**
 * « Épisode aléatoire » pour les sitcoms et séries comiques (Les Simpson, South Park, The Office, Malcolm…).
 * Fonctions pures, testées dans ShuffleTest.
 */
object Shuffle {
    private val known = Regex(
        "(?i)simpson|south\\s*park|the\\s*office|malcolm|friends|futurama|family\\s*guy|padre\\s*de\\s*familia|" +
            "american\\s*dad|how\\s*i\\s*met|big\\s*bang|brooklyn\\s*(nine|99)|scrubs|seinfeld|modern\\s*family|" +
            "parks\\s*and\\s*rec|kaamelott|bob'?s\\s*burgers|king\\s*of\\s*the\\s*hill|rick\\s*(and|&|et)\\s*morty|" +
            "always\\s*sunny|that\\s*'?70|two\\s*and\\s*a\\s*half|community|arrested\\s*development|sitcom"
    )
    private val comedy = Regex("(?i)com[ée]d|comedy|sitcom")
    private val simpsons = Regex("(?i)simpson")

    /** Série comique / sitcom : le bouton « Épisode aléatoire » est proposé. */
    fun eligible(title: String, genre: String): Boolean = known.containsMatchIn(title) || comedy.containsMatchIn(genre)

    /**
     * Épisodes où piocher : jamais les épisodes spéciaux (saison 0) ;
     * Les Simpson : seulement les saisons 7 à 22 (choix de Faouzi), sauf si aucune n'est disponible.
     */
    fun pool(title: String, episodes: List<Episode>): List<Episode> {
        val regular = episodes.filter { it.season > 0 }.ifEmpty { episodes }
        if (!simpsons.containsMatchIn(title)) return regular
        return regular.filter { it.season in 7..22 }.ifEmpty { regular }
    }

    /** Un épisode au hasard du [pool], en évitant ceux déjà vus pendant la séance ([avoid], ids) si possible. */
    fun pick(pool: List<Episode>, avoid: Set<String>, rnd: Random = Random.Default): Episode? {
        if (pool.isEmpty()) return null
        val fresh = pool.filter { it.id !in avoid }
        return (fresh.ifEmpty { pool }).random(rnd)
    }
}
