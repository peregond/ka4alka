package cc.ka4alka.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.ka4alka.core.Library
import cc.ka4alka.core.Person
import cc.ka4alka.core.Release
import cc.ka4alka.core.Section
import cc.ka4alka.core.Title
import cc.ka4alka.tv.AppViewModel
import cc.ka4alka.tv.Releases
import cc.ka4alka.tv.Screen
import coil.compose.AsyncImage

@Composable
fun DetailScreen(vm: AppViewModel, library: Library, id: String) {
    val title = library[id]
    if (title == null) { Message("Не нашли карточку", "Возможно, библиотека обновилась. Вернись назад и попробуй ещё раз.", Modifier.padding(start = 56.dp + LEFT_INSET, end = 56.dp, top = 56.dp)); return }
    val backdrops by vm.backdrops.collectAsStateWithLifecycleCompat()
    val releases by vm.releases.collectAsStateWithLifecycleCompat()
    val saved by vm.saved.collectAsStateWithLifecycleCompat()
    val computer by vm.computer.collectAsStateWithLifecycleCompat()
    LaunchedEffect(title.id) { vm.loadBackdrop(title); vm.loadReleases(title) }
    val loaded = releases[title.id]
    var season by remember(title.id) { mutableStateOf<Int?>(null) }
    // Titles of the same section that share the most genres, the better rated first; worked out off the main thread.
    val similar = rememberOffMain(library, "similar:${title.id}") { similarTo(library, title) }

    // Filters of the releases: quality, Russian sound, subtitles.
    var quality by remember(title.id) { mutableStateOf<Int?>(null) }
    var russian by remember(title.id) { mutableStateOf(false) }
    var subtitles by remember(title.id) { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // The header's buttons are the top of the page: when one takes focus, the page scrolls back up to the title instead of leaving it cut off.
    val toTop: () -> Unit = { scope.launch { listState.animateScrollToItem(0) } }
    val memory = LocalPageMemory.current

    Box(Modifier.fillMaxSize()) {
        val wide = backdrops[title.id]
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 40.dp, bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
            item { HeaderCard(vm, title, wide, title.id in saved, loaded, toTop) }
            if (title.cast.isNotEmpty()) item(key = "cast") { Cast(title.directors.take(2) + title.cast.take(14), memory.list("detail:cast:${title.id}")) { person -> memory.searchQuery = person.name; memory.searchSection = null; vm.stack.add(Screen.Search) } }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Раздачи", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    if (loaded is Releases.Loaded) RoundButton(Icons.Filled.Refresh, "Обновить список", onClick = { vm.loadReleases(title, force = true) })
                }
            }
            when (loaded) {
                null, Releases.Loading -> {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            CircularProgressIndicator(color = KD.accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                            Text("Ищем раздачи на трекерах…", color = KD.textSecondary, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    // Grey blocks hold the place of the rows that are about to arrive, so the page does not jump when they do.
                    items(3) { Shimmer(Modifier.fillMaxWidth().height(86.dp), RoundedCornerShape(16.dp)) }
                }
                is Releases.Loaded -> {
                    val seasons = loaded.items.mapNotNull { it.season }.distinct().sorted()
                    if (title.section == Section.Series && seasons.isNotEmpty()) item {
                        LazyRow(Modifier.bleed(56.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 10.dp, bottom = 10.dp)) {
                            item { Chip("Все сезоны", season == null, { season = null }) }
                            items(seasons) { s -> Chip("Сезон $s", season == s, { season = s }) }
                        }
                    }
                    val sizes = listOf(2160 to "4K", 1080 to "1080p", 720 to "720p").filter { (q, _) -> loaded.items.any { qualityBucket(it) == q } }
                    item {
                        LazyRow(Modifier.bleed(56.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 10.dp, bottom = 10.dp)) {
                            item { Chip("Все раздачи", quality == null && !russian && !subtitles, { quality = null; russian = false; subtitles = false }) }
                            items(sizes) { (q, label) -> Chip(label, quality == q, { quality = if (quality == q) null else q }) }
                            item { Chip("Русская озвучка", russian, { russian = !russian }) }
                            item { Chip("Субтитры", subtitles, { subtitles = !subtitles }) }
                        }
                    }
                    val rows = loaded.items.filter { (season == null || it.season == season) && (quality == null || qualityBucket(it) == quality) && (!russian || it.russianAudio || it.dubbed) && (!subtitles || it.subtitles) }
                    if (rows.isEmpty()) item {
                        Text(
                            if (loaded.failed.isNotEmpty()) "Источники сейчас не отвечают (${loaded.failed.joinToString(", ")}). Проверь интернет и обнови список."
                            else "Раздач для этого названия пока не нашлось.",
                            color = KD.textSecondary, style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    items(rows, key = { it.id }) { release -> ReleaseRow(release, linked = computer.linked, onWatch = { vm.watch(title, release) }, onDownload = { vm.downloadWithTip { vm.download(title, release) } }, onComputer = { vm.sendToComputer(title, release) }) }
                }
            }
            if (!similar.isNullOrEmpty()) item(key = "similar") { Similar(vm, similar) }
        }
    }
}

/** The top of the page as a rounded card, like the Mac app: the cover behind, the poster and the facts in front. */
@Composable
private fun HeaderCard(vm: AppViewModel, title: Title, wide: String?, saved: Boolean, releases: Releases?, onTop: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(KD.surface)) {
        if (wide != null) AsyncImage(wide, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        else if (title.poster != null) AsyncImage(title.poster, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(22.dp).alpha(0.9f))
        // Dark on the left and at the bottom to read the text, open elsewhere so the picture shows.
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color(0xE6000000), Color(0x99000000), Color(0x33000000)))))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.5f to Color(0x00000000), 1f to Color(0xCC000000))))
        Box(Modifier.padding(32.dp)) { Header(vm, title, saved, releases, onTop) }
    }
}

