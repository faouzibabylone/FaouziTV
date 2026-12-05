package com.faouzi.tv.util

/**
 * Les fournisseurs donnent souvent les affiches TMDB en très grande taille (« original », 2000 px et plus).
 * Sur la Fire TV, on demande directement une taille adaptée : téléchargement et décodage bien plus rapides.
 */
object Img {
    private val tmdb = Regex("^(https?://image\\.tmdb\\.org/t/p/)[^/]+/")

    /** Affiche (vignette ~ 210 px de large à l'écran). */
    fun poster(url: String?): String? = resize(url, "w342")

    /** Grande image de fond (bannière, fiche). */
    fun backdrop(url: String?): String? = resize(url, "w1280")

    private fun resize(url: String?, size: String): String? {
        if (url == null) return null
        val m = tmdb.find(url) ?: return url
        return m.groupValues[1] + size + "/" + url.substring(m.range.last + 1)
    }
}
