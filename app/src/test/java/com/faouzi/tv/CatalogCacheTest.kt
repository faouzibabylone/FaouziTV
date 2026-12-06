package com.faouzi.tv

import com.faouzi.tv.data.CatalogCache
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.VodItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CatalogCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun item(id: Int, name: String, title: String = name, norm: String = title, genres: Set<String> = emptySet()) =
        VodItem(ContentType.MOVIE, id, name, "http://x/$id.jpg", null, "12", 7.5, 1000L + id, "mkv", "Drame", "", "2024",
            title = title, yearInt = 2024, genreIds = genres, latin = id % 2 == 0, norm = norm, lang = "FR", asian = id == 3)

    @Test fun preparedCatalogRoundTrip() {
        val items = listOf(
            item(1, "FR - Le Film (2024)", "Le Film", "le film", setOf("drama", "crime")),
            item(2, "Titre", "Titre", "Titre"),
            item(3, "JP - Anime", "Anime", "anime", setOf("crime", "drama")),
        )
        val names = listOf("lefilm", "titre", "anime")
        val f = tmp.newFile("movies.prep")
        CatalogCache.writePrepared(f, "sig1", items, names)

        val pool = HashMap<String, String>()
        val (back, backNames) = CatalogCache.readPrepared(f, ContentType.MOVIE, "sig1") { pool.getOrPut(it) { it } }!!
        assertEquals(items, back)
        assertEquals(names, backNames)
        // Catégories ou catégories masquées changées : le fichier n'est plus utilisé
        assertNull(CatalogCache.readPrepared(f, ContentType.MOVIE, "sig2") { it })
    }
}
