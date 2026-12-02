package com.faouzi.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Catalogue en mémoire + cache disque des listes du fournisseur. */
class Catalog(private val context: Context, private val store: UserStore) {

    var api: XtreamApi? = null
        private set

    var version by mutableIntStateOf(0)
        private set

    var liveCategories: List<Category> = emptyList(); private set
    var movieCategories: List<Category> = emptyList(); private set
    var seriesCategories: List<Category> = emptyList(); private set
    var channels: List<LiveChannel> = emptyList(); private set
    var movies: List<VodItem> = emptyList(); private set
    var series: List<VodItem> = emptyList(); private set

    private var channelById: Map<Int, LiveChannel> = emptyMap()
    private var movieById: Map<Int, VodItem> = emptyMap()
    private var seriesById: Map<Int, VodItem> = emptyMap()
    private var catByKey: Map<String, Category> = emptyMap()
    private var searchIndex: List<Pair<String, Any>> = emptyList()
    private var vodByCat: Map<String, List<VodItem>> = emptyMap()

    private val dir get() = File(context.filesDir, "catalog").apply { mkdirs() }

    private val files = listOf(
        "get_live_categories", "get_live_streams",
        "get_vod_categories", "get_vod_streams",
        "get_series_categories", "get_series",
    )

    fun setCredentials(c: Credentials?) {
        api = c?.let { XtreamApi(it) }
    }

    fun hasCache() = files.all { File(dir, "$it.json").exists() }

    /** Télécharge tout depuis le fournisseur puis recharge. */
    suspend fun refresh(onStep: (String) -> Unit = {}) = withContext(Dispatchers.IO) {
        val a = api ?: return@withContext
        val labels = mapOf(
            "get_live_categories" to "catégories TV", "get_live_streams" to "chaînes TV",
            "get_vod_categories" to "catégories films", "get_vod_streams" to "films",
            "get_series_categories" to "catégories séries", "get_series" to "séries",
        )
        for (f in files) {
            withContext(Dispatchers.Main) { onStep("Téléchargement des ${labels[f]}…") }
            a.download(f, File(dir, "$f.json"))
        }
        store.lastRefresh = System.currentTimeMillis()
        withContext(Dispatchers.Main) { onStep("Préparation du catalogue…") }
        load()
    }

    /** Les films / séries sont chargés (l'accueil peut s'afficher). */
    var vodReady by mutableStateOf(false)
        private set
    var vodError by mutableStateOf<String?>(null)

    /** Charge tout le catalogue depuis le cache disque. */
    suspend fun load() {
        loadLive()
        loadVod()
    }

    /** Étape 1 (rapide) : chaînes TV, pour démarrer tout de suite sur la dernière chaîne. */
    suspend fun loadLive() = withContext(Dispatchers.Default) {
        val a = api ?: return@withContext
        coroutineScope {
            val lc = async { a.parseCategories(File(dir, "get_live_categories.json"), ContentType.LIVE) }
            val ch = async {
                val json = File(dir, "get_live_streams.json"); val bin = File(dir, "live.bin")
                (if (CatalogCache.isFresh(bin, json)) CatalogCache.readLive(bin) else null)
                    ?: a.parseLive(json).also { try { CatalogCache.writeLive(bin, it) } catch (_: Exception) { } }
            }
            // Les fournisseurs listent parfois deux fois le même id : on dédoublonne (sinon les listes plantent)
            val newLiveCats = lc.await().distinctBy { it.id }
            val newChannels = ch.await().distinctBy { it.id }.sortedWith(compareBy({ it.num == 0 }, { it.num }))
            withContext(Dispatchers.Main) {
                liveCategories = newLiveCats
                channels = newChannels
                channelById = newChannels.associateBy { it.id }
                catByKey = (newLiveCats + movieCategories + seriesCategories).associateBy { it.key }
                version++
            }
        }
    }

    /** Étape 2 (plus lourde) : films, séries et index de recherche. */
    suspend fun loadVod() {
        try {
            vodError = null
            loadVodInner()
        } catch (e: Throwable) {
            vodError = "${e.javaClass.simpleName}: ${e.message}"
            vodReady = true
        }
    }

