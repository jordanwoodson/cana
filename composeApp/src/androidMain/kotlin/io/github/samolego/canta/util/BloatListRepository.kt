package io.github.samolego.canta.util

import android.content.Context
import android.net.ConnectivityManager
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.data.bloat.BloatListSource
import io.github.samolego.canta.data.proto.AppSettingsProto
import io.github.samolego.canta.generated.resources.Res
import io.github.samolego.canta.generated.resources.bloat_list_missing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** No list has been downloaded for the configured URL, and none could be downloaded now. */
class BloatListUnavailableException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Serializes list refreshes and uses a separate cache for each URL. Cana bundles no list: until the
 * first download there is none, and nothing can be rated or checked against it.
 */
class BloatListRepository(context: Context, private val settings: CantaSettings) {
    private val context = context.applicationContext

    private val guidanceLock = Mutex()
    private var lastSource: Pair<String, Long>? = null
    private var lastGuidance = emptyMap<String, BloatData>()

    /** Runs between reading the cached list and keeping its ratings; tests use it to refresh the list there. */
    @androidx.annotation.VisibleForTesting
    internal var afterGuidanceRead: suspend () -> Unit = {}

    private fun cacheFile(url: String): File {
        val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "uad-$key.json")
    }

    /**
     * A completed refresh invalidates parsed guidance for the next safety check. Without a list this
     * downloads it first, and throws when that fails, so safety checks never run without one.
     */
    suspend fun guidance(configuredUrl: String): Map<String, BloatData> = withContext(Dispatchers.IO) {
        guidanceLock.withLock {
            val url = BloatListSource.effectiveUrl(configuredUrl)
            // Read before the cache: a refresh that lands while this parses moves the generation on, so the
            // next check parses the new list instead of keeping the old ratings under the new generation.
            val source = url to generation.get()
            if (source != lastSource) {
                val json = BloatListCache(cacheFile(url)).load() ?: load()
                afterGuidanceRead()
                lastGuidance = buildMap {
                    for (name in json.keys()) json.optJSONObject(name)?.let { put(name, BloatData.fromJson(it)) }
                }
                lastSource = source
            }
            lastGuidance
        }
    }

    /** The list as cached, without going online; null when there is none yet. */
    suspend fun cached(): JSONObject? = withContext(Dispatchers.IO) {
        val url = BloatListSource.effectiveUrl(settings.snapshot().bloatListUrl)
        BloatListCache(cacheFile(url)).load()
    }

    /**
     * With a list [cached], whether [load] would go online now (the update settings allow it and
     * there is a network) rather than return that list as it is. The apps screen says it is
     * refreshing recommendations only when it is.
     */
    suspend fun refreshDue(forceRefresh: Boolean = false): Boolean {
        val snapshot = settings.snapshot()
        return shouldFetch(snapshot, BloatListSource.effectiveUrl(snapshot.bloatListUrl), forceRefresh)
    }

    private fun shouldFetch(snapshot: AppSettingsProto, url: String, forceRefresh: Boolean): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        if (manager?.activeNetwork == null) return false
        val lastChecked = if (snapshot.bloatCacheUrl == url) snapshot.bloatLastCheckedMs else 0L
        return BloatUpdatePolicy.shouldFetch(
            System.currentTimeMillis(), lastChecked, snapshot.autoUpdateBloatList, forceRefresh,
            snapshot.bloatUnmeteredOnly, manager.isActiveNetworkMetered,
        )
    }

    /**
     * The cached list, refreshed when the update settings allow. Without a list it is always
     * downloaded (only "unmetered networks only" still applies), and [BloatListUnavailableException]
     * is thrown when that is not possible.
     */
    suspend fun load(forceRefresh: Boolean = false): JSONObject = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            val snapshot = settings.snapshot()
            val url = BloatListSource.effectiveUrl(snapshot.bloatListUrl)
            val cache = BloatListCache(cacheFile(url))
            val current = cache.load()
            suspend fun currentOrUnavailable(cause: Throwable? = null): JSONObject =
                current ?: throw BloatListUnavailableException(getString(Res.string.bloat_list_missing), cause)
            if (!shouldFetch(snapshot, url, forceRefresh || current == null)) return@withLock currentOrUnavailable()

            val sameUrl = snapshot.bloatCacheUrl == url
            val now = System.currentTimeMillis()
            val etag = if (sameUrl) snapshot.bloatEtag else ""
            // Also throttle failed attempts; repeatedly opening the app must not retry every time.
            settings.setBloatCacheMetadata(url, etag, now)
            try {
                val updated = cache.refresh(BloatListClient(), url, etag)
                generation.incrementAndGet()
                settings.setBloatCacheMetadata(url, updated.etag, now)
                LogUtils.i("BloatList", "List checked using conditional GET: $url")
                updated.data
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtils.e("BloatList", "Could not update list", e)
                currentOrUnavailable(e)
            }
        }
    }

    /**
     * Keeps [json] (in the UAD format) as the list for the configured URL, as a download that just
     * finished would. Device tests use it so they run without a network.
     */
    @androidx.annotation.VisibleForTesting
    suspend fun replaceCached(json: String) = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            val url = BloatListSource.effectiveUrl(settings.snapshot().bloatListUrl)
            BloatListCache(cacheFile(url)).store(parseBloatList(json))
            generation.incrementAndGet()
            settings.setBloatCacheMetadata(url, "", System.currentTimeMillis())
        }
    }

    companion object {
        private val refreshLock = Mutex()
        private val generation = java.util.concurrent.atomic.AtomicLong()
    }
}
