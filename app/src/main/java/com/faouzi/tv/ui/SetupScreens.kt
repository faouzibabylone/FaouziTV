package com.faouzi.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Tags

@Composable
private fun SetupFrame(title: String, subtitle: String, buttons: @Composable () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
        Text(title, color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = C.dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
fun LanguagesScreen(s: Screen.Languages, nav: Nav) {
    val app = FaouziApp.instance
    val detected = remember(app.catalog.version) { app.catalog.detectedLanguages() }
    var selected by remember { mutableStateOf(app.store.languages) }
    fun done() {
        app.store.languages = selected
        if (s.firstRun) nav.reset(Screen.Genres(firstRun = true)) else nav.pop()
    }
    SetupFrame(
        if (s.firstRun) "Bienvenue ! Choisis tes langues" else "Langues de l'accueil",
        "Seules ces langues sont mises en avant (accueil, bannière, « Pour toi »). Rien n'est supprimé : le reste reste dans « Toutes les catégories » et la recherche.",
        buttons = { TvButton(if (s.firstRun) "Continuer ›" else "Enregistrer", { done() }, Modifier.remembered(s.focus, "ok", initial = true), primary = true) },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(detected, key = { it.first }) { (code, count) ->
                val label = Tags.langNames[code] ?: code
                CheckRow(
                    if (code.isEmpty()) label else "$label ($code)", selected.contains(code),
                    { selected = if (selected.contains(code)) selected - code else selected + code },
                    Modifier.remembered(s.focus, "l:$code"), sub = "$count cat.",
                )
            }
        }
    }
}

@Composable
fun GenresScreen(s: Screen.Genres, nav: Nav) {
    val app = FaouziApp.instance
    var selected by remember { mutableStateOf(app.store.genres) }
    fun done() {
        app.store.genres = selected
        if (s.firstRun) {
            app.store.onboardingDone = true
            nav.reset(Screen.Main(Screen.TAB_MOVIES))
        } else nav.pop()
    }
    SetupFrame(
        if (s.firstRun) "Tes genres préférés" else "Genres préférés",
        "Ils servent à la bannière et à la rangée « Pour toi ». Ce que tu regardes plus de 10 minutes affine ensuite les suggestions.",
        buttons = { TvButton(if (s.firstRun) "Terminer ›" else "Enregistrer", { done() }, Modifier.remembered(s.focus, "ok", initial = true), primary = true) },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(Tags.genres, key = { it.id }) { g ->
                CheckRow(
                    g.label, selected.contains(g.id),
                    { selected = if (selected.contains(g.id)) selected - g.id else selected + g.id },
                    Modifier.remembered(s.focus, "g:${g.id}"),
                )
            }
        }
    }
}

@Composable
fun HiddenScreen(s: Screen.Hidden, nav: Nav) {
    val app = FaouziApp.instance
    val cats = remember(app.catalog.version) { app.catalog.categories(s.type) }
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    val hidden = app.store.hiddenCategories
    val title = when (s.type) {
        ContentType.LIVE -> "Catégories TV"
        ContentType.MOVIE -> "Catégories films"
        ContentType.SERIES -> "Catégories séries"
    }
    SetupFrame(
        "Masquer des catégories — $title",
        "Coche les catégories à masquer. Elles disparaissent des listes (tu peux les réafficher ici).",
        buttons = {
            TvButton("Terminé", { nav.pop() }, Modifier.remembered(s.focus, "ok", initial = true), primary = true)
            TvButton("Tout réafficher", { app.store.hiddenCategories = hidden.filter { !it.startsWith("${s.type.key}:") }.toSet() })
        },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(cats.distinctBy { it.key }, key = { it.key }) { c ->
                val isHidden = hidden.contains(c.key)
                CheckRow(
                    c.name, isHidden,
                    { app.store.hiddenCategories = if (isHidden) hidden - c.key else hidden + c.key },
                    Modifier.remembered(s.focus, c.key),
                )
            }
        }
    }
}
