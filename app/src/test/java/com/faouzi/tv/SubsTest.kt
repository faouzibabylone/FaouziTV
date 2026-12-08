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

}

class SrtTest {
    private val srt = "1\r\n00:00:01,500 --> 00:00:03,000\r\n<i>Salut</i> Kenny\r\n\r\n2\r\n00:00:04.000 --> 00:00:05,000\r\nLigne 1\r\nLigne 2\r\n\r\nbad\r\n"

    @Test fun parses() {
        val c = com.faouzi.tv.util.Srt.parse(srt)
        assertEquals(2, c.size)
        assertEquals(1500L, c[0].start)
        assertEquals("Salut Kenny", c[0].text)
        assertEquals("Ligne 1\nLigne 2", c[1].text)
    }

    @Test fun lookup() {
        val c = com.faouzi.tv.util.Srt.parse(srt)
        assertEquals(null, com.faouzi.tv.util.Srt.at(c, 1000))
        assertEquals("Salut Kenny", com.faouzi.tv.util.Srt.at(c, 2000))
        assertEquals(null, com.faouzi.tv.util.Srt.at(c, 3500))
        assertEquals("Ligne 1\nLigne 2", com.faouzi.tv.util.Srt.at(c, 4500))
    }

    @Test fun hash() {
        // Exemple de la documentation OpenSubtitles : fichier de 12 909 756 octets « breakdance.avi » non dispo ici,
        // on vérifie seulement le calcul sur des données connues
        val head = ByteArray(65536); val tail = ByteArray(65536)
        head[0] = 1; tail[8] = 2
        assertEquals(String.format("%016x", 100L + 1 + 2), com.faouzi.tv.util.Srt.osHash(100, head, tail))
    }
}

class IntroTest {
    @Test fun parsesIntro() {
        val s = com.faouzi.tv.data.Intro.parse("""{"tmdb_id":2190,"intro":[{"start_ms":62000,"end_ms":92000}],"credits":[{"start_ms":1200000,"end_ms":null}]}""")
        assertEquals(com.faouzi.tv.data.Intro.Seg(62000, 92000), s)
    }

    @Test fun startNullMeansBeginning() {
        assertEquals(com.faouzi.tv.data.Intro.Seg(0, 30000), com.faouzi.tv.data.Intro.parse("""{"intro":[{"start_ms":null,"end_ms":30000}]}"""))
    }

    @Test fun nothingOrBad() {
        assertEquals(null, com.faouzi.tv.data.Intro.parse("""{"credits":[]}"""))
        assertEquals(null, com.faouzi.tv.data.Intro.parse("""{"intro":[{"start_ms":0,"end_ms":null}]}"""))
        assertEquals(null, com.faouzi.tv.data.Intro.parse("pas du json"))
    }

    @Test fun simpsonsKeepCouchGag() {
        val seg = com.faouzi.tv.data.Intro.Seg(10_000, 90_000)
        org.junit.Assert.assertEquals(75_000L, com.faouzi.tv.data.Intro.skipTarget(seg, "Les Simpson"))
        org.junit.Assert.assertEquals(90_000L, com.faouzi.tv.data.Intro.skipTarget(seg, "South Park"))
        org.junit.Assert.assertEquals(15_000L, com.faouzi.tv.data.Intro.skipTarget(com.faouzi.tv.data.Intro.Seg(5_000, 25_000), "The Simpsons"))
    }
}
