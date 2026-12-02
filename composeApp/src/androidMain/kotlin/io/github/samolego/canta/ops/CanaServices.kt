package io.github.samolego.canta.ops

import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import android.content.Context
import android.content.pm.PackageManager
import io.github.samolego.canta.data.HistoryStore
import io.github.samolego.canta.data.FileHistoryArchive
import io.github.samolego.canta.data.PrivacyStore
import io.github.samolego.canta.data.ManagementStore
import io.github.samolego.canta.util.LogUtils
import io.github.samolego.canta.util.BloatListRepository
import io.github.samolego.canta.util.TrackerRepository
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import rikka.shizuku.Shizuku
import io.github.samolego.canta.data.AppSettingsSerializer
import io.github.samolego.canta.data.BatchSerializer
import io.github.samolego.canta.data.BatchStore
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.data.FileAppStorage
import io.github.samolego.canta.data.HistorySerializer
import io.github.samolego.canta.data.ManagementSerializer
import io.github.samolego.canta.data.PrivacySerializer
import io.github.samolego.canta.data.SavedViewStore
import io.github.samolego.canta.data.SavedViewsSerializer
import io.github.samolego.canta.data.preset.CantaPresetStore
import io.github.samolego.canta.data.preset.presetsStore
import io.github.samolego.canta.data.settingsStore
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.data.store.StoreSerializer
import java.io.File

/**
 * Cana's process-wide services. Data stays in the files the Jetpack
 * DataStore-based releases wrote (`files/datastore/`), so updating keeps it.
 */
class CanaServices private constructor(context: Context) {
    private val appContext = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private fun storage(name: String) = FileAppStorage(File(File(appContext.filesDir, "datastore"), name))
    private fun <T> store(name: String, serializer: StoreSerializer<T>) = DurableStore(storage(name), serializer)

    // One store per file, as DataStore required. The device tests seed and restore these.
    val presetData = presetsStore(storage("presets.pb"))
    val batchData = store("operation_batches.pb", BatchSerializer)
    val historyData = store("operation_history.pb", HistorySerializer)
    val privacyData = store("privacy_desired.pb", PrivacySerializer)
    val managementData = store("management.pb", ManagementSerializer)

    val settings = CantaSettings(settingsStore(storage("app_settings.pb")))
    val presetStore = CantaPresetStore(presetData)
    val uiMessages = UiMessages()
    val batchStore = BatchStore(batchData)
    val profiles = ProfileDirectory()
    val bloatList = BloatListRepository(appContext, settings)
    val inventory = InventoryRepository(appContext, scope, bloatList)
    val shell = ShellRunner(appContext)
    val safety = SafetyInspector(appContext, shell, settings)
    // A full package scan per item would compete with the batch itself; scan once at the end.
    val batches = BatchCoordinator(batchStore, scope, {
        BatchMessages(
            getString(Res.string.batch_stopped_item),
            getString(Res.string.batch_operation_failed),
            getString(Res.string.batch_storage_failed),
        )
    }, onAttemptFinished = { inventory.invalidate(refresh = false) },
        onBatchFinished = { inventory.invalidate() })
    val savedViews = SavedViewStore(store("saved_views.preferences_pb", SavedViewsSerializer))
    private val installationId = OperationalIdentity.current(appContext)
    val history = HistoryStore(historyData,
        FileHistoryArchive(File(appContext.noBackupFilesDir, "history-archive")), installationId = installationId)
    val packageOps = PackageOps(appContext, history, safety, shell)
    val selfGrants = SelfGrants(appContext, shell, history)
    val trackers: TrackerRepository = TrackerRepository(appContext, settings, onSourceChanged = {
        scope.launch { trackerScans.invalidate() }
    })
    val components = ComponentRepository(trackers)
    val trackerScans = TrackerScanRepository(appContext, scope, trackers::load)
    val desiredPrivacy = PrivacyStore(privacyData)
    val journal = OperationJournal(appContext, history)
    val privacy = PrivacyOps(appContext, shell, history, desiredPrivacy, safety, journal)
    val presets = PresetOps(packageOps, privacy, history, batches)
    val system = SystemOps(appContext, shell, history, journal)
    val undo = UndoCoordinator(history, packageOps, privacy, system, batches)
    val management = ManagementStore(managementData)
    val ota = OtaRepository(appContext, management, history)

    init {
        scope.launch { if (ShizukuPermission.isCantaAuthorized()) profiles.refresh() }
        io.github.samolego.canta.util.PackageInstallerResult.onLateCompletion = { ensureGrants() }
        scope.launch {
            try { history.bindInstallation(installationId) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { LogUtils.e("CanaServices", "Could not validate operation history installation", e) }
            try { privacy.initialize() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { LogUtils.e("CanaServices", "Could not validate saved privacy installation", e) }
        }
        Shizuku.addBinderDeadListener { scope.launch {
            try { privacy.markDisconnected() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { LogUtils.e("CanaServices", "Could not update disconnected privacy state", e) }
        } }
        scope.launch {
            var observed: Set<String>? = null
            combine(history.state, batchStore.state) { history, batches -> history to batches }
                .collect { (state, batches) ->
                    if (state.unavailable) return@collect
                    val records = state.records
                    val completed = records.filter { it.completed }.map { it.id }.toSet()
                    if (observed != null && (completed - observed!!).isNotEmpty()) inventory.invalidate(refresh = this@CanaServices.batches.active.value == null)
                    try { if (batches.batches.any { batch -> batch.items.any { it.status == "pending" } }) batchStore.reconcilePending(records) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { LogUtils.e("CanaServices", "Could not update pending batch outcomes", e) }
                    observed = completed
                }
        }
        Shizuku.addBinderReceivedListenerSticky {
            ensureGrants()
            scope.launch { if (ShizukuPermission.isCantaAuthorized()) profiles.refresh() }
        }
        Shizuku.addRequestPermissionResultListener { _, result ->
            if (result == PackageManager.PERMISSION_GRANTED) {
                ensureGrants()
                scope.launch { profiles.refresh() }
            }
        }
    }

    private fun ensureGrants() {
        ReconcileJobService.schedule(appContext)
    }

    suspend fun reconcileInterruptedJournals() {
        val privacyActions = PrivacyAction.entries.map { it.key }.toSet() + setOf("network_reapply", "metered_reapply",
            "network_forget", "metered_forget", "network_desired_restore", "metered_desired_restore")
        val actions = privacyActions + setOf("system", "self_grant_secure_settings", "self_grant_usage_stats")
        journal.reconcileInterrupted(actions::contains) { record ->
            when (record.action) {
                "system" -> system.snapshot(SystemControl.valueOf(SnapshotState.read(record.previousState).getString("control")))
                "self_grant_secure_settings", "self_grant_usage_stats" -> selfGrants.snapshot(record.action)
                else -> privacy.interruptedSnapshot(record)
            }
        }
    }

    suspend fun reconcileNow() {
        try { ota.check() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { LogUtils.e("CanaServices", "Could not check system update changes", e) }
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                reconcileInterruptedJournals()
                selfGrants.grantMissing()
                packageOps.reconcilePending()
                privacy.reapplyDesired()
            } else privacy.markDisconnected()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { LogUtils.e("CanaServices", "Could not reconcile grants and desired state", e) }
    }

    fun onSystemEvent() { ensureGrants() }

    companion object {
        @Volatile private var instance: CanaServices? = null
        fun initialize(context: Context) {
            synchronized(this) { if (instance == null) instance = CanaServices(context.applicationContext) }
        }
        fun getInstance(): CanaServices = checkNotNull(instance) { "CanaServices not initialized" }
    }
}
