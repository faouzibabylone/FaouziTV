package com.faouzi.tv

import com.faouzi.tv.data.Episode
import com.faouzi.tv.util.Shuffle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ShuffleTest {
    private fun ep(s: Int, e: Int) = Episode("$s-$e", s, e, "", "mkv", "", null, 0)
    private val all = (0..30).flatMap { s -> (1..3).map { e -> ep(s, e) } }

    @Test fun eligible() {
        assertTrue(Shuffle.eligible("Les Simpson", ""))
        assertTrue(Shuffle.eligible("South Park", ""))
        assertTrue(Shuffle.eligible("Malcolm", ""))
        assertTrue(Shuffle.eligible("The Office (US)", ""))
        assertTrue(Shuffle.eligible("Une série", "Comédie, Drame"))
        assertFalse(Shuffle.eligible("Breaking Bad", "Drame, Crime"))
    }

    @Test fun simpsonsSeasons7to22() {
        val p = Shuffle.pool("Les Simpson", all)
        assertTrue(p.all { it.season in 7..22 })
        assertEquals(16 * 3, p.size)
        repeat(50) { assertTrue(Shuffle.pick(p, emptySet(), Random(it))!!.season in 7..22) }
    }

    @Test fun noSpecialsAndAvoidsPlayed() {
        val p = Shuffle.pool("South Park", all)
        assertTrue(p.none { it.season == 0 })
        val small = listOf(ep(1, 1), ep(1, 2))
        repeat(20) { assertEquals("1-2", Shuffle.pick(small, setOf("1-1"), Random(it))!!.id) }
        assertTrue(Shuffle.pick(small, setOf("1-1", "1-2")) != null)
    }

    @Test fun simpsonsFallbackWhenFewSeasons() {
        val few = listOf(ep(1, 1), ep(2, 1))
        assertEquals(2, Shuffle.pool("The Simpsons", few).size)
    }
}
