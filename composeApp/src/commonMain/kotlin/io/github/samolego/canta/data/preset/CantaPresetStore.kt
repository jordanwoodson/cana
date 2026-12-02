package io.github.samolego.canta.data.preset

import io.github.samolego.canta.data.AppBlobStorage
import io.github.samolego.canta.data.proto.CantaPresetProto
import io.github.samolego.canta.data.proto.PresetLockdownProto
import io.github.samolego.canta.data.proto.PresetsListProto
import io.github.samolego.canta.data.proto.ProtoSerializer
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.data.store.StoreMigration
import io.github.samolego.canta.ops.PresetImportReview
import io.github.samolego.canta.util.LogUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

val PresetsSerializer = ProtoSerializer(PresetsListProto.serializer(), PresetsListProto(), "presets")

/** Presets created before UUIDs existed get one, once, keeping every other field. */
private object PresetUuidMigration : StoreMigration<PresetsListProto> {
    override suspend fun shouldMigrate(current: PresetsListProto) = current.presets.any { it.uuid.isEmpty() }
    override suspend fun migrate(current: PresetsListProto) =
        current.copy(presets = current.presets.map { if (it.uuid.isEmpty()) it.copy(uuid = generateUuid()) else it })
}

fun presetsStore(storage: AppBlobStorage) =
    DurableStore(storage, PresetsSerializer, migrations = listOf(PresetUuidMigration))

data class PresetLibraryState(val presets: List<CantaPresetData> = emptyList(), val loaded: Boolean = false, val error: String? = null)
enum class PresetImportResult { SAVED, REVIEW_CHANGED, FAILED }

/**
 * Saved presets, persisted as one protobuf-encoded [PresetsListProto]
 * (`presets.pb`). Every mutation returns whether it was persisted.
 */
class CantaPresetStore(private val store: DurableStore<PresetsListProto>) {
    constructor(storage: AppBlobStorage) : this(presetsStore(storage))

    private companion object {
        const val TAG = "CantaPresetStore"
    }

    val presetsFlow: Flow<List<CantaPresetData>> = store.data.map { list -> list.presets.map { it.toData() } }
    private var observation: StateFlow<PresetLibraryState>? = null
    private val observationLock = Any()

    /** The application owns one collector across navigation and rotation. */
    fun initialize(scope: CoroutineScope): StateFlow<PresetLibraryState> = synchronized(observationLock) {
        observation?.let { return it }
        val state = MutableStateFlow(PresetLibraryState())
        val result = state.asStateFlow()
        observation = result
        scope.launch {
            try {
                presetsFlow.collect { state.value = PresetLibraryState(it, loaded = true) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { state.value = state.value.copy(error = e.message ?: e.toString()) }
        }
        result
    }

    suspend fun savePreset(preset: CantaPresetData): Boolean = write {
        val captured = preset.ensureUuid()
        store.updateData { current ->
            require(current.presets.none { it.uuid == captured.uuid }) { "Preset identity already exists" }
            current.copy(presets = current.presets + captured.toProto())
        }
    }

    /** Compares and saves in one transaction; a changed library always requires renewed review. */
    suspend fun saveReviewedImport(review: PresetImportReview): PresetImportResult {
        var outcome = PresetImportResult.REVIEW_CHANGED
        val saved = write {
            store.updateData { current ->
                val matching = current.presets.filter { it.uuid == review.preset.uuid }
                val unchanged = if (review.previous == null) matching.isEmpty()
                    else matching.size == 1 && matching.single().toData() == review.previous
                if (!unchanged) current
                else {
                    outcome = PresetImportResult.SAVED
                    current.copy(presets = current.presets.filterNot { it.uuid == review.preset.uuid } + review.preset.toProto())
                }
            }
        }
        return if (saved) outcome else PresetImportResult.FAILED
    }

    suspend fun deletePreset(preset: CantaPresetData): Boolean = write {
        store.updateData { current -> current.copy(presets = current.presets.filterNot { it.toData().matches(preset) }) }
    }

    suspend fun updatePreset(oldPreset: CantaPresetData, newPreset: CantaPresetData): Boolean = write {
        store.updateData { current ->
            require(current.presets.any { it.toData().matches(oldPreset) }) { "Preset no longer exists" }
            val updated = newPreset.copy(uuid = oldPreset.uuid).ensureUuid()
            current.copy(presets = current.presets.map { if (it.toData().matches(oldPreset)) updated.toProto() else it })
        }
    }

    suspend fun setPresetApps(preset: CantaPresetData, newApps: Set<String>): Boolean =
        updatePreset(preset, preset.copy(apps = newApps, lockdown = preset.lockdown.filterNot { it.packageName in newApps }))

    fun exportToJson(preset: CantaPresetData): String = PresetJson.encode(preset)
    fun importFromJson(jsonString: String): CantaPresetData? = try { PresetJson.decode(jsonString) }
        catch (e: Exception) { LogUtils.e(TAG, "Failed to import preset", e); null }

    private suspend fun write(operation: suspend () -> Unit): Boolean = try {
        operation(); true
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) { LogUtils.e(TAG, "Failed to write preset", e); false }
}

private fun CantaPresetData.toProto(): CantaPresetProto = CantaPresetProto(
    name = name,
    description = description,
    createdDate = createdDate,
    apps = apps.toList(),
    version = version,
    uuid = uuid,
    lockdown = lockdown.map { entry ->
        PresetLockdownProto(entry.packageName, entry.revokePermissions, entry.restrictBackground,
            entry.denyMetered, entry.blockNetwork)
    },
    profileKind = profileKind,
)

private fun CantaPresetProto.toData(): CantaPresetData = CantaPresetData(
    name = name,
    description = description,
    createdDate = createdDate,
    apps = apps.toSet(),
    version = version.ifEmpty { "1.0" },
    uuid = uuid,
    lockdown = lockdown.map {
        LockdownSettings(it.packageName, it.revokePermissions, it.restrictBackground, it.denyMetered, it.blockNetwork)
    },
    profileKind = profileKind?.takeIf { it.isNotBlank() },
)
