package com.faouzi.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import coil.compose.AsyncImage
import com.faouzi.tv.data.Category
import com.faouzi.tv.data.Tags
import com.faouzi.tv.data.VodItem
import kotlinx.coroutines.delay

object C {
    val bg = Color(0xFF0B0B0F)
    val surface = Color(0xFF1A1A22)
    val surface2 = Color(0xFF26262F)
    val accent = Color(0xFFFF7A00)
    val text = Color.White
    val dim = Color(0xFFB0B0BA)
    val focus = Color.White
}

/** Mémorise l'élément focalisé d'un écran pour le retrouver au retour. */
class FocusMemory {
    var key: String? = null
    var restore = false
    /** Incrémenté par [request] : les éléments déjà affichés revérifient s'ils doivent prendre le focus. */
    var tick by mutableIntStateOf(0)
        private set

    /** Redonne le focus à l'élément [k] s'il est affiché, sinon au premier élément de l'écran. */
    fun request(k: String?) { key = k; restore = true; tick++ }
}

/**
 * Donne le focus à cet élément au retour sur l'écran (ou au premier affichage si [initial]).
 * Si l'élément à retrouver a disparu (retiré de Ma liste, de « Continuer »…), l'élément [initial] le remplace :
 * le focus n'est jamais perdu.
 */
@Composable
fun Modifier.remembered(mem: FocusMemory, key: String, initial: Boolean = false): Modifier {
    val fr = remember { FocusRequester() }
    val hasFocus = remember { booleanArrayOf(false) }
    val isInitial by rememberUpdatedState(initial)
    suspend fun grab() {
        // Plusieurs essais : sur la Fire TV, l'élément peut être placé un peu après sa création
        // (au retour du plein écran, la liste des chaînes met parfois plus d'une demi-seconde à se placer)
        for (attempt in 0 until 25) {
            delay(60)
            if (hasFocus[0]) break
            try { fr.requestFocus() } catch (_: Exception) { }
        }
    }
    LaunchedEffect(mem.tick) {
        val want = (mem.restore && mem.key == key) || (mem.key == null && isInitial)
        if (want) {
            grab()
            mem.restore = false
            if (mem.key == null) mem.key = key
        } else if (mem.restore && isInitial) {
            // Personne n'a repris le focus : l'élément mémorisé n'existe plus
            delay(700)
            if (mem.restore) { mem.restore = false; mem.key = key; grab() }
        }
    }
    return this.focusRequester(fr).onFocusChanged { hasFocus[0] = it.isFocused; if (it.isFocused) mem.key = key }
}

/**
 * Garde le focus de la télécommande à l'intérieur (fenêtres et menus affichés par-dessus) :
 * les flèches ne peuvent plus atteindre ce qu'il y a derrière.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.focusTrap(): Modifier = this
    .focusProperties {
        exit = { dir ->
            if (dir == FocusDirection.Up || dir == FocusDirection.Down || dir == FocusDirection.Left || dir == FocusDirection.Right) FocusRequester.Cancel
            else FocusRequester.Default
        }
    }
    .focusGroup()

/** Zoom de focus appliqué au dessin (graphicsLayer) : pas de recomposition pendant l'animation. */
fun Modifier.zoom(scale: androidx.compose.runtime.State<Float>): Modifier =
    graphicsLayer { scaleX = scale.value; scaleY = scale.value }

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val bg = when {
        focused -> C.focus
        primary -> C.accent
        selected -> C.surface2
        else -> C.surface
    }
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, color = if (focused) Color.Black else C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun CheckRow(label: String, checked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, sub: String? = null) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(20.dp).clip(RoundedCornerShape(4.dp))
                .background(if (checked) C.accent else Color.Transparent)
                .border(2.dp, if (checked) C.accent else if (focused) Color.Black else C.dim, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Text(label, color = if (focused) Color.Black else C.text, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub != null) Text(sub, color = if (focused) Color.DarkGray else C.dim, fontSize = 13.sp)
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(3.dp).fillMaxWidth().background(Color(0x66FFFFFF))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(3.dp).background(C.accent))
    }
}

