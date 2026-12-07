package com.faouzi.tv.data

import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Titre et résumé en français depuis TMDB, quand la clé TMDB de Faouzi est saisie dans Réglages.
 * La clé reste sur l'appareil (le dépôt est public). Rien n'est gardé dans les listes : seulement pour
 * la fiche et la bannière, avec un petit cache en mémoire.
 */
object Tmdb {
    data class Fr(val title: String, val overview: String, val genres: String = "", val id: Int = 0)

    /** Épisode TMDB : titre et résumé (en français si TMDB l'a), image, durée. */
    data class Ep(val title: String, val overview: String, val still: String?, val minutes: Int)

    private val seasons = object : LinkedHashMap<String, Map<Int, Ep>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<Int, Ep>>) = size > 12
    }

    /** Épisodes d'une saison (numéro d'épisode → infos). Appel bloquant : hors du fil principal. */
    fun season(key: String, tvId: Int, season: Int): Map<Int, Ep>? {
        if (key.isBlank() || tvId <= 0) return null
        val ck = "$tvId:$season"
        synchronized(seasons) { seasons[ck] }?.let { return it }
        fun load(lang: String): Map<Int, Ep>? = try {
            val arr = get("tv/$tvId/season/$season", key, emptyMap(), lang).optJSONArray("episodes")
            if (arr == null) null else (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.associate { e ->
                e.optInt("episode_number") to Ep(
                    e.optString("name").trim(), e.optString("overview").trim(),
                    e.optString("still_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w300$it" },
                    e.optInt("runtime"),
                )
            }
        } catch (e: Exception) { null }
        var m = load("fr-FR") ?: return null
        // Résumés pas encore traduits sur TMDB : l'anglais plutôt que rien
        if (m.values.any { it.overview.isBlank() }) load("en-US")?.let { en ->
            m = m.mapValues { (n, ep) -> if (ep.overview.isBlank()) ep.copy(overview = en[n]?.overview.orEmpty()) else ep }
        }
        return m.also { synchronized(seasons) { seasons[ck] = it } }
    }

    private const val API = "https://api.themoviedb.org/3/"
    private val cache = object : LinkedHashMap<String, Fr>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Fr>) = size > 150
    }

    private fun get(path: String, key: String, params: Map<String, String>, lang: String = "fr-FR"): JSONObject {
        val all = params.toMutableMap().apply { put("language", lang); if (key.length <= 40) put("api_key", key) }
        val q = all.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
        val req = Request.Builder().url("$API$path?$q").header("Accept", "application/json")
        if (key.length > 40) req.header("Authorization", "Bearer $key")
        XtreamApi.http.newCall(req.build()).execute().use { r ->
            if (r.code == 401) throw SecurityException("401")
            if (!r.isSuccessful) throw java.io.IOException("TMDB ${r.code}")
            return JSONObject(r.body!!.string())
        }
    }

    /** null si la clé marche, sinon un message pour l'écran. */
    fun checkKey(key: String): String? = try {
        get("configuration", key, emptyMap()); null
    } catch (e: SecurityException) { "Clé refusée par TMDB : vérifie que tu l'as copiée en entier."
    } catch (e: Exception) { "Pas de connexion à TMDB. Vérifie internet et réessaie." }

    /**
     * Titre et résumé français d'un film ou d'une série. [tmdbId] vient du fournisseur quand il le donne,
     * sinon on cherche par titre (+ année). Appel bloquant : à faire hors du fil principal.
     */
    fun fr(key: String, movie: Boolean, tmdbId: Int, title: String, year: Int): Fr? {
        if (key.isBlank()) return null
        val ck = "${if (movie) "m" else "s"}:$tmdbId:$title:$year"
        synchronized(cache) { cache[ck] }?.let { return it }
        val kind = if (movie) "movie" else "tv"
        fun search(withYear: Boolean): JSONObject? {
            if (title.isBlank()) return null
            val p = mutableMapOf("query" to title)
            if (withYear && year > 0) p[if (movie) "year" else "first_air_date_year"] = year.toString()
            return try { get("search/$kind", key, p).optJSONArray("results")?.optJSONObject(0) } catch (e: Exception) { null }
        }
        // L'identifiant TMDB donné par le fournisseur d'abord ; s'il est faux ou absent, recherche par titre
        val o = (if (tmdbId > 0) try { get("$kind/$tmdbId", key, emptyMap()) } catch (e: Exception) { null } else null)
            ?: search(true) ?: search(false) ?: return null
        val id = o.optInt("id")
        // La recherche ne donne pas les genres : on relit la fiche complète
        val full = if (o.has("genres") || id <= 0) o else try { get("$kind/$id", key, emptyMap()) } catch (e: Exception) { o }
        val t = full.optString(if (movie) "title" else "name").trim()
        // Pas de résumé français sur TMDB : on prend l'anglais plutôt que celui du fournisseur (parfois en arabe, en grec…)
        val ov = full.optString("overview").trim().ifEmpty {
            if (id > 0) try { get("$kind/$id", key, emptyMap(), "en-US").optString("overview").trim() } catch (e: Exception) { "" } else ""
        }
        val g = full.optJSONArray("genres")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } } }.orEmpty()
        if (t.isEmpty() && ov.isEmpty()) return null
        return Fr(t, ov, g.joinToString(", "), id).also { synchronized(cache) { cache[ck] = it } }
    }
    private val people = object : LinkedHashMap<String, List<Triple<String, String, Int>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Triple<String, String, Int>>>) = size > 20
    }

    /**
     * Films et séries d'un acteur (titre français, titre original, année), du plus connu au moins connu.
     * null sans clé TMDB ou sans réseau. Appel bloquant : hors du fil principal.
     */
    fun personCredits(key: String, name: String): List<Triple<String, String, Int>>? {
        if (key.isBlank() || name.isBlank()) return null
        synchronized(people) { people[name.lowercase()] }?.let { return it }
        return try {
            val person = get("search/person", key, mapOf("query" to name)).optJSONArray("results")?.optJSONObject(0)
            val id = person?.optInt("id") ?: 0
            val cast = if (id > 0) get("person/$id/combined_credits", key, emptyMap()).optJSONArray("cast") else null
            val list = if (cast == null) emptyList() else (0 until cast.length()).mapNotNull { cast.optJSONObject(it) }
                .sortedByDescending { it.optDouble("popularity", 0.0) }
                .map { o ->
                    val movie = o.optString("media_type") != "tv"
                    val date = o.optString(if (movie) "release_date" else "first_air_date")
                    Triple(o.optString(if (movie) "title" else "name"), o.optString(if (movie) "original_title" else "original_name"),
                        date.take(4).toIntOrNull() ?: 0)
                }
            list.also { synchronized(people) { people[name.lowercase()] = it } }
        } catch (e: Exception) { null }
    }
}
