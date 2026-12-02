package com.faouzi.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.faouzi.tv.BuildConfig
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.LiveChannel
import com.faouzi.tv.data.Progress
import com.faouzi.tv.data.VodItem
import com.faouzi.tv.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MainScreen(s: Screen.Main, nav: Nav) {
    val tabs = listOf("Direct", "Films", "Séries", "Recherche", "Réglages")
    val tabFrs = remember { List(tabs.size) { FocusRequester() } }
    val holder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(22)
            Spacer(Modifier.width(28.dp))
            Row(Modifier.focusProperties { enter = { tabFrs[s.tab] } }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { i, label ->
                    TabItem(label, s.tab == i, Modifier.focusRequester(tabFrs[i]).onFocusChanged { if (it.isFocused && s.tab != i) s.tab = i })
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            key(s.tab) {
                holder.SaveableStateProvider("tab${s.tab}") {
                    val mem = s.tabFocus[s.tab]
                    when (s.tab) {
                        Screen.TAB_LIVE -> LiveTab(nav, mem)
                        Screen.TAB_MOVIES -> VodHome(ContentType.MOVIE, nav, mem)
                        Screen.TAB_SERIES -> VodHome(ContentType.SERIES, nav, mem)
                        Screen.TAB_SEARCH -> SearchTab(nav, mem)
                        else -> SettingsTab(nav, mem)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabItem(label: String, selected: Boolean, modifier: Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Column(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(if (focused) C.focus else Color.Transparent)
            .clickable(interactionSource = src, indication = null) { }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label, fontSize = 15.sp,
            color = if (focused) Color.Black else if (selected) C.text else C.dim,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Box(Modifier.width(18.dp).height(2.dp).background(if (selected && !focused) C.accent else Color.Transparent))
    }
}

/** Accueil Films ou Séries, style Netflix. */
@Composable
fun VodHome(type: ContentType, nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    val ver = app.catalog.version
    val rev = app.store.revision
    val banner by produceState(emptyList<VodItem>(), ver, type) {
        value = withContext(Dispatchers.Default) { app.catalog.bannerItems(type) }
    }
    var rot by remember { mutableIntStateOf(0) }
    var focused by remember { mutableStateOf<VodItem?>(null) }
    var moves by remember { mutableIntStateOf(0) }
    LaunchedEffect(banner) { while (banner.size > 1) { delay(8000); if (moves <= 1) rot++ } }
    val shown = if (moves <= 1 || focused == null) banner.getOrNull(if (banner.isEmpty()) 0 else rot % banner.size) ?: focused else focused

    var backdrop by remember { mutableStateOf<String?>(null) }
    var plot by remember { mutableStateOf("") }
    var meta by remember { mutableStateOf("") }
    LaunchedEffect(shown?.key) {
        val it = shown ?: return@LaunchedEffect
        backdrop = it.backdrop; plot = it.plot; meta = metaOf(it)
        if (it.type == ContentType.MOVIE) {
            app.catalog.cachedMovieInfo(it.id)?.let { i -> backdrop = i.backdrop; plot = i.plot; meta = metaOf(it, i.year, i.genre) }
                ?: run {
                    delay(400)
                    app.catalog.movieInfo(it.id)?.let { i -> backdrop = i.backdrop; plot = i.plot; meta = metaOf(it, i.year, i.genre) }
                }
        }
    }

    data class Rows(
        val cont: List<Pair<VodItem, Progress>>, val favs: List<VodItem>, val recent: List<VodItem>,
        val forYou: List<VodItem>, val cats: List<com.faouzi.tv.data.Category>, val allCats: List<com.faouzi.tv.data.Category>,
        val ready: Boolean = true,
    )
    val empty = Rows(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), ready = false)
    // Calcul des rangées en arrière-plan (gros catalogues : ne pas bloquer l'écran)
    var rowsError by remember { mutableStateOf<String?>(null) }
    val rows by produceState(empty, ver, rev, type) {
        value = try { withContext(Dispatchers.Default) { Rows(
            cont = app.store.continueWatching(type).mapNotNull { p ->
                (app.catalog.itemByKey(p.key) as? VodItem)?.let { it to p }
            },
            favs = app.catalog.favorites(type),
            recent = app.catalog.recentlyAdded(type),
            forYou = app.catalog.forYou(type),
            cats = app.catalog.homeCategories(type),
            allCats = app.catalog.visibleCategories(type),
        ) } } catch (e: Exception) {
            rowsError = "${e.javaClass.simpleName}: ${e.message}"
            empty.copy(ready = true)
        }
    }
    val onFocused: (VodItem) -> Unit = { focused = it; moves++ }
    val open: (VodItem) -> Unit = { openItem(it, nav) }
    val firstRow = when {
        rows.cont.isNotEmpty() -> "cont"; rows.favs.isNotEmpty() -> "fav"; rows.recent.isNotEmpty() -> "recent"
        rows.forYou.isNotEmpty() -> "foryou"; else -> rows.cats.firstOrNull()?.key ?: ""
    }

    Column(Modifier.fillMaxSize()) {
        Banner(shown, backdrop, plot, meta, Modifier.height(190.dp))
        val err = app.catalog.vodError ?: rowsError
        if (err != null) {
            Text("Erreur de chargement : $err\nEssaie Réglages › Rafraîchir la liste, et envoie-moi ce message si ça continue.", color = C.text, modifier = Modifier.padding(48.dp))
        } else if (!rows.ready || !app.catalog.vodReady) {
            Text(if (!app.catalog.vodReady) "Chargement des films et séries…" else "Préparation de l'accueil…", color = C.dim, modifier = Modifier.padding(48.dp))
        } else if (ver == 0 || (rows.allCats.isEmpty() && rows.recent.isEmpty())) {
            Text("Aucun contenu. Va dans Réglages › Rafraîchir la liste.", color = C.dim, modifier = Modifier.padding(48.dp))
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 40.dp)) {
            if (rows.cont.isNotEmpty()) item(key = "cont") {
                val map = rows.cont.toMap()
                PosterRow(
                    "Continuer à regarder", rows.cont.map { it.first }, "cont", mem,
                    onClick = { item -> map[item]?.let { resume(item, it, nav) } }, onFocused = onFocused,
                    progressOf = { map[it]?.fraction }, initialFocus = firstRow == "cont",
                    subtitleOf = { item -> map[item]?.takeIf { item.type == ContentType.SERIES }?.let { "S${it.season}É${it.episodeNum} · ${item.name}" } },
                )
            }
            if (rows.favs.isNotEmpty()) item(key = "fav") {
                PosterRow("Mes favoris", rows.favs, "fav", mem, open, onFocused, initialFocus = firstRow == "fav")
            }
            if (rows.recent.isNotEmpty()) item(key = "recent") {
                PosterRow("Ajouts récents", rows.recent, "recent", mem, open, onFocused, initialFocus = firstRow == "recent",
                    progressOf = { app.store.progressOf(it.key)?.fraction })
            }
            if (rows.forYou.isNotEmpty()) item(key = "foryou") {
                PosterRow("Pour toi", rows.forYou, "foryou", mem, open, onFocused, initialFocus = firstRow == "foryou")
            }
            items(rows.cats.distinctBy { it.key }, key = { it.key }) { cat ->
                val list = remember(ver, cat.key) { app.catalog.itemsOfCategory(type, cat.id).take(30) }
                PosterRow(
                    cat.cleanName, list, cat.key, mem, open, onFocused, initialFocus = firstRow == cat.key,
                    progressOf = { app.store.progressOf(it.key)?.fraction },
                    trailing = { MoreTile({ nav.push(Screen.CategoryGrid(type, cat.id)) }, Modifier.remembered(mem, "${cat.key}/more")) },
                )
            }
            if (rows.allCats.isNotEmpty()) item(key = "allcats") {
                Column {
                    RowTitle("Toutes les catégories")
                    LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item(key = "allgrid") {
                            TvButton("Tout voir ›", { nav.push(Screen.AllCategories(type)) }, Modifier.remembered(mem, "all/grid"))
                        }
                        items(rows.allCats.distinctBy { it.key }, key = { it.key }) { c ->
                            CategoryTile(c, { nav.push(Screen.CategoryGrid(type, c.id)) }, Modifier.remembered(mem, "all/${c.key}"))
                        }
                    }
                }
            }
        }
    }
}

fun openItem(item: VodItem, nav: Nav) {
    if (item.type == ContentType.MOVIE) nav.push(Screen.MovieDetail(item.id)) else nav.push(Screen.SeriesDetail(item.id))
}

/** Reprise directe depuis « Continuer à regarder ». */
fun resume(item: VodItem, p: Progress, nav: Nav) {
    if (item.type == ContentType.MOVIE) {
        nav.push(Screen.Player(PlayRequest(ContentType.MOVIE, item.id, item.ext, p.position)))
    } else {
        nav.push(Screen.Player(PlayRequest(ContentType.SERIES, item.id, p.ext, p.position, p.episodeId, p.season, p.episodeNum)))
    }
}

@Composable
fun ChannelTile(ch: LiveChannel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Column(
        modifier.width(150.dp).clip(RoundedCornerShape(8.dp))
            .background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(120.dp, 60.dp), contentAlignment = Alignment.Center) {
            if (ch.icon != null) AsyncImage(ch.icon, ch.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            else Text(ch.name.take(12), color = if (focused) Color.Black else C.dim, fontSize = 12.sp)
        }
        Text(ch.name, color = if (focused) Color.Black else C.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
fun SearchTab(nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    var q by rememberSaveable { mutableStateOf("") }
    var res by remember { mutableStateOf(Triple(emptyList<LiveChannel>(), emptyList<VodItem>(), emptyList<VodItem>())) }
    val ver = app.catalog.version
    LaunchedEffect(q, ver) {
        delay(350)
        res = withContext(Dispatchers.Default) { app.catalog.search(q) }
    }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = C.text, unfocusedTextColor = C.text, focusedBorderColor = C.accent, unfocusedBorderColor = C.dim,
        focusedLabelColor = C.accent, unfocusedLabelColor = C.dim, cursorColor = C.accent,
    )
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, label = { Text("Rechercher une chaîne, un film, une série…") }, singleLine = true, colors = colors,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp).width(560.dp).remembered(mem, "field", initial = true),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 40.dp)) {
            if (res.first.isNotEmpty()) item(key = "ch") {
                Column {
                    RowTitle("Chaînes TV (${res.first.size})")
                    LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(res.first.distinctBy { it.key }, key = { it.key }) { ch ->
                            ChannelTile(ch, {
                                app.live.play(ch)
                                nav.push(Screen.LiveFull(ch.categoryId))
                            }, Modifier.remembered(mem, "s/${ch.key}"))
                        }
                    }
                }
            }
            item(key = "mv") { PosterRow("Films (${res.second.size})", res.second, "smv", mem, { openItem(it, nav) }, {}) }
            item(key = "se") { PosterRow("Séries (${res.third.size})", res.third, "sse", mem, { openItem(it, nav) }, {}) }
            if (q.length >= 2 && res.first.isEmpty() && res.second.isEmpty() && res.third.isEmpty()) item {
                Text("Aucun résultat pour « $q ».", color = C.dim, modifier = Modifier.padding(48.dp))
            }
        }
    }
}

