package com.faouzi.tv.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/**
 * Sous-titres français téléchargés sur OpenSubtitles (api.opensubtitles.com), pour les films et séries en VO
 * sans piste française. La clé d'API et le compte sont saisis dans l'app (Réglages) et restent sur l'appareil.
 * Compte gratuit : 20 sous-titres par jour. Chaque fichier téléchargé est gardé : le revoir ne compte plus.
 * Tous les appels sont bloquants : à faire hors du fil principal.
 */
object Subs {
    private const val API = "https://api.opensubtitles.com/api/v1/"
    private const val UA = "FaouziTV v1.0"
    private val JSON = "application/json".toMediaType()

    class Error(msg: String) : Exception(msg)

    @Volatile private var token: String? = null
    @Volatile private var tokenFor: String = ""

    private fun call(key: String, path: String, body: JSONObject? = null, auth: String? = null): JSONObject {
        val b = Request.Builder().url(API + path)
            .header("Api-Key", key).header("User-Agent", UA).header("Accept", "application/json")
        if (auth != null) b.header("Authorization", "Bearer $auth")
        if (body != null) b.post(body.toString().toRequestBody(JSON))
        XtreamApi.http.newCall(b.build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val msg = try { JSONObject(text).optString("message") } catch (_: Exception) { "" }
            when {
                r.code == 401 || r.code == 403 -> throw SecurityException(msg.ifBlank { "refusé (${r.code})" })
                r.code == 406 || r.code == 429 -> throw Error("Limite du jour atteinte sur OpenSubtitles (20 par jour). Réessaie demain.")
                !r.isSuccessful -> throw Error("OpenSubtitles ne répond pas (${r.code}).")
            }
            return JSONObject(text)
        }
    }

    /** Connexion au compte : null si tout va bien, sinon un message pour l'écran. */
    fun check(key: String, user: String, pass: String): String? = try {
        login(key, user, pass, force = true); null
    } catch (e: SecurityException) {
        "Clé d'API, identifiant ou mot de passe refusé par OpenSubtitles. Vérifie et réessaie."
    } catch (e: Error) { e.message
    } catch (e: Exception) { "Pas de connexion à OpenSubtitles. Vérifie internet et réessaie." }

    private fun login(key: String, user: String, pass: String, force: Boolean = false): String {
        val id = "$key|$user"
        if (!force) token?.takeIf { tokenFor == id }?.let { return it }
        val o = call(key, "login", JSONObject().put("username", user).put("password", pass))
        val t = o.optString("token").ifBlank { throw Error("Connexion OpenSubtitles impossible.") }
        token = t; tokenFor = id
        return t
    }

    /** Ce qu'on cherche : film (tmdb ou titre + année) ou épisode (série tmdb ou titre + saison + épisode). */
    data class Query(val movie: Boolean, val tmdbId: Int, val title: String, val year: Int, val season: Int = 0, val episode: Int = 0)

    /** Un sous-titre trouvé. [exact] : fait pour ce fichier vidéo précis (même empreinte), donc bien synchronisé. */
    data class Cand(val fileId: Int, val exact: Boolean, val release: String)

    /**
     * Sous-titres français trouvés pour [q], les mieux synchronisés d'abord : ceux faits pour ce fichier
     * ([hash], empreinte OpenSubtitles), puis les plus téléchargés. La recherche ne compte pas dans les 20 par jour.
     */
    fun candidates(key: String, q: Query, hash: String?): List<Cand> {
        val p = LinkedHashMap<String, String>()
        p["languages"] = "fr"
        if (hash != null) p["moviehash"] = hash
        if (q.movie) {
            if (q.tmdbId > 0) p["tmdb_id"] = q.tmdbId.toString() else { p["query"] = q.title; if (q.year > 0) p["year"] = q.year.toString() }
            p["type"] = "movie"
        } else {
            if (q.tmdbId > 0) p["parent_tmdb_id"] = q.tmdbId.toString() else p["query"] = q.title
            p["season_number"] = q.season.toString(); p["episode_number"] = q.episode.toString()
            p["type"] = "episode"
        }
        // Les paramètres en ordre alphabétique (recommandé par l'API, évite une redirection)
        val qs = p.toSortedMap().entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
        val data = try { call(key, "subtitles?$qs").optJSONArray("data") } catch (e: SecurityException) {
            throw Error("Clé OpenSubtitles refusée : refais le réglage (Réglages › Sous-titres français).")
        } ?: return emptyList()
        val out = ArrayList<Pair<Cand, Long>>()
        for (i in 0 until data.length()) {
            val a = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
            // Traductions automatiques : souvent mauvaises
            if (a.optBoolean("machine_translated") || a.optBoolean("ai_translated")) continue
            val f = a.optJSONArray("files")?.optJSONObject(0)?.optInt("file_id") ?: 0
            if (f <= 0) continue
            val exact = a.optBoolean("moviehash_match")
            val score = (if (exact) 1_000_000_000L else 0L) + (if (a.optBoolean("from_trusted")) 1_000_000L else 0L) + a.optLong("download_count")
            out += Cand(f, exact, a.optString("release")) to score
        }
        return out.sortedByDescending { it.second }.map { it.first }.distinctBy { it.fileId }
    }

