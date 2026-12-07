package com.faouzi.tv.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Accueil (Accueil / Films / Séries) enregistré sur disque : affiché dès le lancement, pendant que les
 * ~200 000 titres du catalogue sont lus en arrière-plan (sinon 30 à 40 s d'attente sur la Fire TV Stick).
 * Petit fichier (quelques centaines de titres par onglet).
 */
object HomeDisk {
    private const val VERSION = 1

    private fun file(dir: File, scope: HomeScope) = File(dir, "home_${scope.name.lowercase()}.json")

    private fun item(v: VodItem) = JSONObject().apply {
        put("t", v.type.key); put("id", v.id); put("n", v.name); put("i", v.image ?: ""); put("b", v.backdrop ?: "")
        put("c", v.categoryId); put("r", v.rating); put("a", v.added); put("e", v.ext); put("g", v.genre)
        put("p", v.plot.take(400)); put("y", v.year); put("ti", v.title); put("yi", v.yearInt)
        put("gi", JSONArray(v.genreIds.toList())); put("l", v.latin); put("no", v.norm); put("la", v.lang); put("as", v.asian)
    }

    private fun item(o: JSONObject): VodItem? {
        val type = ContentType.values().firstOrNull { it.key == o.optString("t") } ?: return null
        val gi = o.optJSONArray("gi")
        return VodItem(
            type = type, id = o.getInt("id"), name = o.optString("n"), image = o.optString("i").ifBlank { null },
            backdrop = o.optString("b").ifBlank { null }, categoryId = o.optString("c"), rating = o.optDouble("r", 0.0),
            added = o.optLong("a"), ext = o.optString("e"), genre = o.optString("g"), plot = o.optString("p"),
            year = o.optString("y"), title = o.optString("ti"), yearInt = o.optInt("yi"),
            genreIds = if (gi == null) emptySet() else (0 until gi.length()).map { gi.getString(it) }.toSet(),
            latin = o.optBoolean("l", true), norm = o.optString("no"), lang = o.optString("la"), asian = o.optBoolean("as"),
        )
    }

    private fun items(a: JSONArray?): List<VodItem> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::item) }

    fun save(dir: File, scope: HomeScope, d: HomeData) {
        try {
            dir.mkdirs()
            val o = JSONObject()
            o.put("v", VERSION)
            o.put("banner", JSONArray().apply { d.banner.forEach { put(item(it)) } })
            o.put("rows", JSONArray().apply {
                d.rows.forEach { r ->
                    put(JSONObject().apply {
                        put("id", r.id); put("title", r.title); put("kind", r.kind.name)
                        put("items", JSONArray().apply { r.items.forEach { put(item(it)) } })
                        r.seeAll?.let { b ->
                            put("seeAll", JSONObject().apply {
                                put("title", b.title); put("scope", b.scope.name); put("genre", b.genre ?: ""); put("special", b.special ?: "")
                            })
                        }
                    })
                }
            })
            o.put("langs", JSONArray().apply { d.langs.forEach { (k, n) -> put(JSONObject().put("k", k).put("n", n)) } })
            val f = file(dir, scope)
            val tmp = File(dir, f.name + ".new")
            tmp.writeText(o.toString())
            tmp.renameTo(f)
        } catch (_: Exception) { }
    }

    /** Relit l'accueil enregistré. Continuer / Ma liste sont recalés sur l'état actuel (titres retirés depuis). */
    fun load(dir: File, scope: HomeScope, store: UserStore): HomeData? = try {
        val f = file(dir, scope)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            if (o.optInt("v") != VERSION) null else {
                val ra = o.getJSONArray("rows")
                val rows = (0 until ra.length()).mapNotNull { i ->
                    val r = ra.getJSONObject(i)
                    val kind = RowKind.values().firstOrNull { it.name == r.optString("kind") } ?: return@mapNotNull null
                    val id = r.getString("id")
                    var list = items(r.optJSONArray("items"))
                    var progress = emptyMap<String, Progress>()
                    if (kind == RowKind.CONTINUE) {
                        val keys = ContentType.values().filter { it != ContentType.LIVE }
                            .flatMap { store.continueWatching(it) }.associateBy { it.key }
                        list = list.filter { it.key in keys }
                        progress = list.associate { it.key to keys.getValue(it.key) }
                    }
                    if (id == "mylist") list = list.filter { store.isFavorite(it.key) }
                    if (kind != RowKind.BROWSE && list.isEmpty()) return@mapNotNull null
                    val sa = r.optJSONObject("seeAll")?.let { b ->
                        Browse(b.optString("title"), HomeScope.valueOf(b.optString("scope", scope.name)),
                            b.optString("genre").ifBlank { null }, b.optString("special").ifBlank { null })
                    }
                    HomeRow(id, r.optString("title"), list, kind, progress, sa)
                }
                val la = o.optJSONArray("langs")
                val langs = if (la == null) emptyList() else (0 until la.length()).map { la.getJSONObject(it).let { j -> j.getString("k") to j.getInt("n") } }
                HomeData(items(o.optJSONArray("banner")), rows, langs)
            }
        }
    } catch (_: Exception) { null }
}
