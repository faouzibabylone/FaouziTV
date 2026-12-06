package com.faouzi.tv.util

/** Retire serveur, identifiant et mot de passe d'un texte avant de le montrer ou de l'envoyer (dépôt public). */
object Privacy {
    private val streamPath = Regex("/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+/", RegexOption.IGNORE_CASE)
    private val queryCreds = Regex("(username|password|user|pass|api_key)=[^&\\s\"']*", RegexOption.IGNORE_CASE)
    private val urlHost = Regex("(https?://)[^/\\s\"']+", RegexOption.IGNORE_CASE)

    fun scrub(text: String, server: String?, user: String?, pass: String?): String {
        var t = text
        // Les valeurs exactes d'abord (les plus longues en premier)
        listOfNotNull(server?.trimEnd('/'), user, pass)
            .map { it.trim() }.filter { it.length >= 3 }.sortedByDescending { it.length }
            .forEach { t = t.replace(it, "***", ignoreCase = true) }
        t = streamPath.replace(t) { "/${it.groupValues[1]}/***/***/" }
        t = queryCreds.replace(t) { "${it.groupValues[1]}=***" }
        t = urlHost.replace(t) { m -> if (m.value.contains("github.com", true)) m.value else "${m.groupValues[1]}serveur" }
        return t
    }
}
