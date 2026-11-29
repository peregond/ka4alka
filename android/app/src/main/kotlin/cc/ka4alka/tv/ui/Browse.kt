package cc.ka4alka.tv.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cc.ka4alka.core.Library
import cc.ka4alka.core.Search
import cc.ka4alka.core.Section
import cc.ka4alka.core.Shelves
import cc.ka4alka.core.Title
import cc.ka4alka.tv.AppViewModel
import cc.ka4alka.tv.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val genreChips = listOf<Pair<String?, String>>(
    null to "Все", "boevik" to "Боевик", "komediia" to "Комедия", "triller" to "Триллер", "fantastika" to "Фантастика",
    "uzhasy" to "Ужасы", "drama" to "Драма", "kriminal" to "Криминал", "multfilm" to "Мультфильм",
    "semeinyi" to "Семейный", "fentezi" to "Фэнтези", "detektiv" to "Детектив", "melodrama" to "Мелодрама",
    "prikliucheniia" to "Приключения", "istoriia" to "История", "biografiia" to "Биография", "dokumentalnyi" to "Документальный",
)

/** Movies or Series: the whole library of that kind in a grid, with a genre filter above it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowseScreen(vm: AppViewModel, library: Library, section: Section) {
    val memory = LocalPageMemory.current
    var genre by remember(section) { mutableStateOf(memory.genres[section]) }
    val found = rememberOffMain(library, "browse:${section.name}:${genre ?: ""}") { Shelves.browse(library, section, genre) }
    val items = found.orEmpty()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), state = memory.grid("browse:${section.name}:${genre ?: ""}"), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 36.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(section.label, color = Color.White, style = MaterialTheme.typography.headlineLarge)
                LazyRow(Modifier.bleed(56.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 10.dp, bottom = 10.dp)) {
                    items(genreChips) { (key, label) -> Chip(label, selected = genre == key, onClick = { genre = key; memory.genres[section] = key }) }
                }
            }
        }
        if (found != null && items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Filled.Movie, "Ничего не нашлось", "Для этого жанра в библиотеке пока нет названий.", actionLabel = "Показать все", onAction = { genre = null; memory.genres[section] = null }) }
        items(items, key = { it.id }) { title -> PosterCard(title, onClick = { vm.open(Screen.Detail(title.id)) }, page = "browse:${section.name}") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SavedScreen(vm: AppViewModel, library: Library) {
    val saved by vm.saved.collectAsStateWithLifecycleCompat()
    val items = remember(library, saved) { library.items.filter { it.id in saved } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), state = LocalPageMemory.current.grid("saved"), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 36.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Text("Сохранённое", color = Color.White, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(bottom = 8.dp)) }
        if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Filled.Favorite, "В сохранённом пока пусто", "Нажми на сердечко в карточке фильма или сериала, и он появится здесь.", actionLabel = "Смотреть фильмы", onAction = { vm.open(Screen.Movies) }) }
        items(items, key = { it.id }) { title -> PosterCard(title, onClick = { vm.open(Screen.Detail(title.id)) }, page = "saved") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(vm: AppViewModel, library: Library) {
    val memory = LocalPageMemory.current
    val query = memory.searchQuery
    val section = memory.searchSection
    var results by remember { mutableStateOf(memory.searchResults) }
    // Voice input goes through the system's own recogniser (Google's on Android TV): the same panel as the remote's microphone, no permission needed here.
    var voiceNote by remember { mutableStateOf<String?>(null) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        if (result.resultCode == Activity.RESULT_OK && !heard.isNullOrEmpty()) { memory.searchQuery = heard; voiceNote = null }
    }
    val startVoice = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Назови фильм или сериал")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try { speech.launch(intent); voiceNote = null }
        catch (e: Exception) { voiceNote = "На этом телевизоре нет голосового ввода. Включи Google Ассистент или голосовую клавиатуру в настройках системы." }
    }
    val popular = rememberOffMain(library, "popular:${section?.name ?: ""}") { if (section == null) Shelves.home(library).firstOrNull()?.items.orEmpty().take(14) else Shelves.browse(library, section, null).take(14) }.orEmpty()
    LaunchedEffect(query, section, library) {
        delay(200)
        results = withContext(Dispatchers.Default) { Search.run(library.items, query, 90, section) }
        memory.searchResults = results
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), state = memory.grid("search"), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 36.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Поиск", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                Row(
                    Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(KD.surface).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(Icons.Filled.Search, null, tint = KD.textSecondary, modifier = Modifier.size(28.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Название фильма или сериала", color = KD.textTertiary, style = MaterialTheme.typography.titleLarge)
                        BasicTextField(
                            value = query, onValueChange = { memory.searchQuery = it }, singleLine = true,
                            textStyle = MaterialTheme.typography.titleLarge.copy(color = Color.White),
                            cursorBrush = SolidColor(KD.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    RoundButton(Icons.Filled.Mic, "Голосовой ввод", onClick = startVoice)
                }
                voiceNote?.let { Text(it, color = KD.warning, style = MaterialTheme.typography.bodyMedium) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip("Всё", section == null, { memory.searchSection = null })
                    Chip("Фильмы", section == Section.Movies, { memory.searchSection = Section.Movies })
                    Chip("Сериалы", section == Section.Series, { memory.searchSection = Section.Series })
                }
            }
        }
        if (query.isBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Популярное сейчас", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    Text("Введи название по-русски или по-английски, а чтобы продиктовать, нажми на микрофон справа от строки.", color = KD.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(Modifier.bleed(56.dp), state = memory.list("search:popular"), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 56.dp + LEFT_INSET, end = 56.dp, top = 8.dp, bottom = 8.dp)) {
                    items(popular, key = { it.id }) { title -> PosterCard(title, onClick = { vm.open(Screen.Detail(title.id)) }, page = "search", group = "popular") }
                }
            }
        }
        else if (results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Filled.Search, "Ничего не нашлось", "Проверь написание или попробуй другое название.") }
        items(results, key = { it.id }) { title -> PosterCard(title, onClick = { vm.open(Screen.Detail(title.id)) }, page = "search") }
    }
}
