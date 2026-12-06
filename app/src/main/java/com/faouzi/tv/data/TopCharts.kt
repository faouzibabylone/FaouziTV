package com.faouzi.tv.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.faouzi.tv.util.SearchMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/**
 * Vrai Top 10 : tendances de la semaine (TMDB), publiées chaque matin par GitHub Actions dans un petit
 * fichier public (aucune clé dans l'app). L'accueil les croise avec le catalogue du fournisseur.
 * Sans fichier (pas encore configuré, ou trop vieux), l'app garde son Top 10 calculé.
 */
object TopCharts {
    data class Entry(val title: String, val original: String, val year: Int)
    class Charts(val updated: Long, val movies: List<Entry>, val series: List<Entry>)

    private val URL = "https://raw.githubusercontent.com/${com.faouzi.tv.BuildConfig.UPDATE_REPO}/top10/top10.json"
    private const val MAX_AGE_S = 14L * 86400 // au-delà, on ne s'y fie plus

    @Volatile var charts: Charts? = null
        private set

    /** Change quand un nouveau Top 10 arrive (l'accueil se recalcule). */
    var version by mutableIntStateOf(0)
        private set

    private fun file(dir: File) = File(dir, "top10.json")

    fun parse(text: String): Charts? = try {
        val o = JSONObject(text)
        fun list(key: String): List<Entry> {
            val a = o.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).mapNotNull { i ->
                val e = a.optJSONObject(i) ?: return@mapNotNull null
                val t = e.optString("t")
                if (t.isBlank()) null else Entry(t, e.optString("o"), e.optInt("y"))
            }
        }
        Charts(o.optLong("updated"), list("movies"), list("series")).takeIf { it.movies.size + it.series.size >= 10 }
    } catch (e: Exception) { null }

    /** Lit le dernier Top 10 enregistré (rapide, au démarrage). */
    fun load(dir: File) {
        val f = file(dir)
        if (charts == null && f.exists()) charts = parse(f.readText())
    }

    /** Télécharge le Top 10 s'il date de plus de 6 h. */
    suspend fun refresh(dir: File) = withContext(Dispatchers.IO) {
        load(dir)
        val f = file(dir)
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 6 * 3600_000L) return@withContext
        try {
            val req = Request.Builder().url(URL).build()
            XtreamApi.http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext
                val text = r.body?.string() ?: return@withContext
                val c = parse(text) ?: return@withContext
                f.writeText(text)
                val changed = c.updated != charts?.updated
                charts = c
                if (changed) withContext(Dispatchers.Main) { version++ }
            }
        } catch (_: Exception) { }
    }

    private fun key(s: String) = SearchMatch.compact(SearchMatch.simplify(s))

    @Volatile private var chartedKeys: Pair<Charts, Set<String>>? = null

    /** Vrai si ce titre figure dans le Top France du moment (titre français ou original). */
    fun charted(item: VodItem): Boolean {
        val c = charts ?: return false
        if (System.currentTimeMillis() / 1000 - c.updated > MAX_AGE_S) return false
        val keys = chartedKeys?.takeIf { it.first === c }?.second ?: HashSet<String>().also { set ->
            c.movies.forEach { e -> listOf(e.title, e.original).filter { it.isNotBlank() }.forEach { set += "movie:" + key(it) } }
            c.series.forEach { e -> listOf(e.title, e.original).filter { it.isNotBlank() }.forEach { set += "series:" + key(it) } }
            chartedKeys = c to set
        }
        return "${item.type.key}:${key(item.title)}" in keys
    }

    /**
     * Titres du Top 10 présents dans le catalogue, dans l'ordre du classement.
     * [pool] = titres autorisés sur l'accueil (langues FR/EN, catégories visibles).
     */
    fun match(pool: List<VodItem>, movies: Boolean, series: Boolean, limit: Int = 10): List<VodItem> {
        val c = charts ?: return emptyList()
        if (System.currentTimeMillis() / 1000 - c.updated > MAX_AGE_S) return emptyList()
        val idx = HashMap<String, MutableList<VodItem>>()
        for (it in pool) idx.getOrPut(key(it.title)) { ArrayList(2) } += it
        fun find(e: Entry, type: ContentType): VodItem? =
            listOf(e.title, e.original).filter { it.isNotBlank() }.map { key(it) }.distinct()
                .flatMap { idx[it].orEmpty() }
                .firstOrNull { it.type == type && (e.year == 0 || it.yearInt == 0 || kotlin.math.abs(it.yearInt - e.year) <= 1) }
        val m = if (movies) c.movies.mapNotNull { find(it, ContentType.MOVIE) } else emptyList()
        val s = if (series) c.series.mapNotNull { find(it, ContentType.SERIES) } else emptyList()
        // Accueil : films et séries en alternance
        val merged = if (movies && series) (0 until maxOf(m.size, s.size)).flatMap { i -> listOfNotNull(m.getOrNull(i), s.getOrNull(i)) } else m + s
        return merged.distinctBy { it.key }.take(limit)
    }
}