@Composable
private fun Header(vm: AppViewModel, title: Title, saved: Boolean, releases: Releases?, onTop: () -> Unit) {
    val resumeEntry = vm.continueWatching.collectAsStateWithLifecycleCompat().value.firstOrNull { it.mediaId == title.id }
    val best = (releases as? Releases.Loaded)?.items?.firstOrNull { it.recommended } ?: (releases as? Releases.Loaded)?.items?.firstOrNull { !it.poor && it.seeds > 0 }
    Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Poster(title.poster, Modifier.width(240.dp).height(360.dp), RoundedCornerShape(18.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title.title, color = Color.White, style = MaterialTheme.typography.displayMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (title.originalTitle != null) Text(title.originalTitle!!, color = KD.textSecondary, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                title.kinopoisk?.let { RatingMark(it, "КП") }
                title.imdb?.let { RatingMark(it, "IMDb") }
                Text(listOfNotNull(title.year.takeIf { it > 0 }?.toString(), title.genres.take(4).joinToString(", ").ifBlank { null }, title.country.ifBlank { null }).joinToString(" · "), color = KD.textSecondary, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            Text(title.description.ifBlank { "Описание пока не найдено." }, color = Color(0xD9FFFFFF), style = MaterialTheme.typography.bodyLarge, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.85f))
            Row(Modifier.padding(top = 10.dp).onFocusChanged { if (it.hasFocus) onTop() }, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (resumeEntry != null) PillButton("Продолжить · ${remainingLabel(resumeEntry)}", onClick = { vm.resumeWatching(resumeEntry) }, icon = Icons.Filled.PlayArrow, primary = true)
                if (best != null) PillButton("Смотреть · ${best.qualityLabel}", onClick = { vm.watch(title, best) }, icon = Icons.Filled.PlayArrow, primary = resumeEntry == null)
                else PillButton(if (releases is Releases.Loaded) "Нет раздач" else "Ищем раздачи…", onClick = {}, icon = Icons.Filled.PlayArrow, primary = true, enabled = false)
                RoundButton(if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (saved) "Убрать из сохранённого" else "В сохранённое", onClick = { vm.toggleSaved(title.id) }, active = saved)
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun Cast(people: List<Person>, state: androidx.compose.foundation.lazy.LazyListState, onPerson: (Person) -> Unit) {
    Column {
        Text("В ролях", color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 14.dp))
        LazyRow(Modifier.bleed(56.dp).focusRestorer(), state = state, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 12.dp, bottom = 12.dp)) {
            items(people, key = { it.role + it.name }) { person ->
                // The cards take focus, so the remote walks along the cast instead of jumping over it; the focused one is lit.
                Focusable(onClick = { onPerson(person) }, shape = RoundedCornerShape(18.dp), focusedScale = 1.06f, ring = false) { focused ->
                // Round photo, then the name and the role, all centred on the photo. The first name always sits on the first line and the rest on the second, so every card has the same shape.
                Column(Modifier.width(136.dp).background(if (focused) Color(0x33FFFFFF) else Color.Transparent).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Poster(person.photoUrl, Modifier.size(104.dp), CircleShape, person = true)
                    Text(person.name.trim().split(Regex("\\s+"), limit = 2).joinToString("\n"), color = Color.White, style = MaterialTheme.typography.bodyMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                    Text(if (person.role.startsWith("Режисс")) "Режиссёр" else "Актёр", color = KD.textTertiary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
                }
                }
            }
        }
    }
}

/** The release's picture size as one of the filter buckets: 2160 (4K), 1080 or 720; 0 for anything else. */
private fun qualityBucket(release: Release): Int = when { release.resolution >= 2160 -> 2160; release.resolution >= 1000 -> 1080; release.resolution >= 600 -> 720; else -> 0 }

/** Up to twenty titles that look like [title]: the same section, at least two shared genres (one when it has only one), most in common first, then by rating. */
private fun similarTo(library: Library, title: Title): List<Title> {
    val mine = title.genreKeys.toSet()
    if (mine.isEmpty()) return emptyList()
    val need = minOf(2, mine.size)
    return library.items.asSequence()
        .filter { it.id != title.id && it.section == title.section }
        .map { it to it.genreKeys.count { key -> key in mine } }
        .filter { it.second >= need }
        .sortedWith(compareByDescending<Pair<Title, Int>> { it.second }.thenByDescending { it.first.rating ?: 0.0 })
        .map { it.first }
        .take(20)
        .toList()
}

@Composable
private fun Similar(vm: AppViewModel, titles: List<Title>) {
    Column {
        Text("Похожее", color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 6.dp))
        LazyRow(Modifier.bleed(56.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 12.dp, bottom = 12.dp)) {
            items(titles, key = { it.id }) { other -> PosterCard(other, onClick = { vm.open(Screen.Detail(other.id)) }) }
        }
    }
}

private val WatchBlue = Color(0xFF5AA9FF)
private val DownloadGreen = Color(0xFF5BE3B5)

/** The picture size in its own colour: 4K gold, Full HD blue, HD teal, anything lower grey, a camera copy red. */
@Composable
private fun QualityTag(release: Release) {
    val color = when {
        release.poor -> KD.warning
        release.resolution >= 2160 -> Color(0xFFFFC857)
        release.resolution >= 1080 -> Color(0xFF5AA9FF)
        release.resolution >= 720 -> Color(0xFF5BE3B5)
        else -> Color(0xFFB0B0B8)
    }
    Text(release.qualityLabel, color = color, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 3.dp))
}

/** "Звук: русский (дубляж), английский · Субтитры: есть": read from the release's name, so "не указан" means the name says nothing. */
private fun languageLine(release: Release): String {
    val sound = listOfNotNull(
        if (release.russianAudio) (if (release.dubbed) "русский (дубляж)" else "русский") else null,
        if (release.englishAudio) "английский" else null,
    ).joinToString(", ").ifEmpty { "не указан" }
    return "Звук: $sound  ·  Субтитры: ${if (release.subtitles) "есть" else "не указаны"}"
}

/** What a viewer can do with a release; asked when a computer is linked, because then there are two places to put it. */
private enum class Ask { Watch, Download }

@Composable
private fun ChoiceDialog(title: String, options: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(KD.surface).padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall)
            options.forEachIndexed { i, (label, action) -> PillButton(label, onClick = { onDismiss(); action() }, primary = i == 0) }
            PillButton("Отмена", onClick = onDismiss)
        }
    }
}

