package io.github.samolego.canta.ui.viewmodel

import org.jetbrains.compose.resources.StringResource
import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import android.content.Context
import android.content.pm.PackageManager
import android.icu.text.Collator
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import io.github.samolego.canta.util.optionalTextArgument
import io.github.samolego.canta.extension.getAllPackagesInfo
import io.github.samolego.canta.extension.mutableStateSetOf
import io.github.samolego.canta.CANTA_PACKAGE_NAME
import io.github.samolego.canta.ops.CanaServices
import io.github.samolego.canta.ops.BatchResult
import io.github.samolego.canta.ops.OperationResult
import io.github.samolego.canta.ops.UpdateImpact
import io.github.samolego.canta.util.BloatData
import io.github.samolego.canta.util.BloatListRepository
import io.github.samolego.canta.util.LogUtils
import io.github.samolego.canta.util.apps.AppInfo
import io.github.samolego.canta.util.apps.Filter
import io.github.samolego.canta.util.apps.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import io.github.samolego.canta.ops.BatchItem
import io.github.samolego.canta.ops.ActionChoices
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

class AppListViewModel(
    private val bloatListLoader: (suspend (Context, Boolean) -> JSONObject)? = null,
) : ViewModel() {
    private val packageOps get() = CanaServices.getInstance().packageOps
    var isOperating by mutableStateOf(false)
        private set
    var pendingAction by mutableStateOf<PackageActionRequest?>(null)

    init { viewModelScope.launch {
        CanaServices.getInstance().batches.active.collect { isOperating = it != null }
    } }

    val leftoverUpdates by derivedStateOf { apps.filter { it.isUninstalled && it.isUpdatedSystemApp } }

    fun requestAction(action: PackageAction, packages: List<String> = selectedApps.keys.toList(), userId: Int = selectedUserId) {
        if (isOperating) return
        val selected = inventory.state(userId).apps.filter { it.packageName in packages &&
            it.isUninstalled == (action in setOf(PackageAction.REINSTALL, PackageAction.REMOVE_UPDATES)) }
        if (packages.isNotEmpty()) pendingAction = PackageActionRequest(action, userId, selected, packages.distinct())
    }

    suspend fun inspectUpdates(request: PackageActionRequest): List<UpdateImpact> =
        if (request.action == PackageAction.REMOVE_UPDATES)
            request.apps.filter { it.isUpdatedSystemApp }.map { packageOps.inspectUpdates(it.packageName, request.userId) }
        else emptyList()

    suspend fun inspectSafety(request: PackageActionRequest) =
        CanaServices.getInstance().safety.inspect(request.apps.map { it.packageName }, request.userId,
            removing = request.action in setOf(PackageAction.UNINSTALL, PackageAction.UNINSTALL_KEEP_DATA))

    suspend fun processRequest(
        context: Context,
        request: PackageActionRequest,
        included: Set<String>,
        resetToFactory: Boolean,
        approvedDowngrades: Map<String, Set<Int>>,
        approvedWarnings: Map<String, Set<String>> = emptyMap(),
    ): BatchResult {
        val appContext = context.applicationContext
        val targets = request.requestedPackages.toList()
        val eligible = request.apps.map { it.packageName }.toSet()
        val checked = included.toSet()
        val downgrades = approvedDowngrades.mapValues { it.value.toSet() }
        val warnings = approvedWarnings.mapValues { it.value.toSet() }
        return CanaServices.getInstance().batches.run(getString(request.action.label),
            targets.map { BatchItem(it, it, request.userId, request.action.name.lowercase()) }) { item, batchId ->
            val pkg = item.packageName
            if (pkg !in checked || pkg !in eligible) OperationResult(true,
                "$pkg: ${getString(Res.string.operation_skipped)}", skipped = true)
            else when (request.action) {
                PackageAction.REINSTALL -> packageOps.reinstall(pkg, item.userId, batchId)
                PackageAction.UNINSTALL -> packageOps.uninstall(pkg, item.userId, resetToFactory,
                    batchId, downgrades[pkg].orEmpty(), warnings[pkg].orEmpty())
                PackageAction.REMOVE_UPDATES -> packageOps.removeUpdates(pkg, item.userId, downgrades[pkg].orEmpty(), batchId)
                PackageAction.UNINSTALL_KEEP_DATA -> packageOps.uninstall(pkg, item.userId,
                    batchId = batchId, approvedWarnings = warnings[pkg].orEmpty(), keepData = true)
                PackageAction.DISABLE, PackageAction.ENABLE -> packageOps.setEnabled(pkg, item.userId,
                    request.action == PackageAction.ENABLE, warnings[pkg].orEmpty(), batchId)
                PackageAction.SUSPEND, PackageAction.UNSUSPEND -> packageOps.setSuspended(pkg, item.userId,
                    request.action == PackageAction.SUSPEND, warnings[pkg].orEmpty(), batchId)
            }.also { if (it.success && !it.skipped && item.userId == selectedUserId) selectedApps.remove(pkg) }
        }
    }

    suspend fun undoBatch(context: Context, batchId: String): BatchResult {
        val services = CanaServices.getInstance()
        val records = services.history.records.first().filter { it.batchId == batchId && it.changed }.asReversed()
        return services.undo.undo(records)
    }

    val defaultAction: PackageAction get() {
        val selected = apps.filter { it.packageName in selectedApps }
        return ActionChoices.forSelection(selected, selected.isNotEmpty() && selected.all { it.isUninstalled }).primary
    }

    companion object { private const val TAG = "AppListViewModel" }
    private var customInventory: io.github.samolego.canta.ops.InventoryRepository? = null
    private val inventory get() = customInventory ?: CanaServices.getInstance().inventory
    private val inventoryState get() = inventory.state(selectedUserId)
    val allApps: List<AppInfo> get() = inventoryState.apps
    private val apps: List<AppInfo> get() = allApps
    private var selectedUser by mutableStateOf<UserProfile?>(null)

    private val profileDirectory get() = CanaServices.getInstance().profiles

    /** The shared directory is authoritative for every screen. */
    val users: List<UserProfile> get() = profileDirectory.profiles.value

    val selectedUserId: Int
        get() = selectedUser?.id ?: UserProfile.currentUserId

    /** The selected profile, including the initial current-user directory entry. */
    val selectedProfile: UserProfile?
        get() = selectedUser ?: profileDirectory.find(selectedUserId)

    val loadError: String? get() = inventoryState.error

    var selectedApps = mutableStateSetOf<String>()

    var searchQuery by mutableStateOf("")
    var onlySystem by mutableStateOf(true)
    val scope: io.github.samolego.canta.util.apps.AppScope
        get() = io.github.samolego.canta.util.apps.AppScope.from(onlySystem, activeFilterIds)
    fun setScope(value: io.github.samolego.canta.util.apps.AppScope) {
        val mapped = value.applyTo(activeFilterIds)
        onlySystem = mapped.onlySystem
        activeFilterIds = mapped.filterIds
    }
    val isLoading: Boolean get() = inventoryState.loading
    val isLoadingBadges: Boolean get() = inventoryState.loadingMetadata

    var activeFilterIds by mutableStateOf<Set<String>>(emptySet())
    var collectionPackages by mutableStateOf<Set<String>>(emptySet())
    private var appliedViewUserId: Int? = null
    var selectedFilter: Filter
        get() = activeFilterIds.lastOrNull()?.let(Filter::fromId) ?: Filter.any
        set(value) { activeFilterIds = if (value == Filter.any) emptySet() else setOf(value.id) }
    fun toggleFilter(filter: Filter) {
        if (filter == Filter.user) {
            setScope(if (scope == io.github.samolego.canta.util.apps.AppScope.USER)
                io.github.samolego.canta.util.apps.AppScope.ALL else io.github.samolego.canta.util.apps.AppScope.USER)
            return
        }
        activeFilterIds = if (filter.id in activeFilterIds) activeFilterIds - filter.id else
            activeFilterIds.filterNot { Filter.fromId(it)?.group == filter.group }.toSet() + filter.id
    }
    fun clearFilters() {
        activeFilterIds = emptySet(); collectionPackages = emptySet(); onlySystem = false; searchQuery = ""
        appliedViewUserId = null
    }
    fun applySavedView(view: io.github.samolego.canta.data.SavedView) {
        require(view.appliesTo(selectedUserId))
        appliedViewUserId = view.userId
        searchQuery = view.query
        activeFilterIds = view.filterIds.filter { id ->
            Filter.fromId(id)?.let { it != Filter.unused || usageAvailable } == true
        }.toSet()
        setScope(io.github.samolego.canta.util.apps.AppScope.from(view.onlySystem, activeFilterIds))
        collectionPackages = view.packages
        sortOrder = AppSort.entries.find { it.name == view.sort && (it != AppSort.LAST_USED || usageAvailable) } ?: AppSort.NAME
    }
    var sortOrder by mutableStateOf(AppSort.NAME)
    val usageAvailable: Boolean get() = inventoryState.usageAvailable

    val selectedAppsSorted by derivedStateOf {
        apps.filter { selectedApps.contains(it.packageName) }.sortedWith(nameComparator)
    }

    private val nameComparator = compareBy(Collator.getInstance(Locale.getDefault()), AppInfo::name)
    private val sortedList by derivedStateOf {
        val comparator = when (sortOrder) {
            AppSort.NAME -> nameComparator
            AppSort.SIZE -> compareByDescending<AppInfo> { it.apkSizeBytes }.then(nameComparator)
            AppSort.LAST_USED -> compareByDescending<AppInfo> { it.lastUsed ?: Long.MIN_VALUE }.then(nameComparator)
            AppSort.TRACKERS -> compareByDescending<AppInfo> { CanaServices.getInstance().trackerScans.count(it) ?: -1 }.then(nameComparator)
        }
        apps.filter { app -> activeFilterIds.mapNotNull(Filter::fromId).all { it.shouldShow(app) } &&
            (collectionPackages.isEmpty() || app.packageName in collectionPackages) }.sortedWith(comparator)
    }

    val appList by derivedStateOf {
        sortedList
                .filter {
                    it.name.contains(searchQuery, true) ||
                            it.packageName.contains(searchQuery, true)
                }
                // Keep entries whose Android metadata could not identify their app type visible.
                .filter { it.isSystemApp || !it.appTypeKnown || !onlySystem }
    }

    /**
     * How many apps each removal level would list on the installed or removed tab if it were the
     * chosen level. Search, scope and the other filters still apply, so a count matches the list
     * the level opens.
     */
    fun removalLevelCounts(removed: Boolean): Map<io.github.samolego.canta.util.RemovalRecommendation, Int> {
        val others = activeFilterIds.mapNotNull(Filter::fromId)
            .filter { it.group != io.github.samolego.canta.util.apps.FilterGroup.RISK }
        return apps.asSequence().filter { app ->
            app.isUninstalled == removed && others.all { it.shouldShow(app) } &&
                (collectionPackages.isEmpty() || app.packageName in collectionPackages) &&
                (app.name.contains(searchQuery, true) || app.packageName.contains(searchQuery, true)) &&
                (app.isSystemApp || !app.appTypeKnown || !onlySystem)
        }.mapNotNull { it.removalInfo }.groupingBy { it }.eachCount()
    }

    val needsReload: Boolean get() = inventoryState.stale

    /** Lists the users / profiles on the device through Shizuku. */
    suspend fun loadUsers(): Boolean = profileDirectory.refresh()

    /** Switches to managing apps of [user]. */
    suspend fun selectUser(user: UserProfile, packageManager: PackageManager, context: Context) {
        val changed = user.id != selectedUserId
        selectedUser = user
        if (changed) {
            LogUtils.i(TAG, "Switching to user ${user.id} (${user.kind})")
            selectedApps.clear()
            if (appliedViewUserId != null && appliedViewUserId != user.id) {
                clearFilters()
                sortOrder = AppSort.NAME
            }
            loadInstalled(packageManager, context)
        }
    }

    suspend fun loadInstalled(
        packageManager: PackageManager,
        context: Context,
        forceRefresh: Boolean = false,
    ) {
        if (bloatListLoader != null && customInventory == null) {
            customInventory = io.github.samolego.canta.ops.InventoryRepository(context.applicationContext, viewModelScope,
                CanaServices.getInstance().bloatList, bloatListLoader)
        }
        val user = selectedUserId
        inventory.refresh(user, forceRefresh)
        if (user == selectedUserId && !usageAvailable) {
            if (sortOrder == AppSort.LAST_USED) sortOrder = AppSort.NAME
            activeFilterIds -= Filter.unused.id
        }
    }



}

enum class AppSort(val title: StringResource) { NAME(Res.string.sort_name), SIZE(Res.string.sort_size), LAST_USED(Res.string.sort_last_used), TRACKERS(Res.string.sort_trackers) }

enum class PackageAction(val label: StringResource) {
    UNINSTALL(Res.string.uninstall), REINSTALL(Res.string.reinstall), REMOVE_UPDATES(Res.string.remove_updates),
    DISABLE(Res.string.disable_app), ENABLE(Res.string.enable_app), SUSPEND(Res.string.suspend_app),
    UNSUSPEND(Res.string.unsuspend_app), UNINSTALL_KEEP_DATA(Res.string.uninstall_keep_data),
}

data class PackageActionRequest(
    val action: PackageAction,
    val userId: Int,
    val apps: List<AppInfo>,
    val requestedPackages: List<String> = apps.map { it.packageName },
)
