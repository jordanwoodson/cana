package io.github.samolego.canta.data

import io.github.samolego.canta.data.bloat.BloatListSource
import io.github.samolego.canta.data.bloat.DEFAULT_BLOAT_COMMITS_URL
import io.github.samolego.canta.data.proto.AppSettingsProto
import io.github.samolego.canta.data.proto.ProtoSerializer
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.data.store.StoreMigration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Settings used when nothing has been stored yet. */
private val DEFAULT_SETTINGS = AppSettingsProto(
    autoUpdateBloatList = true,
    confirmBeforeUninstall = true,
    listSourceMigrated = true,
)

/** An empty settings file is damage, not a fresh install: a fresh install has no file. */
val AppSettingsSerializer = ProtoSerializer(AppSettingsProto.serializer(), DEFAULT_SETTINGS, "settings", emptyIsCorrupt = true)

/**
 * Unreadable settings are replaced by defaults that keep the app locked and
 * ask the user to review their settings, rather than silently turning
 * authentication off.
 */
internal val settingsRecoveryDefaults = DEFAULT_SETTINGS.copy(authEnabled = true, settingsRecoveryRequired = true)

/** Moves settings from Cana's former default list sources to the current default, once. */
internal object ListSourceMigration : StoreMigration<AppSettingsProto> {
    override suspend fun shouldMigrate(current: AppSettingsProto) = !current.listSourceMigrated
    override suspend fun migrate(current: AppSettingsProto): AppSettingsProto {
        val url = BloatListSource.migrateLegacyUrl(current.bloatListUrl)
        val migrated = current.copy(listSourceMigrated = true, bloatListUrl = url)
        return if (url == current.bloatListUrl) migrated
        else migrated.copy(bloatCacheUrl = "", bloatEtag = "", bloatLastCheckedMs = 0)
    }
}

fun settingsStore(storage: AppBlobStorage) = DurableStore(
    storage = storage,
    serializer = AppSettingsSerializer,
    corruptionHandler = { settingsRecoveryDefaults },
    migrations = listOf(ListSourceMigration),
)

/**
 * App settings, persisted as one protobuf-encoded [AppSettingsProto]
 * (`app_settings.pb`). The URL flows already resolve empty values to the
 * defaults. Setters throw when the change can't be saved.
 */
class CantaSettings(private val store: DurableStore<AppSettingsProto>) {
    constructor(storage: AppBlobStorage) : this(settingsStore(storage))

    private fun <T> field(read: (AppSettingsProto) -> T): Flow<T> = store.data.map(read)

    private suspend fun update(transform: (AppSettingsProto) -> AppSettingsProto) {
        store.updateData(transform)
    }

    val autoUpdateBloatListFlow = field { it.autoUpdateBloatList }
    val confirmBeforeUninstallFlow = field { it.confirmBeforeUninstall }
    val disableRiskDialogFlow = field { it.disableRiskDialog }
    val latestCommitHashFlow = field { it.latestBloatCommitHash }
    val bloatListUrlFlow = field { BloatListSource.effectiveUrl(it.bloatListUrl) }
    val commitsUrlFlow = field { it.commitsUrl.ifEmpty { DEFAULT_BLOAT_COMMITS_URL } }
    val allowUnsafeUninstallsFlow = field { it.allowUnsafeUninstalls }
    val hideSuccessDialogFlow = field { it.hideSuccessDialog }
    val authEnabledFlow = field { it.authEnabled }
    val bloatUnmeteredOnlyFlow = field { it.bloatUnmeteredOnly }
    val trackerListUrlFlow = field { it.trackerListUrl }
    /** The stored settings were unreadable and have been reset; the user should review them. */
    val recoveryRequired = field { it.settingsRecoveryRequired }

    suspend fun snapshot(): AppSettingsProto = store.data.first()

    suspend fun setAutoUpdateBloatList(autoUpdate: Boolean) = update { it.copy(autoUpdateBloatList = autoUpdate) }
    suspend fun setConfirmBeforeUninstall(needsConfirm: Boolean) = update { it.copy(confirmBeforeUninstall = needsConfirm) }
    suspend fun setDisableRiskDialog(disable: Boolean) = update { it.copy(disableRiskDialog = disable) }
    suspend fun setLatestCommitHash(hash: String) = update { it.copy(latestBloatCommitHash = hash) }
    suspend fun setCommitsUrl(url: String) = update { it.copy(commitsUrl = url) }
    suspend fun setAllowUnsafeUninstalls(allow: Boolean) = update { it.copy(allowUnsafeUninstalls = allow) }
    suspend fun setHideSuccessDialog(hide: Boolean) = update { it.copy(hideSuccessDialog = hide) }
    suspend fun setAuthEnabled(enabled: Boolean) = update { it.copy(authEnabled = enabled) }
    suspend fun setBloatUnmeteredOnly(value: Boolean) = update { it.copy(bloatUnmeteredOnly = value) }
    suspend fun setTrackerListUrl(url: String) = update { it.copy(trackerListUrl = url) }

    /** A new list URL starts without cache metadata, so the new list is downloaded. */
    suspend fun setBloatListUrl(url: String) = update {
        it.copy(bloatListUrl = url.trim(), bloatEtag = "", bloatCacheUrl = "", bloatLastCheckedMs = 0)
    }

    /** Ignored when [url] is no longer the configured list (changed during a download). */
    suspend fun setBloatCacheMetadata(url: String, etag: String, checkedMs: Long) = update {
        if (BloatListSource.effectiveUrl(it.bloatListUrl) != url) it
        else it.copy(bloatCacheUrl = url, bloatEtag = etag, bloatLastCheckedMs = checkedMs)
    }

    suspend fun acknowledgeSettingsRecovery() = update {
        if (it.settingsRecoveryRequired) it.copy(authEnabled = true, settingsRecoveryRequired = false) else it
    }
}