@Composable
private fun ReleaseRow(release: Release, linked: Boolean, onWatch: () -> Unit, onDownload: () -> Unit, onComputer: () -> Unit) {
    var ask by remember { mutableStateOf<Ask?>(null) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xCC1C1C1E)).padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(release.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (release.recommended) TagText("Рекомендуем", color = KD.accent)
                QualityTag(release)
                if (release.hdr) TagText("HDR")
                Text(listOfNotNull(release.size?.let { formatBytes(it) }, "↑ ${release.seeds}", release.source).joinToString("  ·  "), color = KD.textSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            Text(languageLine(release), color = KD.textSecondary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PillButton("Смотреть", onClick = { if (linked) ask = Ask.Watch else onWatch() }, icon = Icons.Filled.PlayArrow, tint = WatchBlue)
        PillButton("Скачать", onClick = { if (linked) ask = Ask.Download else onDownload() }, icon = Icons.Filled.Download, tint = DownloadGreen)
    }
    when (ask) {
        Ask.Watch -> ChoiceDialog("Как смотреть?", listOf(
            "Смотреть здесь: скачивается на телевизор" to onWatch,
            "Скачать на компьютер, смотреть с него потом" to onComputer,
        )) { ask = null }
        Ask.Download -> ChoiceDialog("Куда скачать?", listOf(
            "На телевизор" to onDownload,
            "На компьютер" to onComputer,
        )) { ask = null }
        null -> Unit
    }
}
