package com.faouzi.tv

import com.faouzi.tv.data.Subs
import org.junit.Assert.assertEquals
import org.junit.Test

class SubsTest {
    @Test fun utf8KeptAsIs() {
        val s = "1\n00:00:01,000 --> 00:00:02,000\nÇa va, là-bas ?\n"
        assertEquals(s, String(Subs.toUtf8(s.toByteArray(Charsets.UTF_8)), Charsets.UTF_8))
    }

    @Test fun bomRemoved() {
        val b = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "é".toByteArray(Charsets.UTF_8)
        assertEquals("é", String(Subs.toUtf8(b), Charsets.UTF_8))
    }

    @Test fun windows1252Converted() {
        val s = "Ça va, là-bas ? Évidemment."
        assertEquals(s, String(Subs.toUtf8(s.toByteArray(charset("windows-1252"))), Charsets.UTF_8))
    }

    @Test fun cacheNames() {
        assertEquals("m_t603.srt", Subs.Query(true, 603, "Matrix", 1999).cacheName)
        assertEquals("s_south_park_3_7.srt", Subs.Query(false, 0, "South Park", 1997, 3, 7).cacheName)
    }
}
