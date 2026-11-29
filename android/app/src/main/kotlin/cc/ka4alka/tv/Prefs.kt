package cc.ka4alka.tv

import android.content.Context
import android.os.Environment
import java.io.File

/** Small settings and the saved list; everything else lives in the engine and the library cache. */
class Prefs(private val context: Context) {
    private val store = context.getSharedPreferences("kachalka", Context.MODE_PRIVATE)

    var saved: Set<String>
        get() = store.getStringSet("saved", emptySet()) ?: emptySet()
        set(value) { store.edit().putStringSet("saved", value.toSet()).apply() }

    var folder: String?
        get() = store.getString("folder", null)
        set(value) { store.edit().putString("folder", value).apply() }

    var downloadLimitKbps: Int
        get() = store.getInt("downloadLimit", 0)
        set(value) { store.edit().putInt("downloadLimit", value).apply() }

    var uploadLimitKbps: Int
        get() = store.getInt("uploadLimit", 0)
        set(value) { store.edit().putInt("uploadLimit", value).apply() }

    var autoCheckUpdates: Boolean
        get() = store.getBoolean("autoCheckUpdates", true)
        set(value) { store.edit().putBoolean("autoCheckUpdates", value).apply() }

    var lastUpdateCheck: Long
        get() = store.getLong("lastUpdateCheck", 0)
        set(value) { store.edit().putLong("lastUpdateCheck", value).apply() }

    var computerHost: String?
        get() = store.getString("computerHost", null)
        set(value) { store.edit().putString("computerHost", value).apply() }

    var computerPort: Int
        get() = store.getInt("computerPort", 45834)
        set(value) { store.edit().putInt("computerPort", value).apply() }

    var computerToken: String?
        get() = store.getString("computerToken", null)
        set(value) { store.edit().putString("computerToken", value).apply() }

    /** The "download on your computer" hint: how many times it was shown and whether the user asked not to see it again. */
    var linkTipHidden: Boolean
        get() = store.getBoolean("linkTipHidden", false)
        set(value) { store.edit().putBoolean("linkTipHidden", value).apply() }

    var linkTipShown: Int
        get() = store.getInt("linkTipShown", 0)
        set(value) { store.edit().putInt("linkTipShown", value).apply() }

    /** The favourites marks exchanged with the computer (see FavoriteSync). */
    var favoriteMarks: String?
        get() = store.getString("favoriteMarks", null)
        set(value) { store.edit().putString("favoriteMarks", value).apply() }

    /** What the viewer was in the middle of, newest first: shown on the home page as "Продолжить просмотр". */
    var continueList: List<ContinueEntry>
        get() = (store.getString("continueList", null) ?: "").lineSequence().mapNotNull { ContinueEntry.decode(it) }.toList()
        set(value) { store.edit().putString("continueList", value.joinToString("\n") { it.encode() }).apply() }

    fun position(key: String): Long = store.getLong("pos:$key", 0)
    /** A file watched to the end: kept apart from the position, which is reset so the next viewing starts from the beginning. */
    fun watched(key: String): Boolean = store.getBoolean("seen:$key", false)
    fun markWatched(key: String) { store.edit().putBoolean("seen:$key", true).apply() }
    fun setPosition(key: String, value: Long) { store.edit().putLong("pos:$key", value).apply() }

    /** Folders the user can pick: the app's own space on every volume the device offers (internal storage, USB drives, SD cards). */
    fun folders(): List<Pair<String, File>> {
        val dirs = context.getExternalFilesDirs(Environment.DIRECTORY_MOVIES).filterNotNull()
        return dirs.mapIndexed { index, dir -> (if (index == 0) "Память устройства" else "Накопитель ${index}") to dir }
    }

    /** The folder downloads go to; falls back to the device's own space if a chosen drive was removed. */
    fun downloadDir(): File {
        val chosen = folder?.let { File(it) }?.takeIf { it.isDirectory && it.canWrite() }
        val dir = chosen ?: folders().firstOrNull()?.second ?: File(context.filesDir, "Movies")
        return File(dir, "Ka4alka").apply { mkdirs() }
    }

    fun hasDownloads(context: Context): Boolean = File(context.filesDir, "engine/downloads.json").let { it.exists() && it.length() > 4 }
}

/** A film or episode that was watched part of the way. The title and poster come from the library by [mediaId]. */
data class ContinueEntry(
    val mediaId: String, val downloadId: String, val fileIndex: Int, val title: String,
    val positionMs: Long, val durationMs: Long, val updatedAt: Long,
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    fun encode(): String = listOf(mediaId, downloadId, fileIndex, title.replace('\t', ' ').replace('\n', ' '), positionMs, durationMs, updatedAt).joinToString("\t")

    companion object {
        fun decode(line: String): ContinueEntry? {
            val p = line.split('\t')
            if (p.size != 7) return null
            return ContinueEntry(
                p[0], p[1], p[2].toIntOrNull() ?: return null, p[3],
                p[4].toLongOrNull() ?: return null, p[5].toLongOrNull() ?: return null, p[6].toLongOrNull() ?: return null,
            )
        }
    }
}
