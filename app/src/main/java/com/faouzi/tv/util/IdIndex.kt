package com.faouzi.tv.util

/**
 * Index « id → objet » compact : deux tableaux triés et une recherche dichotomique.
 * Remplace un `Map<Int, T>` (une entrée + un Integer par objet) : sur 300 000 titres, des dizaines de Mo
 * en moins pour la Fire TV Stick.
 */
class IdIndex<T : Any> private constructor(private val ids: IntArray, private val values: Array<Any>) {
    @Suppress("UNCHECKED_CAST")
    operator fun get(id: Int): T? {
        val i = java.util.Arrays.binarySearch(ids, id)
        return if (i >= 0) values[i] as T else null
    }

    val size get() = ids.size

    companion object {
        fun <T : Any> empty(): IdIndex<T> = IdIndex(IntArray(0), arrayOf())

        /** En cas d'id en double, le premier objet est gardé. */
        fun <T : Any> of(items: List<T>, id: (T) -> Int): IdIndex<T> {
            val order = items.indices.sortedWith(compareBy<Int> { id(items[it]) }.thenBy { it })
            val ids = ArrayList<Int>(items.size); val vals = ArrayList<Any>(items.size)
            for (i in order) {
                val k = id(items[i])
                if (ids.isNotEmpty() && ids[ids.size - 1] == k) continue
                ids += k; vals += items[i]
            }
            return IdIndex(ids.toIntArray(), vals.toTypedArray())
        }
    }
}
