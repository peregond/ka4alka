package cc.ka4alka.tv.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import cc.ka4alka.core.Library
import cc.ka4alka.core.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import cc.ka4alka.core.Title

/**
 * What the pages remember while the user looks at a title and comes back: how far every list was scrolled, which card had focus,
 * the search words and the chosen genre. Without it each Back would drop the viewer at the top of the page.
 */
class PageMemory {
    private val focus = HashMap<String, String>()
    private val rows = HashMap<String, LazyListState>()
    private val grids = HashMap<String, LazyGridState>()
    val genres = HashMap<Section, String?>()
    var searchQuery by mutableStateOf("")
    var searchSection by mutableStateOf<Section?>(null)
    /** The last search answer, so the page is not empty (and scrolled back to the top) for a moment when the viewer returns to it. */
    var searchResults: List<Title> = emptyList()

    // Lists worked out from the library (home shelves, a genre's titles): kept for as long as the same library is shown.
    private var computedFor: Library? = null
    private val computed = HashMap<String, Any>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> computed(library: Library, key: String): T? = if (computedFor === library) computed[key] as T? else null
    fun store(library: Library, key: String, value: Any) {
        if (computedFor !== library) { computedFor = library; computed.clear() }
        computed[key] = value
    }

    fun focused(page: String): String? = focus[page]
    fun setFocused(page: String, card: String) { focus[page] = card }
    fun list(key: String): LazyListState = rows.getOrPut(key) { LazyListState() }
    fun grid(key: String): LazyGridState = grids.getOrPut(key) { LazyGridState() }
}

val LocalPageMemory = staticCompositionLocalOf { PageMemory() }

/**
 * Works a list out of the library away from the main thread and remembers it: sorting thousands of titles while a page is being built
 * made the first screen and every genre change stutter. Null until it is ready (a page shows its skeleton meanwhile); instant on a repeat.
 */
@Composable
fun <T : Any> rememberOffMain(library: Library, key: String, compute: () -> T): T? {
    val memory = LocalPageMemory.current
    val cached = memory.computed<T>(library, key)
    // The produced value carries the library and key it was made for; one made for an earlier key is never shown for the current one.
    val produced = produceState<Triple<Library, String, T>?>(null, library, key) {
        if (cached == null) {
            val result = withContext(Dispatchers.Default) { compute() }
            memory.store(library, key, result)
            value = Triple(library, key, result)
        }
    }.value
    return cached ?: produced?.takeIf { it.first === library && it.second == key }?.third
}