@Composable
fun SettingsTab(nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    var refreshing by remember { mutableStateOf<String?>(null) }
    val creds = app.store.credentials
    val fmtLabel = when (app.store.streamFormat) { "ts" -> "TS uniquement"; "hls" -> "HLS uniquement"; else -> "Auto (TS puis HLS)" }

    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SettingRow("Rafraîchir la liste", refreshing ?: "Recharger chaînes, films et séries depuis le fournisseur", Modifier.remembered(mem, "refresh", initial = true)) {
                if (refreshing != null) return@SettingRow
                refreshing = "Démarrage…"
                scope.launch {
                    try {
                        app.catalog.refresh { refreshing = it }
                        nav.toast = "Liste à jour ✓"
                    } catch (e: Exception) {
                        nav.toast = "Échec : ${e.message}"
                    }
                    refreshing = null
                }
            }
        }
        item {
            SettingRow("Format du flux TV", fmtLabel, Modifier.remembered(mem, "format")) {
                app.store.streamFormat = when (app.store.streamFormat) { "auto" -> "ts"; "ts" -> "hls"; else -> "auto" }
            }
        }
        item { SettingRow("Langues de l'accueil", app.store.languages.joinToString(", ") { it.ifEmpty { "sans langue" } }, Modifier.remembered(mem, "langs")) { nav.push(Screen.Languages(false)) } }
        item { SettingRow("Genres préférés", "${app.store.genres.size} genre(s) choisi(s)", Modifier.remembered(mem, "genres")) { nav.push(Screen.Genres(false)) } }
        item { SettingRow("Masquer des catégories TV", "", Modifier.remembered(mem, "hl")) { nav.push(Screen.Hidden(ContentType.LIVE)) } }
        item { SettingRow("Masquer des catégories films", "", Modifier.remembered(mem, "hm")) { nav.push(Screen.Hidden(ContentType.MOVIE)) } }
        item { SettingRow("Masquer des catégories séries", "", Modifier.remembered(mem, "hs")) { nav.push(Screen.Hidden(ContentType.SERIES)) } }
        item {
            SettingRow("Vérifier les mises à jour", "Version actuelle : ${BuildConfig.VERSION_NAME}", Modifier.remembered(mem, "upd")) {
                scope.launch {
                    val u = Updater.check()
                    if (u != null) nav.update = u else nav.toast = "Tu as déjà la dernière version ✓"
                }
            }
        }
        item {
            SettingRow("Changer de compte", creds?.let { "${it.server} · ${it.user}" } ?: "", Modifier.remembered(mem, "account")) {
                app.live.stop()
                nav.reset(Screen.Login())
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Column(
        modifier.width(640.dp).clip(RoundedCornerShape(8.dp)).background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(title, color = if (focused) Color.Black else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (sub.isNotEmpty()) Text(sub, color = if (focused) Color.DarkGray else C.dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
