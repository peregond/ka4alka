package cc.ka4alka.tv.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import cc.ka4alka.core.Section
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

    fun focused(page: String): String? = focus[page]
    fun setFocused(page: String, card: String) { focus[page] = card }
    fun list(key: String): LazyListState = rows.getOrPut(key) { LazyListState() }
    fun grid(key: String): LazyGridState = grids.getOrPut(key) { LazyGridState() }
}

val LocalPageMemory = staticCompositionLocalOf { PageMemory() }
