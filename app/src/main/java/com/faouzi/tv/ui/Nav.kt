package com.faouzi.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.update.UpdateInfo

data class PlayRequest(
    val type: ContentType,          // MOVIE ou SERIES (épisode)
    val itemId: Int,
    val ext: String,
    val startMs: Long = 0,
    val episodeId: String = "",
    val season: Int = 0,
    val episodeNum: Int = 0,
    val episodeTitle: String = "",
)

sealed class Screen {
    val id: Int = nextId++
    val focus = FocusMemory()

    class Loading(val forceRefresh: Boolean) : Screen()
    class Login : Screen()
    class Onboarding : Screen()
    class Main(initialTab: Int) : Screen() {
        var tab by mutableStateOf(initialTab)
        val tabFocus = Array(8) { FocusMemory() }
    }
    class CategoryGrid(val type: ContentType, val categoryId: String) : Screen()
    class BrowseGrid(val browse: com.faouzi.tv.data.Browse) : Screen()
    class AllCategories(val type: ContentType) : Screen()
    class MovieDetail(val movieId: Int) : Screen()
    class SeriesDetail(val seriesId: Int) : Screen()
    class Player(val request: PlayRequest) : Screen()
    class LiveFull(val group: String) : Screen()
    class Guide(val group: String) : Screen()
    class Languages(val firstRun: Boolean) : Screen()
    class Genres(val firstRun: Boolean) : Screen()
    class Hidden(val type: ContentType) : Screen()

    companion object {
        private var nextId = 1
        const val TAB_HOME = 0
        const val TAB_SERIES = 1
        const val TAB_MOVIES = 2
        const val TAB_MYLIST = 3
        // L'onglet Enfants a été retiré : les dessins animés et films en famille restent dans Accueil, Films et Séries
        const val TAB_LIVE = 4
        const val TAB_SEARCH = 5
        const val TAB_SETTINGS = 6
    }
}

class Nav {
    companion object {
        /** Navigation active (pour afficher un message depuis n'importe quel composant). */
        var current: Nav? = null
    }

    val stack = mutableStateListOf<Screen>()
    var update by mutableStateOf<UpdateInfo?>(null)
    var toast by mutableStateOf<String?>(null)

    /** Minuterie de veille : heure (ms) à laquelle FaouziTV s'arrête, 0 = désactivée. */
    var sleepAt by mutableStateOf(0L)

    /** Passe à la durée suivante : désactivée → 30 → 60 → 90 → 120 min → désactivée. */
    fun cycleSleep() {
        val left = if (sleepAt > 0) ((sleepAt - System.currentTimeMillis()) / 60_000L).toInt() else 0
        val next = listOf(30, 60, 90, 120).firstOrNull { it > left + 1 }
        sleepAt = if (next == null) 0L else System.currentTimeMillis() + next * 60_000L
        toast = if (next == null) "Minuterie de veille désactivée" else "FaouziTV s'arrêtera dans $next min"
    }

    fun sleepLabel(): String {
        if (sleepAt <= 0) return "Désactivée"
        val m = ((sleepAt - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0) + 1
        return "Arrêt dans $m min"
    }

    val top: Screen? get() = stack.lastOrNull()

    fun push(s: Screen) { stack.add(s) }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        stack.lastOrNull()?.let {
            it.focus.restore = true
            if (it is Screen.Main) it.tabFocus[it.tab].restore = true
        }
        return true
    }

    fun replaceTop(s: Screen) {
        if (stack.isEmpty()) stack.add(s) else stack[stack.lastIndex] = s
    }

    fun reset(vararg screens: Screen) {
        stack.clear(); stack.addAll(screens)
    }
}
