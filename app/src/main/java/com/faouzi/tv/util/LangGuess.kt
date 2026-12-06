package com.faouzi.tv.util

/**
 * Devine si un titre ou un résumé est écrit dans une autre langue que le français ou l'anglais
 * (espagnol, italien, allemand, portugais, turc, néerlandais, polonais…), même en alphabet latin.
 * Sert à ne pas mettre ces titres en avant (Accueil, Top 10, suggestions). Ils restent dans la recherche
 * et dans « Parcourir par langue ».
 */
object LangGuess {

    /** Lettres qui n'existent ni en français ni en anglais. */
    private const val foreignLetters = "ñ¿¡ãõßäöłąęśźżćńşğıåøőűčřěůžđ"

    private val frEn = setOf(
        // français
        "le", "la", "les", "des", "une", "est", "dans", "pour", "qui", "que", "sur", "avec", "son", "sa", "ses",
        "mais", "il", "elle", "ils", "elles", "leur", "leurs", "du", "au", "aux", "ce", "cette", "pas", "plus", "et",
        "un", "se", "ne", "par", "lui", "sont", "être", "tout", "après", "alors", "où",
        // anglais
        "the", "and", "of", "to", "is", "in", "his", "her", "with", "for", "that", "a", "an", "on", "are", "who",
        "their", "from", "by", "he", "she", "they", "but", "when", "after", "has", "was", "into", "as", "it",
    )

    /** Mots très courants d'autres langues, choisis pour ne pas exister en français ni en anglais. */
    private val other = setOf(
        // espagnol
        "el", "los", "las", "del", "una", "por", "con", "para", "pero", "como", "más", "muy", "su", "sus", "lo", "cuando", "después",
        // italien
        "gli", "della", "delle", "degli", "nel", "nella", "sono", "anche", "più", "di", "che", "suo", "sua", "dopo", "questo",
        // allemand
        "der", "das", "und", "ist", "ein", "eine", "mit", "für", "nicht", "sich", "auf", "dem", "den", "zu", "von", "auch", "wird", "nach",
        // portugais
        "não", "uma", "com", "seu", "são", "em", "dos", "das", "ao", "pelo", "pela", "também", "quando", "ele", "ela",
        // turc
        "ve", "bir", "bu", "için", "olan", "çok", "ama", "gibi", "daha", "sonra", "onun",
        // néerlandais
        "het", "een", "voor", "niet", "zijn", "dat", "wordt", "hij", "zij",
        // polonais
        "się", "że", "nie", "jest", "jak", "ale", "na",
    )

    private val split = Regex("[^\\p{L}]+")

    /** Titre court : seules les lettres propres à d'autres langues comptent (« La casa de papel » reste accepté). */
    fun foreignTitle(title: String): Boolean = title.lowercase().any { it in foreignLetters }

    /** Résumé : on compte les petits mots de chaque langue. */
    fun foreignText(text: String): Boolean {
        if (text.isBlank()) return false
        // Écriture non latine (russe, arabe, grec, hindi…) : forcément ni français ni anglais
        if (nonLatinShare(text) > 0.3) return true
        val words = text.lowercase().split(split).filter { it.isNotEmpty() }
        if (words.size < 6) return foreignTitle(text)
        var fe = 0; var fo = 0
        for (w in words) {
            if (w in frEn) fe++ else if (w in other) fo++
        }
        if (fo >= 3 && fo > fe) return true
        // Beaucoup de lettres étrangères (turc, polonais…) même sans mots reconnus
        return fe < 3 && text.lowercase().count { it in foreignLetters } >= 3
    }

    /** Part des lettres hors alphabet latin (cyrillique, arabe, grec…). */
    fun nonLatinShare(text: String): Double {
        var letters = 0; var other = 0
        for (ch in text) {
            if (!ch.isLetter()) continue
            letters++
            val c = ch.code
            if (!(c < 0x0250 || c in 0x1E00..0x1EFF)) other++
        }
        return if (letters == 0) 0.0 else other.toDouble() / letters
    }

    /** Vrai si le titre ou son résumé semblent écrits dans une autre langue que le français ou l'anglais. */
    fun foreign(title: String, plot: String): Boolean = foreignTitle(title) || foreignText(plot)
}
