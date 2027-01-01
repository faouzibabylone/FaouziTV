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
import com.faouzi.tv.util.ChannelSort
import com.faouzi.tv.util.LangGuess
import com.faouzi.tv.util.CatalogGuard
import com.faouzi.tv.util.SearchMatch
import com.faouzi.tv.util.IdIndex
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

    private var channelById: IdIndex<LiveChannel> = IdIndex.empty()
    private var movieById: IdIndex<VodItem> = IdIndex.empty()
    private var seriesById: IdIndex<VodItem> = IdIndex.empty()
    private var catByKey: Map<String, Category> = emptyMap()
    /** Index de recherche : nom simplifié (sans espaces) et objet au même rang. */
    private var searchNames: Array<String> = emptyArray()
    private var searchObjs: Array<Any> = emptyArray()
    /** Index des chaînes seules, fait à la première recherche si l'index complet n'est pas prêt : la recherche
     *  trouve les chaînes même si les films et séries sont encore en chargement (ou n'ont pas pu être chargés). */
    @Volatile private var liveIndex: Triple<List<LiveChannel>, Array<String>, Array<Any>>? = null
    private fun liveOnlyIndex(): Pair<Array<String>, Array<Any>> {
        val chs = channels
        liveIndex?.let { if (it.first === chs) return it.second to it.third }
        val names = Array(chs.size) { SearchMatch.compact(SearchMatch.simplify(chs[it].name)) }
        val objs = Array<Any>(chs.size) { chs[it] }
        liveIndex = Triple(chs, names, objs)
        return names to objs
    }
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

    /** Clé d'identifiant attendue dans chaque fichier (pour vérifier qu'il contient de vraies données). */
    private val idKeys = mapOf(
        "get_live_categories" to "category_id", "get_live_streams" to "stream_id",
        "get_vod_categories" to "category_id", "get_vod_streams" to "stream_id",
        "get_series_categories" to "category_id", "get_series" to "series_id",
    )

    /** Nombre d'éléments de la liste actuellement chargée (pour repérer une réponse vide ou incomplète). */
    private fun currentCount(f: String) = when (f) {
        "get_live_categories" -> liveCategories.size
        "get_live_streams" -> channels.size
        "get_vod_categories" -> movieCategories.size
        "get_vod_streams" -> movies.size
        "get_series_categories" -> seriesCategories.size
        else -> series.size
    }

    /**
     * Télécharge tout depuis le fournisseur puis recharge.
     * Les fichiers sont d'abord téléchargés à côté puis vérifiés : la liste enregistrée n'est remplacée que si
     * TOUT est arrivé complet. Une réponse vide, une page d'erreur ou une coupure gardent l'ancienne liste.
     */
    suspend fun refresh(onStep: (String) -> Unit = {}) = withContext(Dispatchers.IO) {
        val a = api ?: return@withContext
        val labels = mapOf(
            "get_live_categories" to "catégories TV", "get_live_streams" to "chaînes TV",
            "get_vod_categories" to "catégories films", "get_vod_streams" to "films",
            "get_series_categories" to "catégories séries", "get_series" to "séries",
        )
        val oldCounts = withContext(Dispatchers.Main) { files.associateWith { currentCount(it) } }
        val staged = ArrayList<Pair<File, File>>()
        try {
            for (f in files) {
                withContext(Dispatchers.Main) { onStep("Téléchargement des ${labels[f]}…") }
                val dest = File(dir, "$f.json")
                val tmp = File(dir, "$f.json.new")
                a.download(f, tmp)
                val n = a.countItems(tmp, idKeys.getValue(f))
                CatalogGuard.reject(labels.getValue(f), n, oldCounts[f] ?: 0)?.let {
                    throw java.io.IOException("Le fournisseur a renvoyé une $it : ancienne liste gardée")
                }
                staged += tmp to dest
            }
            for ((tmp, dest) in staged) {
                if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest) }
            }
        } finally {
            files.forEach { File(dir, "$it.json.new").delete() }
        }
        store.lastRefresh = System.currentTimeMillis()
        withContext(Dispatchers.Main) { onStep("Préparation du catalogue…") }
        load()
    }

    /** Catégories films / séries masquées au dernier chargement (leurs titres ne sont pas en mémoire). */
    @Volatile private var loadedHidden: Set<String> = emptySet()

    /** Après « Masquer des catégories » : si une catégorie films / séries a été réaffichée, on recharge ses titres. */
    suspend fun reloadIfUnhidden() {
        val now = store.hiddenCategories.filter { !it.startsWith("live:") }.toSet()
        if (loadedHidden.any { it !in now }) loadVod()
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
                autoHideAdult(newLiveCats)
                liveCategories = newLiveCats
                channels = newChannels
                channelById = IdIndex.of(newChannels) { it.id }
                catByKey = (newLiveCats + movieCategories + seriesCategories).associateBy { it.key }
                version++
            }
        }
    }

    /** Durée et état du dernier chargement des films et séries (Réglages › Infos techniques). */
    @Volatile var lastVodLoad: String = "Pas encore chargés"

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
        val t0 = System.currentTimeMillis()
        coroutineScope {
            val mc = async { a.parseCategories(File(dir, "get_vod_categories.json"), ContentType.MOVIE) }
            val sc = async { a.parseCategories(File(dir, "get_series_categories.json"), ContentType.SERIES) }
            val newMovieCats = mc.await().distinctBy { it.id }
            val newSeriesCats = sc.await().distinctBy { it.id }
            val cats = (newMovieCats + newSeriesCats).associateBy { it.key }
            // Pré-calculs (titre propre, année, genres, alphabet, langue) une fois pour toutes
            val genreSets = HashMap<String, Set<String>>()
            val asianCats = HashMap<String, Boolean>()
            fun asianCat(c: Category?): Boolean = c != null && asianCats.getOrPut(c.key) { Tags.isAsian(c.name) || Tags.isAsian(c.cleanName) }
            // Mémoire : la Fire TV Stick n'a que 256 Mo pour l'app. Les petits textes répétés des milliers de fois
            // (catégorie, extension, genre, année, langue) ne sont gardés qu'une fois.
            val pool = HashMap<String, String>()
            fun one(v: String): String = pool.getOrPut(v) { v }
            // Catégories masquées (dont les adultes qui vont l'être) : leurs titres ne sont pas gardés en mémoire.
            // Ils reviennent si on réaffiche la catégorie (rechargement).
            val (hiddenNow, adultDone) = withContext(Dispatchers.Main) {
                unhideAutoAdult()
                store.hiddenCategories to store.adultAutoHidden
            }
            @Suppress("UNUSED_VARIABLE") val unused = adultDone
            val hiddenAll = hiddenNow
            loadedHidden = hiddenAll.filter { !it.startsWith("live:") }.toSet()
            fun enrich(it: VodItem): VodItem? {
                val catKey = "${it.type.key}:${it.categoryId}"
                if (catKey in hiddenAll) return null
                val c = cats[catKey]
                val title = Tags.cleanTitle(it.name)
                val gText = (c?.cleanName ?: "") + " " + it.genre
                val g = genreSets.getOrPut(gText) { Tags.genresOf(gText) }
                val latin = Tags.isLatin(title) && !LangGuess.foreign(title, it.plot)
                return it.copy(
                    categoryId = one(it.categoryId), ext = one(it.ext), genre = one(it.genre), year = one(it.year),
                    // Résumé pas gardé dans les listes (≈ 50 Mo sur un gros catalogue) : la fiche et la bannière le rechargent
                    plot = "",
                    title = if (title == it.name) it.name else one(title), yearInt = Tags.yearOf(it.name, it.year), genreIds = g,
                    latin = latin, asian = asianCat(c) || Tags.foreignOrigin(it.name), norm = Tags.normalize(title).let { n -> if (n == title) title else one(n) }, lang = one(Tags.langOfName(it.name).ifEmpty { c?.lang ?: "" }),
                )
            }
            fun searchName(title: String) = one(SearchMatch.compact(SearchMatch.simplify(title)))
            // Les calculs ci-dessus dépendent des catégories et des catégories masquées : s'ils changent,
            // le catalogue préparé n'est plus bon.
            fun sig(type: ContentType, typeCats: List<Category>) = buildString {
                append(type.key); append("|v2|") // v2 : langue lue aussi dans le nom du titre
                hiddenAll.filter { it.startsWith(type.key + ":") }.sorted().forEach { append(it); append(',') }
                append('|')
                typeCats.forEach { append(it.id); append('='); append(it.name); append(';') }
            }.let { "${it.length}:${it.hashCode()}" }
            val toWrite = ArrayList<() -> Unit>()
            // Films puis séries, l'un après l'autre. Au démarrage, on relit le catalogue déjà préparé (aucun
            // calcul) ; sinon chaque titre est préparé dès sa lecture, et le résultat est gardé pour la prochaine fois.
            fun load(type: ContentType, typeCats: List<Category>, jsonName: String, binName: String, prepName: String): Pair<List<VodItem>, List<String>> {
                val json = File(dir, jsonName); val bin = File(dir, binName); val prep = File(dir, prepName)
                val s = sig(type, typeCats)
                if (CatalogCache.isFresh(bin, json) && CatalogCache.isPrepFresh(prep, bin)) {
                    CatalogCache.readPrepared(prep, type, s) { one(it) }?.let { return it }
                }
                val list = ((if (CatalogCache.isFresh(bin, json)) CatalogCache.readVod(bin, type) { enrich(it) } else null)
                    ?: (if (type == ContentType.MOVIE) a.parseMovies(json) else a.parseSeries(json))
                        .also { try { CatalogCache.writeVod(bin, it) } catch (_: Exception) { } }
                        .mapNotNull { enrich(it) }).distinctBy { it.id }
                val names = list.map { searchName(it.title) }
                toWrite += { try { CatalogCache.writePrepared(prep, s, list, names) } catch (_: Exception) { prep.delete() } }
                return list to names
            }
            val (newMovies, movieNames) = load(ContentType.MOVIE, newMovieCats, "get_vod_streams.json", "movies.bin", "movies.prep")
            val (newSeries, seriesNames) = load(ContentType.SERIES, newSeriesCats, "get_series.json", "series.bin", "series.prep")
            val chs = withContext(Dispatchers.Main) { channels }
            val n = chs.size + newMovies.size + newSeries.size
            val idxNames = arrayOfNulls<String>(n); val idxObjs = arrayOfNulls<Any>(n)
            var k = 0
            // Même titre en VF, VOSTFR, 4K… : un seul texte gardé en mémoire
            chs.forEach { idxNames[k] = searchName(it.name); idxObjs[k++] = it }
            newMovies.forEachIndexed { j, it -> idxNames[k] = movieNames[j]; idxObjs[k++] = it }
            newSeries.forEachIndexed { j, it -> idxNames[k] = seriesNames[j]; idxObjs[k++] = it }
            @Suppress("UNCHECKED_CAST") val namesArr = idxNames as Array<String>
            @Suppress("UNCHECKED_CAST") val objsArr = idxObjs as Array<Any>
            val byCat = newMovies.groupBy { "movie:${it.categoryId}" } + newSeries.groupBy { "series:${it.categoryId}" }
            val newMovieById = IdIndex.of(newMovies) { it.id }
            val newSeriesById = IdIndex.of(newSeries) { it.id }
            withContext(Dispatchers.Main) {
                autoHideAdult(newMovieCats + newSeriesCats)
                movieCategories = newMovieCats; seriesCategories = newSeriesCats
                movies = newMovies; series = newSeries
                movieById = newMovieById
                seriesById = newSeriesById
                catByKey = (liveCategories + newMovieCats + newSeriesCats).associateBy { it.key }
                searchNames = namesArr; searchObjs = objsArr
                vodByCat = byCat
                rowCache.clear()
                early = emptyMap()
                vodReady = true
                version++
            }
            val rt = Runtime.getRuntime()
            val ms = System.currentTimeMillis() - t0
            android.util.Log.w("FaouziTV", "Catalogue : ${newMovies.size} films, ${newSeries.size} séries, ${chs.size} chaînes, " +
                "${hiddenAll.size} catégories masquées · mémoire ${(rt.totalMemory() - rt.freeMemory()) shr 20}/${rt.maxMemory() shr 20} Mo · " +
                "$ms ms (${if (toWrite.isEmpty()) "déjà préparé" else "préparé maintenant"})")
            // Affiché dans Réglages › Infos techniques (pour comprendre une lenteur sans PC)
            lastVodLoad = "Films et séries chargés en ${(ms + 500) / 1000} s (" + (if (toWrite.isEmpty()) "catalogue déjà prêt" else "catalogue préparé") +
                ") · ${newMovies.size} films, ${newSeries.size} séries · mémoire ${(rt.totalMemory() - rt.freeMemory()) shr 20}/${rt.maxMemory() shr 20} Mo"
            // Le catalogue préparé est écrit tout de suite pour le prochain démarrage : avant, il attendait 5 s
            // à basse priorité, et si la Fire TV Stick fermait l'appli entre-temps, tout était à refaire au démarrage suivant
            if (toWrite.isNotEmpty()) Thread({
                toWrite.forEach { it() }
            }, "catalogue-prep").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true }.start()
        }
    }

    /** Plus de masquage automatique du contenu adulte (choix de Faouzi : il cachait aussi des séries comme
     *  South Park). Les catégories masquées automatiquement par les anciennes versions sont réaffichées ;
     *  on peut toujours en masquer à la main dans Réglages. */
    private fun autoHideAdult(@Suppress("UNUSED_PARAMETER") cats: List<Category>) = unhideAutoAdult()

    private fun unhideAutoAdult() {
        val done = store.adultAutoHidden
        if (done.isEmpty()) return
        store.hiddenCategories = store.hiddenCategories - done
        store.adultAutoHidden = emptySet()
    }

    fun channel(id: Int) = channelById[id]

    /** Autres versions du même titre (VF, VOSTFR, 4K…), meilleure qualité d'abord. */
    fun versionsOf(item: VodItem): List<VodItem> {
        val all = vodItems(item.type).filter { it.norm == item.norm && it.norm.isNotEmpty() }
            .sortedWith(compareByDescending<VodItem> { rankOf(it) }.thenByDescending { Tags.quality(it.name) })
        // Les autres langues (arabe, nordique…) seulement s'il n'y a ni VF, ni VOSTFR, ni VO
        val main = all.filter { langRank(it.lang) > 0 }
        return if (main.isEmpty()) all else main + all.filter { it.id == item.id && it !in main }
    }
    /** Langue de la version (VF, VOSTFR, VO…), la VF québécoise juste après la VF de France. */
    fun rankOf(v: VodItem): Int = langRank(v.lang) * 2 - (if (v.lang == "FR" && isQuebec(v)) 1 else 0)
    fun isQuebec(v: VodItem): Boolean = Tags.isQuebec(v.name) || categoryOf(v)?.name?.let { Tags.isQuebec(it) } == true
    fun movie(id: Int) = movieById[id] ?: early["movie:$id"]
    fun seriesItem(id: Int) = seriesById[id] ?: early["series:$id"]

    /**
     * Comme TiviMate, pas d'attente au démarrage : les titres de l'accueil enregistré au dernier lancement sont
     * utilisables tout de suite (fiche, lecture, reprise), pendant que le catalogue complet se lit derrière.
     */
    @Volatile private var early: Map<String, VodItem> = emptyMap()
    fun addEarly(items: Collection<VodItem>) { early = early + items.associateBy { it.key } }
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
            key.startsWith("movie:") -> movieById[id] ?: early[key]
            key.startsWith("series:") -> seriesById[id] ?: early[key]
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

    // Rangement des chaînes françaises (numéro TNT + thème), recalculé quand la liste change.
    private var sortChannels: List<LiveChannel>? = null
    private var sortFr: Set<String> = emptySet()
    private var tntCache: Map<Int, Int> = emptyMap()
    private var themeCache: Map<Int, ChannelSort.Theme> = emptyMap()
    /** Chaînes françaises en plusieurs versions (TF1, TF1 HD, TF1 FHD…) : nom simplifié → versions, la meilleure d'abord. */
    private var variantGroups: Map<String, List<LiveChannel>> = emptyMap()
    private var variantKeyOf: Map<Int, String> = emptyMap()

    @Synchronized private fun ensureSort() {
        val frIds = frenchLiveCategories().map { it.id }.toSet()
        if (sortChannels === channels && sortFr == frIds) return
        val catName = liveCategories.associate { it.id to it.name }
        tntCache = channels.mapNotNull { ch -> ChannelSort.tntNumber(ch.name)?.let { ch.id to it } }.toMap()
        // Thèmes seulement pour les chaînes françaises (les seules rangées par thème) : moins de mémoire
        themeCache = HashMap<Int, ChannelSort.Theme>().also { m ->
            for (ch in channels) if (ch.categoryId in frIds) m[ch.id] = ChannelSort.theme(ch.name, catName[ch.categoryId] ?: "")
        }
        val groups = channels.filter { it.categoryId in frIds }
            .groupBy { ChannelSort.baseName(it.name) }
            .filter { (k, v) -> k.isNotEmpty() && v.size > 1 }
            .mapValues { (_, v) -> v.sortedByDescending { ChannelSort.qualityRank(it.name) } }
        variantGroups = groups
        variantKeyOf = groups.flatMap { (k, v) -> v.map { it.id to k } }.toMap()
        sortChannels = channels; sortFr = frIds
    }

    fun tntOf(ch: LiveChannel): Int? { ensureSort(); return tntCache[ch.id] }
    fun themeOf(ch: LiveChannel): ChannelSort.Theme { ensureSort(); return themeCache[ch.id] ?: ChannelSort.Theme.OTHER }

    /** Autres versions de la même chaîne (elle comprise), la meilleure d'abord ; une seule si pas de doublon. */
    fun variantsOf(ch: LiveChannel): List<LiveChannel> {
        ensureSort()
        return variantKeyOf[ch.id]?.let { variantGroups[it] } ?: listOf(ch)
    }

    fun variantKey(ch: LiveChannel): String? { ensureSort(); return variantKeyOf[ch.id] }

    /** Version affichée d'une chaîne : celle choisie par l'utilisateur, sinon la meilleure. */
    private fun shown(ch: LiveChannel): LiveChannel {
        val key = variantKeyOf[ch.id] ?: return ch
        val list = variantGroups[key] ?: return ch
        val pref = store.liveVariant(key)
        return list.firstOrNull { it.id == pref } ?: list.first()
    }

    /** Une seule ligne par chaîne : les doublons disparaissent, à la place de la première version. */
    private fun dedupe(list: List<LiveChannel>): List<LiveChannel> {
        ensureSort()
        val seen = HashSet<String>()
        return list.mapNotNull { ch ->
            val key = variantKeyOf[ch.id] ?: return@mapNotNull ch
            if (seen.add(key)) shown(ch) else null
        }
    }

    /** Chaînes françaises : TNT dans l'ordre 1 → 26, puis les autres dans l'ordre du fournisseur. */
    private class FrSorted(val channels: List<LiveChannel>?, val fr: Set<String>, val rev: Int, val list: List<LiveChannel>)
    @Volatile private var frSorted: FrSorted? = null

    fun frenchChannelsSorted(): List<LiveChannel> {
        ensureSort()
        // Même liste de chaînes, mêmes réglages : déjà calculé (sinon ~57 000 chaînes parcourues à chaque groupe)
        val ch = sortChannels; val fr = sortFr; val rev = store.revision
        frSorted?.let { if (it.channels === ch && it.fr == fr && it.rev == rev) return it.list }
        return frenchChannelsSortedFresh().also { frSorted = FrSorted(ch, fr, rev, it) }
    }

    private fun frenchChannelsSortedFresh(): List<LiveChannel> {
        val fr = frenchLiveCategories().map { it.id }.toSet()
        val list = channels.filter { it.categoryId in fr }
        val (numbered, rest) = list.partition { tntCache[it.id] != null }
        return dedupe(numbered.sortedBy { tntCache[it.id] } + rest)
    }

    /** Groupes par thème qui contiennent au moins une chaîne française. */
    fun liveThemes(): List<ChannelSort.Theme> {
        val fr = frenchChannelsSorted()
        return ChannelSort.Theme.entries.filter { t ->
            if (t == ChannelSort.Theme.TNT) fr.any { tntCache[it.id] != null } else fr.any { themeCache[it.id] == t }
        }
    }

    /** Catégories « Enfants » du fournisseur (Enfant, Kids, Jeunesse…) parmi les catégories TV françaises. */
    fun kidsLiveCategories(): List<Category> = frenchLiveCategories().filter { kidsCat.containsMatchIn(it.name) }
    private val kidsCat = Regex("(?i)\\b(enfants?|kids?|jeunesse|junior|dessins? anim)")

    fun channelsOf(group: String): List<LiveChannel> {
        val base = when (group) {
            // Mêmes chaînes que la catégorie Enfants du fournisseur, dans son ordre, une ligne par chaîne
            // (doublons HD / FHD regroupés, version choisie retenue, comme partout)
            KIDS_GROUP -> kidsLiveCategories().map { it.id }.toSet().let { ids -> dedupe(channels.filter { it.categoryId in ids }) }
            "fav" -> return store.favoriteKeys("live").mapNotNull { k -> k.substringAfter(':').toIntOrNull()?.let { channelById[it] } }
            "recent" -> return store.recentChannels.mapNotNull { channelById[it] }
            "all" -> frenchChannelsSorted()
            ChannelSort.Theme.TNT.id -> frenchChannelsSorted().filter { tntOf(it) != null }
            else -> {
                val theme = ChannelSort.Theme.entries.firstOrNull { it.id == group }
                if (theme != null) frenchChannelsSorted().filter { themeOf(it) == theme }
                else dedupe(channels.filter { it.categoryId == group })
            }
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

    /**
     * Recherche : sans accents ni ponctuation (« spiderman » trouve « Spider-Man »), mots dans n'importe quel ordre,
     * 1 ou 2 fautes de frappe tolérées si rien n'est trouvé. Catégories masquées exclues, une seule version par titre
     * (VF et meilleure qualité d'abord), meilleurs résultats en tête.
     */
    fun search(query: String, limit: Int = 60): Triple<List<LiveChannel>, List<VodItem>, List<VodItem>> {
        val qs = SearchMatch.simplify(query)
        val words = SearchMatch.words(qs)
        if (SearchMatch.compact(qs).length < 2) return Triple(emptyList(), emptyList(), emptyList())
        val hidden = store.hiddenCategories
        // Index complet (chaînes + films + séries) ; sinon, en attendant, les chaînes seules
        val (names, objs) = if (searchNames.isNotEmpty()) { liveIndex = null; searchNames to searchObjs } else liveOnlyIndex()
        fun visible(obj: Any) = when (obj) {
            is LiveChannel -> !hidden.contains("live:${obj.categoryId}")
            is VodItem -> !hidden.contains("${obj.type.key}:${obj.categoryId}")
            else -> false
        }
        fun collect(test: (String) -> Boolean): List<Pair<String, Any>> {
            val out = ArrayList<Pair<String, Any>>()
            for (i in names.indices) if (test(names[i]) && visible(objs[i])) out += names[i] to objs[i]
            return out
        }
        var found = collect { SearchMatch.matches(it, words) }
        if (found.isEmpty() && words.any { SearchMatch.allowedTypos(it.length) > 0 }) {
            found = collect { SearchMatch.fuzzyMatches(it, words) }
        }
        // Le rang est calculé une seule fois par résultat (le tri le redemanderait à chaque comparaison)
        // Chaînes : pertinence (nom sans « FR: » ni « HD »), puis françaises d'abord, puis ordre TNT
        val frIds = frenchLiveCategories().map { it.id }.toSet()
        ensureSort()
        val ch = found.mapNotNull { it.second as? LiveChannel }
            .map { c ->
                val base = SearchMatch.simplify(ChannelSort.baseName(c.name))
                c to maxOf(SearchMatch.rank(SearchMatch.simplify(c.name), qs), SearchMatch.rank(base, qs))
            }
            .sortedWith(
                compareByDescending<Pair<LiveChannel, Int>> { it.second }
                    .thenByDescending { it.first.categoryId in frIds }
                    .thenBy { tntCache[it.first.id] ?: Int.MAX_VALUE }
            ).map { it.first }.let { dedupe(it) }.take(limit)
        fun vod(type: ContentType): List<VodItem> {
            val best = LinkedHashMap<String, VodItem>()
            for ((_, obj) in found) {
                val v = obj as? VodItem ?: continue
                if (v.type != type) continue
                val k = v.norm.ifEmpty { v.key }
                val prev = best[k]
                if (prev == null || preferredVersion(v, prev, isQuebec(v), isQuebec(prev))) best[k] = v
            }
            return best.values.map { it to SearchMatch.rank(SearchMatch.simplify(it.title), qs) }
                .sortedWith(
                    compareByDescending<Pair<VodItem, Int>> { it.second }
                        .thenByDescending { it.first.lang == "FR" }
                        .thenByDescending { it.first.added }
                ).take(limit).map { it.first }
        }
        return Triple(ch, vod(ContentType.MOVIE), vod(ContentType.SERIES))
    }

    /** Langues détectées dans les catégories films + séries, avec nombre de catégories. */
    fun detectedLanguages(): List<Pair<String, Int>> =
        (movieCategories + seriesCategories).groupingBy { it.lang }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

    // ---------- Détails (cache mémoire) ----------
    // Fiches et guides gardés en mémoire : en nombre limité (les plus récents), sinon une soirée de navigation
    // remplissait la mémoire de la Fire TV Stick (1 Go) et le système fermait l'appli sans message
    private val movieInfoCache = Lru<Int, MovieInfo>(40)
    private val seriesInfoCache = Lru<Int, SeriesInfo>(25)
    private val epgCache = Lru<Int, Pair<Long, List<EpgEntry>>>(120)

    /** Fiches séries avec les saisons réunies de toutes les versions (VF, VOSTFR, VO…). */
    private val mergedInfoCache = Lru<Int, SeriesInfo>(15)
    fun cachedSeriesInfo(id: Int) = mergedInfoCache[id] ?: seriesInfoCache[id]
    /** Après un changement de langue : la fiche réunie sera recalculée. */
    fun forgetMerged(id: Int) { mergedInfoCache.remove(id) }
    fun clearInfoCache() { movieInfoCache.clear(); seriesInfoCache.clear(); mergedInfoCache.clear() }

    /** Mémoire basse signalée par le système : on vide ce qui se recharge facilement. */
    fun trimMemory() { movieInfoCache.clear(); seriesInfoCache.clear(); mergedInfoCache.clear(); epgCache.clear() }

    /**
     * Fiche d'une série avec toutes les saisons trouvées dans ses autres versions : une version a les saisons
     * 1 à 10, une autre 5 à 15… Pour chaque épisode, la meilleure langue (VF, puis VOSTFR, puis VO).
     * Les versions dans d'autres langues (arabe, nordique…) ne servent que si rien d'autre n'a l'épisode.
     */
    suspend fun seriesInfoMerged(id: Int): SeriesInfo? {
        mergedInfoCache[id]?.let { return it }
        val main = seriesInfo(id) ?: return null
        val item = seriesItem(id) ?: return main
        val others = withContext(Dispatchers.Default) { versionsOf(item).filter { it.id != id }.take(6) }
        // Une seule version : la langue de chaque épisode est celle de la série (titres FR gardés si c'est une VF)
        if (others.isEmpty()) return main.copy(episodes = main.episodes.map { if (it.lang.isEmpty()) it.copy(lang = item.lang) else it }).also { mergedInfoCache[id] = it }
        val infos = coroutineScope { others.map { v -> async { v to seriesInfo(v.id) } }.map { it.await() } }
        val all = (listOf(item to main) + infos.mapNotNull { (v, i) -> i?.let { v to it } })
            // La langue choisie dans le lecteur (« Langue ») d'abord, sinon VF > VOSTFR > VO ;
            // tri stable : à langue égale, la version ouverte d'abord
            .let { l -> val pref = store.seriesLang(item.norm.ifEmpty { item.key }); l.sortedWith(compareByDescending<Pair<VodItem, SeriesInfo>> { pref != null && it.first.lang == pref }.thenByDescending { rankOf(it.first) }) }
        val best = LinkedHashMap<Pair<Int, Int>, Episode>()
        for ((v, inf) in all) for (e in inf.episodes) best.putIfAbsent(e.season to e.episodeNum, e.copy(lang = v.lang))
        val merged = main.copy(episodes = best.values.sortedWith(compareBy<Episode>({ it.season }, { it.episodeNum })))
        mergedInfoCache[id] = merged
        return merged
    }
    fun cachedMovieInfo(id: Int) = movieInfoCache[id]

    suspend fun movieInfo(id: Int): MovieInfo? = movieInfoCache[id] ?: withContext(Dispatchers.IO) {
        try {
            api?.vodInfo(id)?.let { i ->
                // Titre et résumé en français (TMDB) quand la clé est saisie dans Réglages
                val it0 = movie(id)
                val fr = Tmdb.fr(store.tmdbKey, true, i.tmdbId, it0?.title.orEmpty(), it0?.yearInt ?: 0)
                (if (fr == null) i else i.copy(frTitle = fr.title.takeIf { Tags.isLatin(it) }.orEmpty(), plot = fr.overview.ifBlank { i.plot }, genre = fr.genres.ifBlank { i.genre }, tmdbId = fr.id.takeIf { it > 0 } ?: i.tmdbId))
                    // Jamais de résumé ni de genres en arabe, grec, russe… (certaines fiches du fournisseur)
                    .let { x -> if (LangGuess.nonLatinShare(x.plot) > 0.3) x.copy(plot = "") else x }
                    .let { x -> if (LangGuess.nonLatinShare(x.genre) > 0.3) x.copy(genre = "") else x }
            }?.also { movieInfoCache[id] = it }
        } catch (e: Exception) { null }
    }

    suspend fun seriesInfo(id: Int): SeriesInfo? = seriesInfoCache[id] ?: withContext(Dispatchers.IO) {
        try {
            api?.seriesInfo(id)?.let { i ->
                val it0 = seriesItem(id)
                val fr = Tmdb.fr(store.tmdbKey, false, i.tmdbId, it0?.title.orEmpty(), it0?.yearInt ?: 0)
                (if (fr == null) i else i.copy(frTitle = fr.title.takeIf { Tags.isLatin(it) }.orEmpty(), plot = fr.overview.ifBlank { i.plot }, genre = fr.genres.ifBlank { i.genre },
                    tmdbId = fr.id.takeIf { it > 0 } ?: i.tmdbId))
                    // Jamais de résumé ni de genres en arabe, grec, russe… (certaines fiches du fournisseur)
                    .let { x -> if (LangGuess.nonLatinShare(x.plot) > 0.3) x.copy(plot = "") else x }
                    .let { x -> if (LangGuess.nonLatinShare(x.genre) > 0.3) x.copy(genre = "") else x }
            }?.also { seriesInfoCache[id] = it }
        } catch (e: Exception) { null }
    }

    /** Titres et résumés français des épisodes d'une saison (TMDB, si la clé est saisie). */
    suspend fun episodesFr(info: SeriesInfo, season: Int): Map<Int, Tmdb.Ep> = withContext(Dispatchers.IO) {
        Tmdb.season(store.tmdbKey, info.tmdbId, season) ?: emptyMap()
    }

    fun cachedEpg(streamId: Int): List<EpgEntry>? = epgCache[streamId]?.second

    /**
     * Recherche dans le programme TV : émissions en cours ou à venir (quelques heures, guide du fournisseur) sur les
     * chaînes françaises numérotées (TNT) et les principales chaînes françaises. En cours d'abord, puis par heure.
     * Les guides sont gardés 10 minutes : taper une autre recherche ne les redemande pas.
     */
    suspend fun searchTv(query: String, limit: Int = 30): List<Pair<LiveChannel, EpgEntry>> {
        val qs = SearchMatch.simplify(query)
        val words = SearchMatch.words(qs)
        if (SearchMatch.compact(qs).length < 3 || api == null) return emptyList()
        val chs = withContext(Dispatchers.Default) {
            ensureSort()
            val fr = frenchLiveCategories().map { it.id }.toSet()
            val hidden = store.hiddenCategories
            val cands = channels.filter { it.categoryId in fr && "live:${it.categoryId}" !in hidden }
            // Une seule version par chaîne (TF1 / TF1 HD…), TNT d'abord (1 à 26), puis les autres chaînes françaises
            val (tnt, rest) = dedupe(cands).partition { tntCache[it.id] != null }
            (tnt.sortedBy { tntCache[it.id] }.distinctBy { tntCache[it.id] } + rest).take(80)
        }
        val now = System.currentTimeMillis()
        val sem = kotlinx.coroutines.sync.Semaphore(8)
        val found = coroutineScope {
            chs.map { ch ->
                async {
                    sem.acquire()
                    val list = try { epg(ch.id) } finally { sem.release() }
                    list.filter { it.end > now && SearchMatch.matches(SearchMatch.compact(SearchMatch.simplify(it.title)), words) }
                        .map { ch to it }
                }
            }.flatMap { it.await() }
        }
        return found.sortedWith(compareBy<Pair<LiveChannel, EpgEntry>>({ it.second.start > now }, { it.second.start }, { tntCache[it.first.id] ?: Int.MAX_VALUE }))
            .take(limit)
    }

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

        /** Version préférée d'un même titre : en français, puis la meilleure qualité, puis la plus récente. */
        /** Groupe « Enfants » du Direct. */
        const val KIDS_GROUP = "t:kids"

        /** Langues regardées par Faouzi : VF, puis VOSTFR, puis VO / multi ; les autres langues en dernier. */
        fun langRank(lang: String): Int = when (lang) {
            "FR" -> 5; "VOSTFR" -> 4; "MULTI" -> 3; "EN" -> 2; "" -> 1; else -> 0
        }

        fun preferredVersion(a: VodItem, b: VodItem, quebecA: Boolean = false, quebecB: Boolean = false): Boolean {
            // VF de France avant la VF québécoise
            val fa = langRank(a.lang) * 2 - (if (a.lang == "FR" && quebecA) 1 else 0)
            val fb = langRank(b.lang) * 2 - (if (b.lang == "FR" && quebecB) 1 else 0)
            if (fa != fb) return fa > fb
            val qa = Tags.quality(a.name); val qb = Tags.quality(b.name)
            if (qa != qb) return qa > qb
            return a.added > b.added
        }
    }
}

/** Petit cache « les plus récents d'abord », sûr entre fils, limité à [max] entrées. */
class Lru<K, V>(private val max: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>) = size > max
    }
    @Synchronized operator fun get(k: K): V? = map[k]
    @Synchronized operator fun set(k: K, v: V) { map[k] = v }
    @Synchronized fun remove(k: K) { map.remove(k) }
    @Synchronized fun clear() = map.clear()
}
