package io.github.samolego.canta.ops

import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import io.github.samolego.canta.CanaPackage
import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import io.github.samolego.canta.extension.getAllPackagesInfo
import io.github.samolego.canta.util.BloatData
import io.github.samolego.canta.util.BloatListRepository
import io.github.samolego.canta.util.apps.AppInfo
import kotlinx.coroutines.*
import org.json.JSONObject

data class InventoryState(
    val apps: List<AppInfo> = emptyList(),
    val loading: Boolean = false,
    val loadingMetadata: Boolean = false,
    val usageAvailable: Boolean = false,
    val stale: Boolean = true,
    val error: String? = null,
    val loaded: Boolean = false,
)

/** A single inventory per profile. UI filters and selections never alter these snapshots. */
class InventoryRepository(
    context: Context,
    private val scope: CoroutineScope,
    private val bloatList: BloatListRepository,
    private val metadataLoader: (suspend (Context, Boolean) -> JSONObject)? = null,
) {
    private val context = context.applicationContext
    private val states = mutableStateMapOf<Int, InventoryState>()
    private val generations = mutableMapOf<Int, Long>()
    private val invalidations = mutableMapOf<Int, Job>()
    fun state(userId: Int): InventoryState = states[userId] ?: InventoryState()

    /** Fresh package state for previews, without waiting on recommendation downloads. */
    suspend fun snapshot(userId: Int): InventoryState {
        refresh(userId, refreshMetadata = false)
        return withContext(Dispatchers.Main.immediate) { state(userId) }
    }

    /** Marks inventories stale; with [refresh] a reload follows shortly (a full package scan). */
    fun invalidate(userId: Int? = null, refresh: Boolean = true) {
        scope.launch {
            val users = userId?.let(::listOf) ?: states.keys.toList()
            users.forEach { user ->
                val old = state(user)
                states[user] = old.copy(stale = true)
                if (old.loaded && refresh) {
                    invalidations[user]?.cancel()
                    invalidations[user] = launch { delay(150); refresh(user, refreshMetadata = false) }
                }
            }
        }
    }

    suspend fun refresh(userId: Int, forceMetadata: Boolean = false, refreshMetadata: Boolean = true) = withContext(Dispatchers.Main.immediate) {
        val generation = (generations[userId] ?: 0) + 1
        generations[userId] = generation
        states[userId] = state(userId).copy(loading = true, error = null, stale = true)
        fun publish(update: (InventoryState) -> InventoryState) {
            if (generations[userId] == generation) states[userId] = update(state(userId))
        }
        try {
            val (apps, usageAvailable) = withContext(Dispatchers.IO) {
                val packages = context.packageManager.getAllPackagesInfo(userId)
                val usage = runCatching { UsageRepository(context).lastUsed(userId) }.getOrNull()
                packages.map { app -> app.copy(
                    lastUsed = if (usage == null || app.isUninstalled) null else usage[app.packageName] ?: 0L) } to (usage != null)
            }
            // Until the first download there is no list. Installed apps are not shown unrated, but removed
            // apps are, so they can be restored without a download.
            val cached = withContext(Dispatchers.IO) { bloatList.cached()?.let { parseMetadata(it) } }
            if (cached != null) {
                // With a list on disk, only a download can change the ratings. When none is due (checked
                // recently, updates off, offline) the cached list is final: no "Refreshing" banner that
                // pushes the list down and back up on every start, and no second read of the list.
                val fetch = refreshMetadata && (metadataLoader != null ||
                    withContext(Dispatchers.IO) { bloatList.refreshDue(forceMetadata) })
                val decorated = withContext(Dispatchers.IO) { apps.map { it.copy(bloatData = cached[it.packageName]) } }
                publish { it.copy(apps = decorated, loading = false, loadingMetadata = fetch, loaded = true,
                    stale = fetch, usageAvailable = usageAvailable) }
                if (!fetch) return@withContext
            }
            val metadata = try {
                withContext(Dispatchers.IO) {
                    parseMetadata(metadataLoader?.invoke(context, forceMetadata) ?: bloatList.load(forceMetadata))
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (cached == null) publish { it.copy(apps = apps.filter { app -> app.isUninstalled }, loaded = true,
                    usageAvailable = usageAvailable) }
                throw e
            }
            val currentApps = if (cached != null) state(userId).apps else apps
            val decorated = withContext(Dispatchers.IO) {
                currentApps.map { it.copy(bloatData = metadata[it.packageName]) }
            }
            publish { it.copy(apps = decorated, loaded = true, stale = false, usageAvailable = usageAvailable) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            io.github.samolego.canta.util.LogUtils.e("Inventory", "Could not load apps for user $userId", e)
            publish { it.copy(error = (e.cause ?: e).message ?: e.toString()) }
        }
        finally { publish { it.copy(loading = false, loadingMetadata = false) } }
    }

    private suspend fun parseMetadata(json: JSONObject): Map<String, BloatData> = buildMap {
        for (key in json.keys()) json.optJSONObject(key)?.let { put(key, BloatData.fromJson(it)) }
        put(CanaPackage.name, BloatData(null,
            io.github.samolego.canta.util.optionalTextArgument(getString(Res.string.canta_description),
                "the Universal Android Debloater Next Generation contributors (https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation)"), null))
    }
}
