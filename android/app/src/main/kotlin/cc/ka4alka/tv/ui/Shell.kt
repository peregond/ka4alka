package cc.ka4alka.tv.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import cc.ka4alka.core.Section
import cc.ka4alka.tv.AppViewModel
import cc.ka4alka.tv.LibraryState
import cc.ka4alka.tv.Screen
import cc.ka4alka.tv.isTopLevel
import kotlinx.coroutines.delay

private data class Destination(val screen: Screen, val label: String, val icon: ImageVector)

private val searchDestination = Destination(Screen.Search, "Поиск", Icons.Filled.Search)
private val mainDestinations = listOf(
    Destination(Screen.Home, "Главная", Icons.Filled.Home),
    Destination(Screen.Movies, "Фильмы", Icons.Filled.Movie),
    Destination(Screen.Series, "Сериалы", Icons.Filled.Tv),
    Destination(Screen.Saved, "Сохранённое", Icons.Filled.Favorite),
    Destination(Screen.Computer, "Компьютер", Icons.Filled.Computer),
)
// Like the desktop apps: the working places at the top, downloads and settings at the bottom.
private val bottomDestinations = listOf(
    Destination(Screen.Downloads, "Загрузки", Icons.Filled.Download),
    Destination(Screen.Settings, "Настройки", Icons.Filled.Settings),
)

/** Navigation rail on the left (icons, opening to labels while it has focus) and the current screen to the right of it. */
@Composable
fun AppShell(vm: AppViewModel, askExit: Boolean, onStay: () -> Unit, onExit: () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalPageMemory provides vm.memory) { ShellContent(vm, askExit, onStay, onExit) }
}

/** A page appears with a short fade and a small rise, so changing pages feels like a movement and not a cut. The content is composed at once: focus never waits for the animation. */
@Composable
private fun PageEnter(key: Any, content: @Composable () -> Unit) {
    val progress = remember(key) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(key) { progress.animateTo(1f, androidx.compose.animation.core.tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value; translationY = (1f - progress.value) * 20.dp.toPx() }) { content() }
}

@Composable
private fun ShellContent(vm: AppViewModel, askExit: Boolean, onStay: () -> Unit, onExit: () -> Unit) {
    val library by vm.library.collectAsStateWithLifecycleCompat()
    val screen = vm.current
    if (screen is Screen.Player) { PlayerScreen(vm); return }
    // Focus goes into the page whenever it changes, so the rail stays collapsed until the user steps left.
    val focusManager = LocalFocusManager.current
    var railFocused by remember { mutableStateOf(true) }
    // The menu takes focus only after a Left press that found nothing further left on the page; up and down at the page's edge never reach it.
    var wantRail by remember { mutableStateOf(false) }
    // A page with nothing to focus (an empty list) leaves the menu as the only way on, so the menu is then always reachable.
    var pageFocused by remember { mutableStateOf(false) }
    // Whether anything at all holds focus: a closed dialog or a page that was still empty leaves nothing focused, and only then is focus put on the menu.
    var anyFocus by remember { mutableStateOf(false) }
    val railEntry = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(wantRail) { if (wantRail) runCatching { railEntry.requestFocus() } }
    val railProgress by androidx.compose.animation.core.animateFloatAsState(if (railFocused) 1f else 0f, label = "railProgress")
    val ready = library is LibraryState.Ready
    val tip by vm.linkTip.collectAsStateWithLifecycleCompat()
    // Counts the remote's key presses: the step into the page below gives way as soon as the viewer presses anything themself.
    val keyStamp = remember { java.util.concurrent.atomic.AtomicInteger() }
    // Focus goes into the page after every page change, and again after a dialog closes. The content of a page can appear well after the page itself
    // (the lists are worked out off the main thread, and a slow television needs seconds for it), and a closed dialog leaves nothing focused; so the step is retried
    // until the page has something to focus, or the viewer takes the remote into their own hands.
    LaunchedEffect(screen, ready, tip, askExit) {
        if (tip || askExit) return@LaunchedEffect
        val stamp = keyStamp.get()
        delay(400)
        var tries = 0
        var stuck = 0
        while (!pageFocused && keyStamp.get() == stamp && tries < 160) {
            if (!anyFocus) {
                // Nothing holds focus: take the first focusable of the tree (the page comes before the menu in it); the menu itself only if that fails.
                if (!focusManager.moveFocus(FocusDirection.Next)) runCatching { railEntry.requestFocus() }
            } else if (!focusManager.moveFocus(FocusDirection.Right)) {
                // Focus is in the menu and a step to the right finds nothing (the page may still be empty, or its first item is not to the right of this menu item):
                // after a while start over from the top of the tree, whose first focusable is the first item of the page. An empty page just gives the focus back to the menu.
                stuck++
                if (stuck % 6 == 0) {
                    android.util.Log.i("Kachalka", "focus: no step to the right after $stuck tries on $screen, starting from the top")
                    focusManager.clearFocus(force = true)
                    focusManager.moveFocus(FocusDirection.Next)
                }
            }
            if (pageFocused) break
            delay(250); tries++
        }
        android.util.Log.i("Kachalka", "focus into the page: pageFocused=$pageFocused after $tries retries on $screen")
    }
    Box(Modifier.fillMaxSize().background(Color.Black).background(Brush.radialGradient(listOf(Color(0x2E5BE3B5), Color.Transparent), center = androidx.compose.ui.geometry.Offset(0f, 0f), radius = 1500f)).onFocusChanged { anyFocus = it.hasFocus }.onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) keyStamp.incrementAndGet(); false }) {
        // While the menu is open the page slides aside, shrinks a little and dims.
        Box(
            Modifier.fillMaxSize()
                .onFocusChanged { pageFocused = it.hasFocus }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft && !railFocused) {
                        if (!focusManager.moveFocus(FocusDirection.Left)) wantRail = true
                        true
                    } else false
                }
                .graphicsLayer {
                // Shrinks towards the right-hand edge, so the page never slides off the screen: its left edge makes room for the open menu.
                val room = 150.dp.toPx() * railProgress
                alpha = 1f - 0.55f * railProgress
                scaleX = if (size.width > 0f) 1f - room / size.width else 1f; scaleY = scaleX
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
            },
        ) {
            PageEnter(Pair(screen, ready)) {
            when (val state = library) {
                LibraryState.Loading -> Box(Modifier.fillMaxSize()) {
                    LibrarySkeleton()
                    Text("Загружаем библиотеку…", color = KD.textSecondary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp))
                }
                is LibraryState.Failed -> when (screen) {
                    Screen.Settings -> SettingsScreen(vm)
                    Screen.Downloads -> DownloadsScreen(vm)
                    Screen.Computer -> ComputerScreen(vm)
                    else -> EmptyState(Icons.Filled.WifiOff, "Нет связи с библиотекой", state.reason + "\nПроверь интернет: каталог загрузится сам, когда связь появится.", Modifier.padding(start = LEFT_INSET), actionLabel = "Повторить сейчас", onAction = { vm.retryLibrary() })
                }
                is LibraryState.Ready -> when (screen) {
                    Screen.Home -> HomeScreen(vm, state.library)
                    Screen.Movies -> BrowseScreen(vm, state.library, Section.Movies)
                    Screen.Series -> BrowseScreen(vm, state.library, Section.Series)
                    Screen.Search -> SearchScreen(vm, state.library)
                    Screen.Saved -> SavedScreen(vm, state.library)
                    Screen.Downloads -> DownloadsScreen(vm)
                    Screen.Computer -> ComputerScreen(vm)
                    Screen.Settings -> SettingsScreen(vm)
                    is Screen.Detail -> DetailScreen(vm, state.library, screen.id)
                    Screen.Player -> Unit
                }
            }
            }
        }
        if (askExit) ExitDialog(onStay = onStay, onLeave = onExit)
        if (tip) LinkTipDialog(vm)
        val computer by vm.computer.collectAsStateWithLifecycleCompat()
        val note = computer.message
        if (note != null && screen !is Screen.Computer) {
            LaunchedEffect(note) { delay(5000); vm.clearComputerMessage() }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xF2232B27)).padding(horizontal = 28.dp, vertical = 16.dp)) {
                Text(note, color = Color.White, style = MaterialTheme.typography.titleSmall)
            }
        }
        // Posters that scroll to the left edge fade out under the menu instead of being cut off.
        Box(Modifier.fillMaxHeight().width(LEFT_INSET + 40.dp).background(Brush.horizontalGradient(listOf(Color(0xE6000000), Color.Transparent))))
        // The rail stays on every page (also on a title page), so the left strip is never empty.
        Rail(vm, screen, railFocused, railFocused || wantRail || !pageFocused, railEntry) { railFocused = it; if (!it) wantRail = false }
    }
}