    /** Fichier .srt d'un sous-titre (gardé sur l'appareil : le revoir ne compte plus dans les 20 par jour). */
    fun download(dir: File, key: String, user: String, pass: String, c: Cand): File {
        val out = File(dir, "f${c.fileId}.srt")
        if (out.length() > 0) return out.also { it.setLastModified(System.currentTimeMillis()) }
        fun link(force: Boolean): String {
            val t = login(key, user, pass, force)
            return call(key, "download", JSONObject().put("file_id", c.fileId).put("sub_format", "srt"), t).optString("link")
        }
        val url = try { link(false) } catch (e: SecurityException) {
            // Jeton expiré : nouvelle connexion, une seule fois
            try { link(true) } catch (e2: SecurityException) { throw Error("Compte OpenSubtitles refusé : refais le réglage.") }
        }.ifBlank { throw Error("Téléchargement refusé par OpenSubtitles.") }
        XtreamApi.http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            if (!r.isSuccessful) throw Error("Téléchargement du sous-titre impossible (${r.code}).")
            val bytes = r.body!!.bytes()
            dir.mkdirs()
            val tmp = File(dir, out.name + ".tmp")
            tmp.writeBytes(toUtf8(bytes))
            tmp.renameTo(out)
        }
        // Pas plus de 300 fichiers gardés (quelques Mo)
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(300)?.forEach { it.delete() }
        if (out.length() <= 0) throw Error("Sous-titre vide.")
        return out
    }

    /**
     * Empreinte OpenSubtitles de la vidéo lue (taille + 64 premiers et 64 derniers Ko, lus par morceaux sur le
     * serveur). null si le serveur ne permet pas de lire un morceau (direct, HLS…).
     */
    fun hashOf(url: String): String? = try {
        fun range(r: String): Pair<ByteArray, Long>? =
            XtreamApi.http.newCall(Request.Builder().url(url).header("Range", "bytes=$r").header("User-Agent", UA).build()).execute().use { resp ->
                if (resp.code != 206) return@use null
                val total = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: return@use null
                val b = resp.body?.byteStream()?.use { it.readNBytesCompat(65536) } ?: return@use null
                b to total
            }
        val (head, size) = range("0-65535") ?: throw Error("")
        if (size < 131072 || head.size < 65536) null
        else {
            val tail = range("${size - 65536}-${size - 1}")?.first
            if (tail == null || tail.size < 65536) null else com.faouzi.tv.util.Srt.osHash(size, head, tail)
        }
    } catch (e: Exception) { null }

    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
        val buf = ByteArray(n); var off = 0
        while (off < n) { val r = read(buf, off, n - off); if (r < 0) break; off += r }
        return if (off == n) buf else buf.copyOf(off)
    }

    /** Les vieux .srt sont souvent en Windows-1252 : on les convertit en UTF-8 (sinon « Ã© » à la place de « é »). */
    fun toUtf8(b: ByteArray): ByteArray {
        val start = if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) 3 else 0
        val d = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        return try {
            d.decode(java.nio.ByteBuffer.wrap(b, start, b.size - start)); b.copyOfRange(start, b.size)
        } catch (_: java.nio.charset.CharacterCodingException) {
            String(b, charset("windows-1252")).toByteArray(Charsets.UTF_8)
        }
    }
}
