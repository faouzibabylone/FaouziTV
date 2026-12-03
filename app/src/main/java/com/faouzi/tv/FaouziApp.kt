package com.faouzi.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.faouzi.tv.data.Catalog
import com.faouzi.tv.data.UserStore
import com.faouzi.tv.data.XtreamApi
import com.faouzi.tv.player.LivePlayback

class FaouziApp : Application(), ImageLoaderFactory {

    lateinit var store: UserStore
    lateinit var catalog: Catalog
    lateinit var live: LivePlayback
    val home by lazy { com.faouzi.tv.data.HomeBuilder(catalog, store) }

    /** Tâches de fond qui survivent aux changements d'écran. */
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Dernier Top 10 enregistré (petit fichier), pour que l'accueil l'affiche dès l'ouverture
        try { com.faouzi.tv.data.TopCharts.load(filesDir) } catch (_: Exception) { }
        // Journal de plantage : affiché au lancement suivant pour pouvoir le signaler
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                crashFile.writeText(scrub("FaouziTV ${BuildConfig.VERSION_NAME}\n" + android.util.Log.getStackTraceString(e)))
            } catch (_: Exception) { }
            previous?.uncaughtException(t, e)
        }
        store = UserStore(this)
        catalog = Catalog(this, store)
        catalog.setCredentials(store.credentials)
        live = LivePlayback(this, store, catalog)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(XtreamApi.http)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(250L * 1024 * 1024).build() }
        .crossfade(false)
        .allowRgb565(true)
        .respectCacheHeaders(false)
        .build()

    /** Retire serveur, identifiant et mot de passe (le rapport peut finir sur le GitHub public). */
    fun scrub(text: String): String {
        val c = try { store.credentials } catch (_: Exception) { null }
        return com.faouzi.tv.util.Privacy.scrub(text, c?.server, c?.user, c?.pass)
    }

    val crashFile get() = java.io.File(filesDir, "crash.txt")

    companion object {
        lateinit var instance: FaouziApp
            private set
    }
}