    private suspend fun loadVodInner() = withContext(Dispatchers.Default) {
        val a = api ?: return@withContext
        coroutineScope {
            val mc = async { a.parseCategories(File(dir, "get_vod_categories.json"), ContentType.MOVIE) }
            val sc = async { a.parseCategories(File(dir, "get_series_categories.json"), ContentType.SERIES) }
            val mv = async {
                val json = File(dir, "get_vod_streams.json"); val bin = File(dir, "movies.bin")
                (if (CatalogCache.isFresh(bin, json)) CatalogCache.readVod(bin, ContentType.MOVIE) else null)
                    ?: a.parseMovies(json).also { try { CatalogCache.writeVod(bin, it) } catch (_: Exception) { } }
            }
            val se = async {
                val json = File(dir, "get_series.json"); val bin = File(dir, "series.bin")
                (if (CatalogCache.isFresh(bin, json)) CatalogCache.readVod(bin, ContentType.SERIES) else null)
                    ?: a.parseSeries(json).also { try { CatalogCache.writeVod(bin, it) } catch (_: Exception) { } }
            }
            val newMovieCats = mc.await().distinctBy { it.id }
            val newSeriesCats = sc.await().distinctBy { it.id }
            val cats = (newMovieCats + newSeriesCats).associateBy { it.key }
            // Pré-calculs (titre propre, année, genres, alphabet, langue) une fois pour toutes
            val genreSets = HashMap<String, Set<String>>()
            fun enrich(it: VodItem): VodItem {
                val c = cats["${it.type.key}:${it.categoryId}"]
                val title = Tags.cleanTitle(it.name)
                val gText = (c?.cleanName ?: "") + " " + it.genre
                val g = genreSets.getOrPut(gText) { Tags.genresOf(gText) }
                return it.copy(
                    title = title, yearInt = Tags.yearOf(it.name, it.year), genreIds = g,
                    latin = Tags.isLatin(title), norm = Tags.normalize(title), lang = c?.lang ?: "",
                )
            }
            val newMovies = mv.await().distinctBy { it.id }.map { enrich(it) }
            val newSeries = se.await().distinctBy { it.id }.map { enrich(it) }
            val chs = withContext(Dispatchers.Main) { channels }
            val idx = ArrayList<Pair<String, Any>>(chs.size + newMovies.size + newSeries.size)
            chs.forEach { idx += Tags.normalize(it.name) to it }
            newMovies.forEach { idx += it.norm to it }
            newSeries.forEach { idx += it.norm to it }
            val byCat = newMovies.groupBy { "movie:${it.categoryId}" } + newSeries.groupBy { "series:${it.categoryId}" }
            val newMovieById = newMovies.associateBy { it.id }
            val newSeriesById = newSeries.associateBy { it.id }
            withContext(Dispatchers.Main) {
                movieCategories = newMovieCats; seriesCategories = newSeriesCats
                movies = newMovies; series = newSeries
                movieById = newMovieById
                seriesById = newSeriesById
                catByKey = (liveCategories + newMovieCats + newSeriesCats).associateBy { it.key }
                searchIndex = idx
                vodByCat = byCat
                rowCache.clear()
                vodReady = true
                version++
            }
        }
    }

    fun channel(id: Int) = channelById[id]

    /** Autres versions du même titre (VF, VOSTFR, 4K…), meilleure qualité d'abord. */
    fun versionsOf(item: VodItem): List<VodItem> =
        vodItems(item.type).filter { it.norm == item.norm && it.norm.isNotEmpty() }
            .sortedWith(compareByDescending<VodItem> { it.lang == "FR" }.thenByDescending { Tags.quality(it.name) })
    fun movie(id: Int) = movieById[id]
    fun seriesItem(id: Int) = seriesById[id]
    fun category(type: ContentType, id: String) = catByKey["${type.key}:$id"]
    fun categoryOf(item: VodItem) = category(item.type, item.categoryId)

    fun vodItems(type: ContentType) = if (type == ContentType.MOVIE) movies else series
    fun categories(type: ContentType) = when (type) {
        ContentType.LIVE -> liveCategories
        ContentType.MOVIE -> movieCategories
        ContentType.SERIES -> seriesCategories
    }

    fun visibleCategories(type: ContentType): List<Category> {
        val hidden = store.hiddenCategories
        return categories(type).filter { !hidden.contains(it.key) }
    }

