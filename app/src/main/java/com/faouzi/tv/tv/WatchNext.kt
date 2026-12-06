package com.faouzi.tv.tv

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.UserStore

/**
 * « Continuer à regarder » affiché sur l'écran d'accueil de Google TV / Android TV (rangée « À suivre »),
 * sans ouvrir l'appli. Rien sur Fire TV (pas de rangée de ce type). Appel bloquant : hors du fil principal.
 */
object WatchNext {
    private const val MAX = 10
    const val SCHEME = "faouzitv"

    fun supported(ctx: Context) = Build.VERSION.SDK_INT >= 26 &&
        !Build.MANUFACTURER.equals("Amazon", ignoreCase = true) &&
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    /** Lien ouvert par la rangée de la TV : faouzitv://continue/movie:123 */
    fun linkFor(key: String): Uri = Uri.parse("$SCHEME://continue/" + Uri.encode(key))
    fun keyOf(uri: Uri?): String? =
        uri?.takeIf { it.scheme == SCHEME && it.host == "continue" }?.lastPathSegment?.takeIf { it.contains(':') }

    fun sync(ctx: Context, store: UserStore) {
        if (!supported(ctx)) return
        try {
            val wanted = (store.continueWatching(ContentType.MOVIE) + store.continueWatching(ContentType.SERIES))
                .sortedByDescending { it.updatedAt }.take(MAX)
            val cr = ctx.contentResolver
            // Lignes déjà publiées par l'appli : clé → (id, encore visible ?)
            val existing = HashMap<String, Pair<Long, Boolean>>()
            cr.query(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                arrayOf(TvContractCompat.WatchNextPrograms._ID, TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
                    TvContractCompat.WatchNextPrograms.COLUMN_BROWSABLE),
                null, null, null,
            )?.use { c -> while (c.moveToNext()) existing[c.getString(1) ?: ""] = c.getLong(0) to (c.getInt(2) != 0) }
            for ((key, row) in existing) if (wanted.none { it.key == key }) cr.delete(TvContractCompat.buildWatchNextProgramUri(row.first), null, null)
            for (p in wanted) {
                val row = existing[p.key]
                if (row != null && !row.second) continue // retiré par toi depuis l'écran d'accueil : on ne le remet pas
                val series = p.key.startsWith("${ContentType.SERIES.key}:")
                val b = WatchNextProgram.Builder()
                    .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                    .setType(if (series) TvContractCompat.PreviewPrograms.TYPE_TV_EPISODE else TvContractCompat.PreviewPrograms.TYPE_MOVIE)
                    .setLastEngagementTimeUtcMillis(p.updatedAt)
                    .setInternalProviderId(p.key)
                    .setIntentUri(linkFor(p.key))
                b.setTitle(p.title)
                if (series && p.season > 0) b.setEpisodeTitle("S${p.season}É${p.episodeNum}")
                if (p.duration > 0) { b.setDurationMillis(p.duration.toInt()); b.setLastPlaybackPositionMillis(p.position.toInt()) }
                p.image?.takeIf { it.startsWith("http") }?.let {
                    b.setPosterArtUri(Uri.parse(it)); b.setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3)
                }
                val values = b.build().toContentValues()
                if (row != null) cr.update(TvContractCompat.buildWatchNextProgramUri(row.first), values, null, null)
                else cr.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, values)
            }
        } catch (e: Exception) {
            android.util.Log.w("FaouziTV", "Watch Next", e)
        }
    }
}