@Composable
fun PosterCard(
    item: VodItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    subtitle: String? = null,
    width: Dp = 104.dp,
    onFocused: () -> Unit = {},
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    // Zoom lu au moment du dessin seulement : l'animation ne recompose pas l'affiche à chaque image
    val scale = animateFloatAsState(if (focused) 1.1f else 1f, label = "scale")
    // Toujours la dernière version du rappel (sinon l'affiche peut prévenir un écran qui n'existe plus)
    val notify by rememberUpdatedState(onFocused)
    LaunchedEffect(focused) { if (focused) notify() }
    Column(modifier.width(width).zoom(scale).clickable(interactionSource = src, indication = null, onClick = onClick)) {
        Box(
            Modifier
                .width(width).height(width * 1.5f)
                .clip(RoundedCornerShape(6.dp))
                .background(C.surface)
                .border(if (focused) 3.dp else 0.dp, if (focused) C.focus else Color.Transparent, RoundedCornerShape(6.dp)),
        ) {
            Text(
                item.title, color = C.dim, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(6.dp), maxLines = 4,
            )
            if (item.image != null) {
                AsyncImage(
                    model = com.faouzi.tv.util.Img.poster(item.image), contentDescription = item.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (progress != null && progress > 0f) {
                ProgressLine(progress, Modifier.align(Alignment.BottomCenter))
            }
            langBadge(item.lang)?.let { b ->
                LangTag(b, Modifier.align(Alignment.TopEnd).padding(5.dp))
            }
        }
        if (focused || subtitle != null) {
            Text(
                subtitle ?: item.title, color = if (focused) C.text else C.dim, fontSize = 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
        } else Spacer(Modifier.height(17.dp))
    }
}

@Composable
fun CategoryTile(cat: Category, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale = animateFloatAsState(if (focused) 1.08f else 1f, label = "scale")
    Column(
        modifier
            .width(170.dp).height(74.dp).zoom(scale)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(cat.cleanName, color = if (focused) Color.Black else C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val sub = listOfNotNull(Tags.langNames[cat.lang]?.takeIf { cat.lang.isNotEmpty() }, count?.let { titres(it) }).joinToString(" · ")
        if (sub.isNotEmpty()) Text(sub, color = if (focused) Color.DarkGray else C.dim, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
fun RowTitle(text: String) {
    Text(text, color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 48.dp, top = 10.dp, bottom = 6.dp))
}

/** Rangée horizontale d'affiches style Netflix. */
@Composable
fun PosterRow(
    title: String,
    items: List<VodItem>,
    rowKey: String,
    mem: FocusMemory,
    onClick: (VodItem) -> Unit,
    onFocused: (VodItem) -> Unit,
    progressOf: (VodItem) -> Float? = { null },
    subtitleOf: (VodItem) -> String? = { null },
    initialFocus: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    /** Touche ≡ (Menu) sur une affiche de la rangée, ex. « retirer de Continuer à regarder ». */
    onMenu: ((VodItem) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val unique = remember(items) { items.distinctBy { it.key } }
    val firstKey = items.first().key
    Column {
        RowTitle(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(unique, key = { it.key }) { item ->
                val k = "$rowKey/${item.key}"
                PosterCard(
                    item, onClick = { onClick(item) },
                    modifier = Modifier.remembered(mem, k, initial = initialFocus && item.key == firstKey).onLongOk { toggleMyList(item) }
                        .let { m -> if (onMenu == null) m else m.onPreviewKeyEvent { e ->
                            val c = e.nativeKeyEvent.keyCode
                            if (!isMenuKey(c)) return@onPreviewKeyEvent false
                            if (e.type == KeyEventType.KeyUp) onMenu(item)
                            true
                        } },
                    progress = progressOf(item), subtitle = subtitleOf(item),
                    onFocused = { onFocused(item) },
                )
            }
            if (trailing != null) item(key = "more") { trailing() }
        }
    }
}

@Composable
fun MoreTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Box(
        modifier.width(104.dp).height(156.dp).clip(RoundedCornerShape(6.dp))
            .background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("Voir tout ›", color = if (focused) Color.Black else C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun Banner(item: VodItem?, backdrop: String?, plot: String, meta: String, modifier: Modifier = Modifier, title: String = "") {
    Box(modifier.fillMaxWidth().height(230.dp)) {
        if (item != null) {
            val img = if (backdrop != null) com.faouzi.tv.util.Img.backdrop(backdrop) else com.faouzi.tv.util.Img.poster(item.image)
            AsyncImage(
                model = img, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth(if (backdrop != null) 0.75f else 0.4f).fillMaxSize().align(Alignment.TopEnd),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0.25f to C.bg, 0.65f to Color(0x990B0B0F), 1f to Color.Transparent)
                )
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to C.bg)))
            Column(Modifier.align(Alignment.CenterStart).padding(start = 48.dp, top = 20.dp).width(460.dp)) {
                Text(title.ifBlank { item.title }, color = C.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (meta.isNotBlank()) Text(meta, color = C.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                if (plot.isNotBlank()) Text(plot, color = C.dim, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

fun metaOf(item: VodItem, year: String = item.year, genre: String = item.genre): String = listOfNotNull(
    year.takeIf { it.isNotBlank() },
    item.rating.takeIf { it > 0 }?.let { "★ " + String.format(java.util.Locale.FRANCE, "%.1f", it) },
    genre.takeIf { it.isNotBlank() }?.take(40),
).joinToString("  •  ")

/** « 1 titre », « 12 titres ». */
fun titres(n: Int): String = if (n <= 1) "$n titre" else "$n titres"

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) String.format(java.util.Locale.FRANCE, "%d:%02d:%02d", h, m, sec) else String.format(java.util.Locale.FRANCE, "%d:%02d", m, sec)
}

fun clock(ms: Long): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE).format(java.util.Date(ms))

@Composable
fun TextTile(title: String, sub: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale = animateFloatAsState(if (focused) 1.08f else 1f, label = "scale")
    Column(
        modifier
            .width(170.dp).height(74.dp).zoom(scale)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = if (focused) Color.Black else C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub != null) Text(sub, color = if (focused) Color.DarkGray else C.dim, fontSize = 11.sp, maxLines = 1)
    }
}

/** Appui long sur OK (télécommande) : lance [action] sans déclencher le clic normal. */
fun Modifier.onLongOk(action: () -> Unit): Modifier = composed {
    var consumed by remember { androidx.compose.runtime.mutableStateOf(false) }
    onPreviewKeyEvent { e ->
        val c = e.nativeKeyEvent.keyCode
        if (c != android.view.KeyEvent.KEYCODE_DPAD_CENTER && c != android.view.KeyEvent.KEYCODE_ENTER) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 1) {
            consumed = true; action(); return@onPreviewKeyEvent true
        }
        if (consumed) {
            if (e.type == KeyEventType.KeyUp) consumed = false
            return@onPreviewKeyEvent true
        }
        false
    }
}

/** Appui long OK sur une affiche : ajoute / retire de Ma liste. */
fun toggleMyList(item: VodItem) {
    val app = com.faouzi.tv.FaouziApp.instance
    val added = app.store.toggleFavorite(item.key)
    if (added) app.store.markSeriesSeen(item)
    Nav.current?.toast = if (added) "✓ ${item.title} ajouté à Ma liste" else "${item.title} retiré de Ma liste"
}

/** Code de la touche ☰ des télécommandes TCL (différent du Menu Android standard). */
const val KEY_TCL_MENU = 4514

/** Touche « options » : ≡ de la Fire TV, ☰ de la TCL, ou touche rouge. */
fun isMenuKey(code: Int) = code == android.view.KeyEvent.KEYCODE_MENU || code == android.view.KeyEvent.KEYCODE_BOOKMARK ||
    code == KEY_TCL_MENU || code == android.view.KeyEvent.KEYCODE_PROG_RED

/**
 * Rangées sous la bannière, façon Netflix : la rangée sélectionnée vient toujours se placer en haut
 * (plus d'affiches coupées à moitié sous le résumé), et le haut de la liste se fond dans le fond au lieu
 * d'une coupure nette. [content] reçoit le comportement normal, à remettre dans les rangées horizontales.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FadedRows(modifier: Modifier = Modifier, content: @Composable (androidx.compose.foundation.gestures.BringIntoViewSpec) -> Unit) {
    val rowSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Haut de l'affiche sélectionnée à 56 dp du haut de la liste : le titre de sa rangée reste visible juste au-dessus
    val top = with(density) { 56.dp.toPx() }
    val spec = remember(top) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - top
        }
    }
    Box(modifier) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec) {
            content(rowSpec)
        }
        Box(Modifier.fillMaxWidth().height(18.dp).background(Brush.verticalGradient(0f to C.bg, 1f to Color.Transparent)))
    }
}

/** Nom court d'une version (VF, VO, VOSTFR, 4K…), ou la catégorie du fournisseur si la langue est inconnue. */
fun versionName(v: com.faouzi.tv.data.VodItem): String =
    com.faouzi.tv.data.Tags.versionLabel(v, com.faouzi.tv.FaouziApp.instance.catalog.categoryOf(v)?.cleanName)

/** Étiquette de langue discrète : petit texte fin, blanc translucide sur voile sombre léger, sans couleur. */
@Composable
fun LangTag(text: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.TextUnit = 8.sp) {
    Text(text, color = Color.White.copy(alpha = 0.85f), fontSize = size, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp,
        modifier = modifier.clip(RoundedCornerShape(2.dp)).background(Color(0x59000000)).padding(horizontal = 3.dp, vertical = 0.dp))
}

/** Petit badge de langue sur les affiches : VF, VOSTFR, VO, MULTI, ou le code (AR, TR…). */
fun langBadge(lang: String): String? = when (lang) {
    "" -> null; "FR" -> "VF"; "EN" -> "VO"; "4K" -> null; else -> lang
}