@Composable
private fun Rail(vm: AppViewModel, current: Screen, open: Boolean, enabled: Boolean, entry: androidx.compose.ui.focus.FocusRequester, onFocus: (Boolean) -> Unit) {
    val width by animateDpAsState(if (open) 250.dp else 72.dp, label = "railWidth")
    Box(
        Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp).fillMaxHeight().width(width)
            .clip(RoundedCornerShape(32.dp))
            .background(if (open) Color(0xF2171D1A) else Color.Transparent)
            .onFocusChanged { onFocus(it.hasFocus) },
    ) {
        Column(Modifier.fillMaxHeight().padding(horizontal = 8.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // The app's own icon and name sit above the menu.
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(cc.ka4alka.tv.R.drawable.ic_launcher), null,
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)),
                )
                if (open) Text("Качалка", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
            val all = listOf(searchDestination) + mainDestinations + bottomDestinations
            val entryItem = all.firstOrNull { it.screen == current } ?: mainDestinations.first()
            RailItem(vm, searchDestination, current, open, enabled, entry.takeIf { entryItem === searchDestination })
            androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
            for (item in mainDestinations) RailItem(vm, item, current, open, enabled, entry.takeIf { entryItem === item })
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            for (item in bottomDestinations) RailItem(vm, item, current, open, enabled, entry.takeIf { entryItem === item })
        }
    }
}

@Composable
private fun RailItem(vm: AppViewModel, item: Destination, current: Screen, open: Boolean, enabled: Boolean, entry: androidx.compose.ui.focus.FocusRequester?) {
    val selected = item.screen == current
    val target = if (entry != null) Modifier.focusRequester(entry) else Modifier
    Focusable(onClick = { vm.open(item.screen) }, modifier = Modifier.fillMaxWidth().height(52.dp).focusProperties { canFocus = enabled }.then(target), shape = RoundedCornerShape(26.dp), focusedScale = 1.0f, ring = false) { focused ->
        Row(
            Modifier.fillMaxSize().background(if (focused) KD.accent else if (selected && open) KD.secondaryContainer else Color.Transparent).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(item.icon, item.label, tint = if (focused) KD.accentInk else if (selected) KD.accent else Color.White, modifier = Modifier.size(28.dp))
            if (open) Text(item.label, color = if (focused) KD.accentInk else if (selected) KD.onSecondaryContainer else Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}
