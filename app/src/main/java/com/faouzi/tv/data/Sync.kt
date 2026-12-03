package com.faouzi.tv.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Synchronisation entre plusieurs Fire TV : Ma liste, favoris, épisodes vus, reprise de lecture.
 * Stockée dans un Gist GitHub secret (adresse impossible à deviner) avec un jeton qui n'a que le droit « gist ».
 * Les identifiants de l'abonnement ne sont JAMAIS envoyés.
 */
object Sync {
    private const val DESC = "FaouziTV – synchronisation (ne pas supprimer)"
    private const val FILE = "faouzitv-sync.json"
    private const val API = "https://api.github.com"
    private val json = "application/json".toMediaType()
    private val lock = Mutex()

    /** Message affiché dans Réglages (« Synchronisé à 18:42 », erreur…). */
    var status by mutableStateOf("")
        private set

    private fun req(url: String, token: String) = Request.Builder().url(url)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")

    private class HttpError(val code: Int) : Exception("HTTP $code")

    private fun call(r: Request): String =
        XtreamApi.http.newCall(r).execute().use { resp ->
            if (!resp.isSuccessful) throw HttpError(resp.code)
            resp.body?.string() ?: ""
        }

    /** Vérifie un jeton saisi : renvoie null s'il marche, sinon un message clair. */
    fun checkToken(token: String): String? = try {
        XtreamApi.http.newCall(req("$API/gists?per_page=1", token).build()).execute().use { r ->
            val scopes = r.header("X-OAuth-Scopes")
            when {
                r.code == 401 -> "Jeton refusé par GitHub : vérifie que tu l'as copié en entier."
                !r.isSuccessful -> "GitHub ne répond pas (erreur ${r.code}). Réessaie dans un moment."
                scopes != null && !scopes.split(',').map { it.trim() }.contains("gist") -> "Ce jeton n'a pas le droit « gist ». Recrée-le en cochant seulement « gist »."
                else -> null
            }
        }
    } catch (e: Exception) { "Pas de connexion à GitHub. Vérifie internet et réessaie." }

    private fun findGist(token: String): String? {
        for (page in 1..5) {
            val arr = JSONArray(call(req("$API/gists?per_page=100&page=$page", token).build()))
            for (i in 0 until arr.length()) {
                val g = arr.getJSONObject(i)
                if (g.optString("description") == DESC && g.optJSONObject("files")?.has(FILE) == true) return g.getString("id")
            }
            if (arr.length() < 100) break
        }
        return null
    }

    private fun create(token: String, content: String): String {
        val body = JSONObject().put("description", DESC).put("public", false)
            .put("files", JSONObject().put(FILE, JSONObject().put("content", content)))
        return JSONObject(call(req("$API/gists", token).post(body.toString().toRequestBody(json)).build())).getString("id")
    }

    private fun read(token: String, id: String): String? {
        val g = JSONObject(call(req("$API/gists/$id", token).build()))
        val f = g.optJSONObject("files")?.optJSONObject(FILE) ?: return null
        return if (f.optBoolean("truncated")) call(req(f.getString("raw_url"), token).build()) else f.optString("content")
    }

    private fun write(token: String, id: String, content: String) {
        val body = JSONObject().put("files", JSONObject().put(FILE, JSONObject().put("content", content)))
        call(req("$API/gists/$id", token).patch(body.toString().toRequestBody(json)).build())
    }

    /** Récupère l'état de l'autre Fire TV, le fusionne, puis envoie l'état commun. Sans jeton : ne fait rien. */
    suspend fun sync(store: UserStore) {
        val token = store.syncToken
        if (token.isBlank()) return
        lock.withLock {
            withContext(Dispatchers.IO) {
                try {
                    var id = store.syncGistId.ifBlank { findGist(token) ?: "" }
                    var remote: String? = null
                    if (id.isNotBlank()) {
                        remote = try { read(token, id) } catch (e: HttpError) { if (e.code == 404) { id = findGist(token) ?: ""; null } else throw e }
                        if (remote == null && id.isNotBlank()) remote = read(token, id)
                    }
                    val changed = remote?.let { r -> try { store.mergeSync(JSONObject(r)) } catch (e: Exception) { false } } ?: false
                    val mine = store.exportSync().toString()
                    if (id.isBlank()) id = create(token, mine)
                    else if (remote == null || canonical(remote) != mine) write(token, id, mine)
                    store.syncGistId = id
                    store.lastSync = System.currentTimeMillis()
                    withContext(Dispatchers.Main) {
                        status = ""
                        if (changed) store.touch()
                    }
                } catch (e: HttpError) {
                    withContext(Dispatchers.Main) {
                        status = if (e.code == 401) "Jeton refusé par GitHub : refais la configuration." else "Synchro impossible pour l'instant (GitHub ${e.code})."
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { status = "Synchro impossible : pas de connexion à GitHub." }
                }
            }
        }
    }

    /** Même texte que [UserStore.exportSync] pour le même contenu (clés triées), pour éviter des envois inutiles. */
    fun canonical(text: String): String = try { sortKeys(JSONObject(text)).toString() } catch (e: Exception) { "" }

    private fun sortKeys(v: Any?): Any? = when (v) {
        is JSONObject -> JSONObject().also { o -> v.keys().asSequence().sorted().forEach { k -> o.put(k, sortKeys(v.get(k))) } }
        is JSONArray -> JSONArray().also { a -> for (i in 0 until v.length()) a.put(sortKeys(v.get(i))) }
        else -> v
    }
}
