package com.faouzi.tv.util

import java.text.Normalizer

/** Recherche tolérante : sans accents, sans ponctuation, mots dans n'importe quel ordre, 1 faute de frappe. */
object SearchMatch {
    private val marks = Regex("\\p{Mn}+")

    /** « Spider-Man : No Way Home » → « spiderman no way home » (lettres et chiffres, mots séparés par un espace). */
    fun simplify(s: String): String {
        val n = marks.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()
        val sb = StringBuilder(n.length)
        var space = false
        for (ch in n) {
            when {
                ch.isLetterOrDigit() -> { sb.append(ch); space = false }
                ch == '-' || ch == '\'' || ch == '’' || ch == '.' -> {} // « spider-man » = « spiderman »
                else -> if (!space && sb.isNotEmpty()) { sb.append(' '); space = true }
            }
        }
        return sb.toString().trimEnd()
    }

    fun compact(simplified: String) = simplified.replace(" ", "")

    /** Mots de la requête (déjà simplifiée). */
    fun words(simplifiedQuery: String) = simplifiedQuery.split(' ').filter { it.isNotEmpty() }

    /** Tous les mots de la requête se trouvent dans le nom (ordre libre, espaces ignorés). */
    fun matches(nameCompact: String, queryWords: List<String>): Boolean = queryWords.all { nameCompact.contains(it) }

    /**
     * Pertinence (plus haut = mieux) : 4 titre identique, 3 commence par, 2 un mot commence par, 1 contient.
     */
    fun rank(nameSimplified: String, querySimplified: String): Int {
        val nc = compact(nameSimplified); val qc = compact(querySimplified)
        return when {
            nc == qc -> 4
            nc.startsWith(qc) -> 3
            (" $nameSimplified").contains(" ${querySimplified.substringBefore(' ')}") -> 2
            else -> 1
        }
    }

    /** Fautes tolérées selon la longueur du mot recherché. */
    fun allowedTypos(len: Int) = when { len < 4 -> 0; len < 8 -> 1; else -> 2 }

    /**
     * Vrai si [pattern] apparaît dans [text] avec au plus [k] fautes (lettre en trop, en moins, changée ou inversée).
     * Algorithme de Sellers : O(longueur du texte × longueur du motif).
     */
    fun fuzzyContains(text: String, pattern: String, k: Int): Boolean {
        if (k <= 0) return text.contains(pattern)
        val m = pattern.length
        if (m == 0) return true
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        if (prev[m] <= k) return true
        for (j in 1..text.length) {
            cur[0] = 0
            val tc = text[j - 1]
            for (i in 1..m) {
                val cost = if (pattern[i - 1] == tc) 0 else 1
                var v = minOf(prev[i - 1] + cost, prev[i] + 1, cur[i - 1] + 1)
                if (i > 1 && j > 1 && pattern[i - 1] == text[j - 2] && pattern[i - 2] == tc) v = minOf(v, prev2[i - 2] + 1)
                cur[i] = v
            }
            if (cur[m] <= k) return true
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return false
    }

    fun fuzzyMatches(nameCompact: String, queryWords: List<String>): Boolean =
        queryWords.all { w -> fuzzyContains(nameCompact, w, allowedTypos(w.length)) }
}
