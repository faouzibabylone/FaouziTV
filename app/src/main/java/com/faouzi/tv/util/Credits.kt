package com.faouzi.tv.util

/** Distribution d'un film / d'une série, telle que la donne le fournisseur (« A, B, C » ou « A / B »). */
object Credits {
    fun names(cast: String?, max: Int = 10): List<String> =
        cast.orEmpty().split(',', ';', '/', '|', '\n')
            .map { it.trim().trim('.', '-', ' ') }
            .filter { it.length in 3..40 && it.any { c -> c.isLetter() } && !it.equals("N/A", true) }
            .distinctBy { it.lowercase() }
            .take(max)

    /** Rapproche les rôles d'un acteur (titre, titre original, année) des titres du catalogue. */
    fun <T> match(
        credits: List<Triple<String, String, Int>>,
        items: Sequence<T>,
        title: (T) -> String,
        year: (T) -> Int,
    ): List<T> {
        fun key(s: String) = SearchMatch.compact(SearchMatch.simplify(s))
        val wanted = HashMap<String, MutableList<Int>>()
        credits.forEachIndexed { i, c -> listOf(c.first, c.second).filter { it.isNotBlank() }.map { key(it) }.distinct().forEach { wanted.getOrPut(it) { ArrayList(1) } += i } }
        val found = HashMap<Int, T>()
        for (it in items) {
            val ids = wanted[key(title(it))] ?: continue
            for (i in ids) {
                if (i in found) continue
                val y = credits[i].third
                if (y == 0 || year(it) == 0 || kotlin.math.abs(year(it) - y) <= 1) { found[i] = it; break }
            }
        }
        return found.entries.sortedBy { it.key }.map { it.value }
    }
}
