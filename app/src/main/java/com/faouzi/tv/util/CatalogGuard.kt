package com.faouzi.tv.util

/** Garde-fou : une nouvelle liste du fournisseur ne remplace l'ancienne que si elle semble complète. */
object CatalogGuard {
    /** Renvoie null si la nouvelle liste est acceptable, sinon la raison du refus. */
    fun reject(label: String, newCount: Int, oldCount: Int): String? = when {
        newCount < 0 -> "liste des $label illisible"
        newCount == 0 && oldCount > 0 -> "liste des $label vide"
        oldCount >= 100 && newCount < oldCount / 4 -> "liste des $label incomplète ($newCount au lieu d'environ $oldCount)"
        else -> null
    }
}
