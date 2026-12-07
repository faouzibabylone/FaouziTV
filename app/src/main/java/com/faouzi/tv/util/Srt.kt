package com.faouzi.tv.util

/**
 * Sous-titres .srt affichés par l'appli elle-même (au-dessus de la vidéo) : on peut ainsi les avancer ou les
 * retarder à la volée, sans relancer la lecture.
 */
object Srt {
    data class Cue(val start: Long, val end: Long, val text: String)

    private val time = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val tags = Regex("""<[^>]*>|\{\\[^}]*\}""")

    private fun ms(h: String, m: String, s: String, f: String): Long =
        ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').take(3).toLong()

    /** Lit un fichier .srt (les blocs mal formés sont ignorés). Triés par début. */
    fun parse(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        while (i < lines.size) {
            val m = time.find(lines[i])
            if (m == null) { i++; continue }
            val g = m.groupValues
            val start = ms(g[1], g[2], g[3], g[4]); val end = ms(g[5], g[6], g[7], g[8])
            i++
            val sb = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank() && time.find(lines[i]) == null) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(lines[i].replace(tags, "").trim())
                i++
            }
            val t = sb.toString().trim()
            if (t.isNotEmpty() && end > start) out += Cue(start, end, t)
        }
        out.sortBy { it.start }
        return out
    }

    /** Texte à afficher au temps [t] (ms), ou null. Recherche dichotomique. */
    fun at(cues: List<Cue>, t: Long): String? {
        var lo = 0; var hi = cues.size - 1; var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].start <= t) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (found < 0) return null
        // Plusieurs sous-titres qui se chevauchent : on remonte un peu
        val parts = ArrayList<String>()
        var k = found
        while (k >= 0 && found - k < 4) { val c = cues[k]; if (t < c.end) parts.add(0, c.text); k-- }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /**
     * Empreinte OpenSubtitles d'une vidéo (taille + somme des 64 premiers et 64 derniers Ko), pour trouver le
     * sous-titre fait exactement pour ce fichier. [head] et [tail] : 65 536 octets chacun.
     */
    fun osHash(size: Long, head: ByteArray, tail: ByteArray): String {
        var h = size
        fun add(b: ByteArray) {
            val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            while (bb.remaining() >= 8) h += bb.long
        }
        add(head); add(tail)
        return String.format("%016x", h)
    }
}
