package com.faouzi.tv.data

import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Moments du générique de début d'un épisode, depuis TheIntroDB (base gratuite et collaborative, sans clé) :
 * le bouton « Passer l'intro » s'affiche pendant le vrai générique et saute exactement à sa fin.
 * Appel bloquant : hors du fil principal. Rien n'est envoyé d'autre que l'id TMDB, la saison et l'épisode.
 */
object Intro {
    /** Début et fin du générique, en ms. */
    data class Seg(val startMs: Long, val endMs: Long)

    private val cache = object : LinkedHashMap<String, Seg?>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Seg?>) = size > 60
    }

    private val simpsons = Regex("(?i)simpson")

    /**
     * Où « Passer l'intro » saute. Les Simpson : le gag du canapé est la fin du générique, on le garde
     * (on s'arrête 15 s avant la fin, ou à la moitié d'un générique court). Les autres séries : fin du générique.
     */
    fun skipTarget(seg: Seg, seriesTitle: String): Long {
        if (!simpsons.containsMatchIn(seriesTitle)) return seg.endMs
        val keep = minOf(15_000L, (seg.endMs - seg.startMs) / 2)
        return maxOf(seg.startMs, seg.endMs - keep)
    }

    fun of(tmdbId: Int, season: Int, episode: Int): Seg? {
        if (tmdbId <= 0 || season <= 0 || episode <= 0) return null
        val k = "$tmdbId:$season:$episode"
        synchronized(cache) { if (cache.containsKey(k)) return cache[k] }
        val seg = try {
            val url = "https://api.theintrodb.org/v4/media?tmdb_id=$tmdbId&season=$season&episode=$episode"
            XtreamApi.http.newCall(Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", "FaouziTV").build())
                .execute().use { r -> if (r.isSuccessful) parse(r.body!!.string()) else null }
        } catch (e: Exception) { null }
        synchronized(cache) { cache[k] = seg }
        return seg
    }

    /** Lit la réponse : un tableau « intro » de segments { start_ms, end_ms } (start_ms vide = début). */
    fun parse(json: String): Seg? {
        val root = try { JSONObject(json) } catch (e: Exception) { return null }
        val arr = find(root, "intro") ?: return null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val end = if (o.isNull("end_ms")) -1L else o.optLong("end_ms", -1L)
            val start = if (o.isNull("start_ms")) 0L else o.optLong("start_ms", 0L)
            // Un générique de plus de 5 minutes, ou sans fin : pas fiable
            if (end > start && end - start in 5_000L..300_000L) return Seg(start, end)
        }
        return null
    }

    private fun find(o: JSONObject, key: String): JSONArray? {
        o.optJSONArray(key)?.let { return it }
        val it = o.keys()
        while (it.hasNext()) {
            when (val v = o.opt(it.next())) {
                is JSONObject -> find(v, key)?.let { a -> return a }
            }
        }
        return null
    }
}
