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
        val tabFocus = Array(5) { FocusMemory() }
    }
    class CategoryGrid(val type: ContentType, val categoryId: String) : Screen()
    class AllCategories(val type: ContentType) : Screen()
    class MovieDetail(val movieId: Int) : Screen()
    class SeriesDetail(val seriesId: Int) : Screen()
    class Player(val request: PlayRequest) : Screen()
    class LiveFull(val group: String) : Screen()
    class Languages(val firstRun: Boolean) : Screen()
    class Genres(val firstRun: Boolean) : Screen()
    class Hidden(val type: ContentType) : Screen()

    companion object {
        private var nextId = 1
        const val TAB_LIVE = 0
        const val TAB_MOVIES = 1
        const val TAB_SERIES = 2
        const val TAB_SEARCH = 3
        const val TAB_SETTINGS = 4
    }
}

class Nav {
    val stack = mutableStateListOf<Screen>()
    var update by mutableStateOf<UpdateInfo?>(null)
    var toast by mutableStateOf<String?>(null)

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

    fun reset(vararg screens: Screen) {
        stack.clear(); stack.addAll(screens)
    }
}
