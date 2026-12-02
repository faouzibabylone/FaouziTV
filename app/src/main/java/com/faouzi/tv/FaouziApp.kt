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

    override fun onCreate() {
        super.onCreate()
        instance = this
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
        .respectCacheHeaders(false)
        .build()

    companion object {
        lateinit var instance: FaouziApp
            private set
    }
}