    fun countOf(c: Category): Int = if (c.type == ContentType.LIVE) channels.count { it.categoryId == c.id } else vodByCat[c.key]?.size ?: 0

    fun itemByKey(key: String): Any? {
        val id = key.substringAfter(':').toIntOrNull() ?: return null
        return when {
            key.startsWith("live:") -> channelById[id]
            key.startsWith("movie:") -> movieById[id]
            key.startsWith("series:") -> seriesById[id]
            else -> null
        }
    }

    // ---------- TV en direct ----------

    /** Chaînes d'un groupe ("fav", "all" ou id de catégorie), favoris en tête. */
    /** Catégories TV françaises (si le fournisseur ne met aucun préfixe, tout est considéré comme français). */
    fun frenchLiveCategories(): List<Category> {
        val visible = visibleCategories(ContentType.LIVE)
        val fr = visible.filter { it.lang == "FR" }
        return if (fr.isEmpty()) visible else fr
    }

    /** Catégories TV des autres pays (rangées dans « Autres pays »). */
    fun otherLiveCategories(): List<Category> {
        val frIds = frenchLiveCategories().map { it.id }.toSet()
        return visibleCategories(ContentType.LIVE).filter { it.id !in frIds }
    }

    fun channelsOf(group: String): List<LiveChannel> {
        val base = when (group) {
            "fav" -> return store.favoriteKeys("live").mapNotNull { k -> k.substringAfter(':').toIntOrNull()?.let { channelById[it] } }
            "all" -> {
                val fr = frenchLiveCategories().map { it.id }.toSet()
                channels.filter { it.categoryId in fr }
            }
            else -> channels.filter { it.categoryId == group }
        }
        val (fav, rest) = base.partition { store.isFavorite(it.key) }
        return fav + rest
    }

    // ---------- Films / séries ----------

    private val rowCache = HashMap<String, List<VodItem>>()

    fun itemsOfCategory(type: ContentType, catId: String, sort: String = "recent"): List<VodItem> {
        val cacheKey = "${type.key}:$catId:$sort"
        return rowCache.getOrPut(cacheKey) {
            val items = vodByCat["${type.key}:$catId"] ?: emptyList()
            sortItems(items, sort)
        }
    }

    fun sortItems(items: List<VodItem>, sort: String) = when (sort) {
        "rating" -> items.sortedByDescending { it.rating }
        "az" -> items.sortedBy { it.norm.ifEmpty { Tags.normalize(it.name) } }
        else -> items.sortedByDescending { it.added }
    }

    private fun langAllowed(item: VodItem, langs: Set<String>): Boolean {
        val c = categoryOf(item) ?: return langs.contains("")
        return langs.contains(c.lang) && !store.hiddenCategories.contains(c.key)
    }

    fun homeCategories(type: ContentType): List<Category> {
        val langs = store.effectiveLanguages()
        return visibleCategories(type).filter { langs.contains(it.lang) }
    }

    fun recentlyAdded(type: ContentType, limit: Int = 40): List<VodItem> {
        val langs = store.effectiveLanguages()
        return vodItems(type).asSequence().filter { langAllowed(it, langs) }
            .sortedByDescending { it.added }.take(limit).toList()
    }

    fun favorites(type: ContentType): List<VodItem> =
        store.favoriteKeys(type.key).mapNotNull { itemByKey(it) as? VodItem }

    private val genreCache = ConcurrentHashMap<String, Set<String>>()

    /** Genres d'un titre (mis en cache : le calcul est coûteux sur de gros catalogues). */
    fun genresOf(item: VodItem): Set<String> = item.genreIds

    private fun score(item: VodItem, prefGenres: Set<String> = store.genres): Double {
        val gs = genresOf(item)
        var s = 0.0
        gs.forEach { g ->
            if (prefGenres.contains(g)) s += 3.0
            s += store.genreLike(g).coerceAtMost(10) * 1.0
        }
        s += store.catLike("${item.type.key}:${item.categoryId}").coerceAtMost(10) * 1.5
        s += item.rating / 2.0
        return s
    }

