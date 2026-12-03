package com.faouzi.tv.util

/** Type d'erreur de lecture, déduit de l'erreur Media3 (voir player/Players.kt). */
enum class PlayErrorKind { HTTP, NETWORK, FORMAT, OTHER }

/** Messages clairs pour les erreurs du fournisseur IPTV. */
object ProviderErrors {

    fun message(kind: PlayErrorKind, httpCode: Int?): String = when (kind) {
        PlayErrorKind.HTTP -> when (httpCode) {
            401 -> "Accès refusé : abonnement expiré ou identifiants changés."
            403 -> "Accès refusé par le fournisseur : trop d'appareils connectés, ou abonnement expiré."
            404, 410 -> "Ce contenu n'existe plus chez le fournisseur."
            429, 458, 509 -> "Trop de connexions en même temps sur ton abonnement."
            in 500..599 -> "Le serveur du fournisseur est en panne ($httpCode)."
            null -> "Le fournisseur a refusé la lecture."
            else -> "Le fournisseur a refusé la lecture (erreur $httpCode)."
        }
        PlayErrorKind.NETWORK -> "Connexion Internet coupée ou fournisseur injoignable."
        PlayErrorKind.FORMAT -> "Format vidéo ou audio non pris en charge par la Fire TV."
        PlayErrorKind.OTHER -> "Lecture impossible."
    }

    /** Inutile d'insister : on passe tout de suite à une autre version ou on affiche l'erreur. */
    fun isPermanent(kind: PlayErrorKind, httpCode: Int?): Boolean =
        kind == PlayErrorKind.FORMAT || (kind == PlayErrorKind.HTTP && (httpCode == 404 || httpCode == 410))

    /** Délai avant la relance n° [attempt] (1, 2, 4, 8 s…). */
    fun retryDelayMs(attempt: Int): Long = 1000L * (1 shl (attempt - 1).coerceIn(0, 4))
}
