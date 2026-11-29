package cc.ka4alka.tv

import android.app.Application
import android.content.Context
import android.util.Log
import cc.ka4alka.core.BackdropClient
import cc.ka4alka.core.JavaHttp
import cc.ka4alka.core.TorrentEngine
import cc.ka4alka.core.Updater
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

/** Process-wide services. Everything heavy is created on first use. */
class KachalkaApp : Application(), ImageLoaderFactory {
    val http by lazy { JavaHttp("Kachalka-TV/${BuildConfig.VERSION_NAME}") }
    val prefs by lazy { Prefs(this) }
    val repository by lazy { CatalogRepository(this, http) }
    val backdrops by lazy { BackdropClient(http) }
    val engine: TorrentEngine by lazy { TorrentEngine(File(filesDir, "engine")) }
    val updater by lazy { Updater(http, publicKey(), BuildConfig.VERSION_CODE.toLong()) }
    private val startup = Executors.newSingleThreadExecutor()
    @Volatile private var engineStarted = false

    /** Starts the torrent engine once; saved downloads resume with it. Safe to call from anywhere. */
    @Synchronized
    fun ensureEngine() {
        if (engineStarted) return
        // The outcome goes to the log: a release build that shrinks code can be checked for a working engine from the outside.
        try {
            engine.start()
        } catch (e: Throwable) {
            Log.e("Kachalka", "engine failed to start", e)
            throw e
        }
        engine.setLimits(prefs.downloadLimitKbps, prefs.uploadLimitKbps)
        engineStarted = true
        Log.i("Kachalka", "engine started")
        DownloadService.sync(this)
    }

    /** Posters stay on disk between runs and a few dozen stay in memory, so the shelves fill at once and images fade in instead of popping. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.2).build() }
        .diskCache { DiskCache.Builder().directory(File(cacheDir, "images")).maxSizeBytes(256L * 1024 * 1024).build() }
        .respectCacheHeaders(false)
        .crossfade(220)
        .build()

    override fun onCreate() {
        super.onCreate()
        // The library starts loading before the first screen exists: a saved copy is on screen as soon as the window is.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { repository.load() } }
        // Resume the queue in the background so a restart does not leave downloads idle.
        startup.execute { if (prefs.hasDownloads(this)) runCatching { ensureEngine() } }
    }

    private fun publicKey(): String =
        resources.openRawResource(R.raw.update_public).bufferedReader().use { it.readText() }

    companion object {
        fun of(context: Context): KachalkaApp = context.applicationContext as KachalkaApp
    }
}