    /** « Pour toi » : selon genres choisis + historique (> 10 min), sans titres déjà vus. */
    fun forYou(type: ContentType, limit: Int = 30): List<VodItem> {
        if (!store.hasTasteSignal()) return emptyList()
        val langs = store.effectiveLanguages()
        val rnd = Random(sessionSeed + type.ordinal)
        return vodItems(type).asSequence()
            .filter { langAllowed(it, langs) && it.image != null }
            .filter { !store.isFinished(it.key) && store.progressOf(it.key) == null && !store.isFavorite(it.key) }
            .map { it to score(it) + rnd.nextDouble() * 2.0 }
            .filter { it.second > 3.0 }
            .sortedByDescending { it.second }
            .take(limit).map { it.first }.toList()
    }

    /** Bannière : 5 titres récents (30 j), bien notés, avec image, filtrés par langues/goûts. Change à chaque lancement. */
    fun bannerItems(type: ContentType): List<VodItem> {
        val langs = store.effectiveLanguages()
        val now = System.currentTimeMillis() / 1000
        val pool = vodItems(type).filter { langAllowed(it, langs) && it.image != null }
        val recent = pool.filter { it.added > now - 30L * 86400 }
        val base = (if (recent.size >= 5) recent else pool)
            .map { it to score(it) + it.rating }
            .sortedByDescending { it.second }
            .take(25).map { it.first }
        val rnd = Random(sessionSeed + 10 + type.ordinal)
        return base.shuffled(rnd).take(5)
    }

    fun search(query: String, limit: Int = 60): Triple<List<LiveChannel>, List<VodItem>, List<VodItem>> {
        val q = Tags.normalize(query.trim())
        if (q.length < 2) return Triple(emptyList(), emptyList(), emptyList())
        val ch = ArrayList<LiveChannel>(); val mv = ArrayList<VodItem>(); val se = ArrayList<VodItem>()
        for ((name, obj) in searchIndex) {
            if (!name.contains(q)) continue
            when (obj) {
                is LiveChannel -> if (ch.size < limit) ch += obj
                is VodItem -> if (obj.type == ContentType.MOVIE) { if (mv.size < limit) mv += obj } else if (se.size < limit) se += obj
            }
        }
        val byStart = compareByDescending<VodItem> { Tags.normalize(it.name).startsWith(q) }.thenByDescending { it.added }
        return Triple(ch, mv.sortedWith(byStart), se.sortedWith(byStart))
    }

    /** Langues détectées dans les catégories films + séries, avec nombre de catégories. */
    fun detectedLanguages(): List<Pair<String, Int>> =
        (movieCategories + seriesCategories).groupingBy { it.lang }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

    // ---------- Détails (cache mémoire) ----------
    private val movieInfoCache = ConcurrentHashMap<Int, MovieInfo>()
    private val seriesInfoCache = ConcurrentHashMap<Int, SeriesInfo>()
    private val epgCache = ConcurrentHashMap<Int, Pair<Long, List<EpgEntry>>>()

    fun cachedSeriesInfo(id: Int) = seriesInfoCache[id]
    fun cachedMovieInfo(id: Int) = movieInfoCache[id]

    suspend fun movieInfo(id: Int): MovieInfo? = movieInfoCache[id] ?: withContext(Dispatchers.IO) {
        try { api?.vodInfo(id)?.also { movieInfoCache[id] = it } } catch (e: Exception) { null }
    }

    suspend fun seriesInfo(id: Int): SeriesInfo? = seriesInfoCache[id] ?: withContext(Dispatchers.IO) {
        try { api?.seriesInfo(id)?.also { seriesInfoCache[id] = it } } catch (e: Exception) { null }
    }

    fun cachedEpg(streamId: Int): List<EpgEntry>? = epgCache[streamId]?.second

    suspend fun epg(streamId: Int): List<EpgEntry> {
        val c = epgCache[streamId]
        val now = System.currentTimeMillis()
        if (c != null && now - c.first < 10 * 60_000 && (c.second.isEmpty() || c.second.last().end > now)) return c.second
        return withContext(Dispatchers.IO) {
            val list = try { api?.shortEpg(streamId, 10) ?: emptyList() } catch (e: Exception) { emptyList() }
            val current = list.filter { it.end > now }
            epgCache[streamId] = now to current
            current
        }
    }

    companion object {
        val sessionSeed = System.currentTimeMillis().toInt()
    }
}
