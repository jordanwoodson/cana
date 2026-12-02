package io.github.samolego.canta.ui

import io.github.samolego.canta.ops.CanaServices
import io.github.samolego.canta.generated.resources.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.samolego.canta.ui.adaptive.FoldSplit
import io.github.samolego.canta.ui.adaptive.LocalPaneLayout
import io.github.samolego.canta.ui.adaptive.LocalPaneRoot
import io.github.samolego.canta.ui.adaptive.rememberPaneLayout
import io.github.samolego.canta.util.optionalTextArgument
import io.github.samolego.canta.extension.addAll
import io.github.samolego.canta.extension.showFor
import io.github.samolego.canta.ui.component.AppList
import io.github.samolego.canta.ui.component.CantaTopBar
import io.github.samolego.canta.ui.component.fab.PresetEditFAB
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.ui.dialog.ShizukuRequirementDialog
import io.github.samolego.canta.ui.dialog.PackageActionDialogs
import io.github.samolego.canta.ui.component.fab.ExpandableFAB
import io.github.samolego.canta.ui.viewmodel.PackageAction
import io.github.samolego.canta.ui.navigation.Screen
import io.github.samolego.canta.ui.screen.LogsPage
import io.github.samolego.canta.ui.screen.PresetsPage
import io.github.samolego.canta.ui.screen.SettingsScreen
import io.github.samolego.canta.ui.screen.WelcomePage
import io.github.samolego.canta.ui.viewmodel.AppListViewModel
import io.github.samolego.canta.ui.viewmodel.PresetsViewModel
import io.github.samolego.canta.ui.viewmodel.SettingsViewModel
import io.github.samolego.canta.ui.viewmodel.SettingsViewModelFactory
import io.github.samolego.canta.util.apps.Filter
import io.github.samolego.canta.util.apps.UserProfile
import io.github.samolego.canta.ui.theme.LocalCanaColors
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import io.github.samolego.canta.util.shizuku.AuthorizationState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first


@Composable
fun CantaApp(
    closeApp: () -> Unit,
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    val settings = remember { CanaServices.getInstance().settings }
    val recoveryRequired by settings.recoveryRequired.collectAsStateWithLifecycle(initialValue = null)
    when (recoveryRequired) {
        null -> return
        true -> { SettingsRecoveryDialog(settings, closeApp); return }
        false -> Unit
    }

    val appListViewModel = viewModel<AppListViewModel>()
    val settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory())
    val presetViewModel = viewModel<PresetsViewModel>()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiMessages = remember { io.github.samolego.canta.ops.CanaServices.getInstance().uiMessages }
    var onboardingDone by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { onboardingDone = CanaServices.getInstance().settings.disableRiskDialogFlow.first() }
    CanaMessageCollector(uiMessages, snackbarHostState)
    PackageActionDialogs(appListViewModel)

    if (onboardingDone == null) return

    val panes = rememberPaneLayout()
    val startRoute = if (onboardingDone == true) Screen.Main.route else Screen.Welcome.route
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: startRoute
    // Held here so the list keeps its tab and scroll position when folding moves it between panes.
    val listState = rememberMainListState()
    // Unfolded, the list marks the app whose details are open beside it.
    val openTarget = backStackEntry?.takeIf { panes.twoPane && it.destination.route == Screen.AppDetail.route }?.appTarget()
    // A page opened from the list replaces the one before it, so Back always returns to the list.
    val openFromList: (String) -> Unit = { route -> navController.navigate(route) { popUpTo(Screen.Main.route) } }
    val presetSaveError = stringResource(Res.string.preset_save_error)
    val mainContent: @Composable () -> Unit = {
        MainContent(
            navigateToPage = openFromList,
            presetEditMode = presetViewModel.editingPreset != null,
            onPresetEditFinish = {
                // Save all the selected apps to the preset
                presetViewModel.editingPreset?.let { preset ->
                    presetViewModel.setPresetApps(
                        preset = preset,
                        newApps = appListViewModel.selectedApps.keys,
                        onSuccess = {
                            appListViewModel.selectedApps.clear()
                            presetViewModel.editingPreset = null
                            openFromList(Screen.Presets.route)
                        },
                        onError = {
                            uiMessages.post(presetSaveError)
                        }
                    )
                }
            },
            enableSelectAll = true,
            appListViewModel = appListViewModel,
            settingsViewModel = settingsViewModel,
            listState = listState,
            twoPane = panes.twoPane,
            openTarget = openTarget,
        )
    }

    CompositionLocalProvider(LocalCanaSnackbar provides snackbarHostState, LocalPaneLayout provides panes) {
    Column(Modifier.fillMaxSize()) {
    io.github.samolego.canta.ui.component.BatchProgressBanner { navController.navigate(Screen.History.route) { launchSingleTop = true } }
    // Folded: one pane, and the list is the first page. Unfolded: the list stays left of the fold
    // and every page it opens shows on the right. Both modes share one back stack, so folding or
    // unfolding keeps whatever was open.
    FoldSplit(panes, showList = currentRoute != Screen.Welcome.route, modifier = Modifier.weight(1f), list = mainContent) {
    NavHost(navController = navController, startDestination = startRoute, modifier = Modifier.fillMaxSize()) {
        // Unfolded, a page opened straight from the list closes instead of going back.
        fun page(route: String, content: @Composable (NavBackStackEntry) -> Unit) = composable(route) { entry ->
            val closes = remember(entry.id) { navController.previousBackStackEntry?.destination?.route == Screen.Main.route }
            CompositionLocalProvider(LocalPaneRoot provides (panes.twoPane && closes)) { content(entry) }
        }
        composable(Screen.Welcome.route) {
            WelcomePage(appListViewModel, closeApp) {
                CanaServices.getInstance().settings.setDisableRiskDialog(true)
                withContext(Dispatchers.Main.immediate) {
                    navController.navigate(Screen.Main.route) {
                        popUpTo(Screen.Welcome.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
        page(Screen.AppDetail.route) { entry ->
            val target = entry.appTarget()!!
            io.github.samolego.canta.ui.screen.AppDetailPage(target, { navController.navigateUp() }) { action ->
                appListViewModel.requestAction(action, listOf(target.packageName), target.userId)
                // Folded, return to the list behind the confirmation. Unfolded, it is already alongside.
                if (!panes.twoPane) navController.popBackStack(Screen.Main.route, inclusive = false)
            }
        }
        page(Screen.Privacy.route) {
            io.github.samolego.canta.ui.screen.PrivacyDashboardPage { navController.navigateUp() }
        }
        page(Screen.Comparison.route) {
            io.github.samolego.canta.ui.screen.ProfileComparisonPage(
                onNavigateBack = { navController.navigateUp() },
                onOpenApp = { pkg, user -> navController.navigate(Screen.AppDetail.path(pkg, user)) },
            )
        }
        composable(Screen.Main.route) {
            if (panes.twoPane) io.github.samolego.canta.ui.screen.ListCompanionPane(
                appListViewModel, AppsType.entries[listState.pager.currentPage])
            else mainContent()
        }
        page(Screen.Filters.route) {
            io.github.samolego.canta.ui.menu.FiltersPage(appListViewModel, AppsType.entries[listState.pager.currentPage]) {
                navController.navigateUp()
            }
        }
        page(Screen.Logs.route) {
            LogsPage(onNavigateBack = { navController.navigateUp() })
        }
        page(Screen.History.route) {
            io.github.samolego.canta.ui.screen.HistoryPage(onNavigateBack = { navController.navigateUp() })
        }
        page(Screen.System.route) {
            io.github.samolego.canta.ui.screen.SystemPage(onNavigateBack = { navController.navigateUp() })
        }
        page(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = { navController.navigateUp() },
                settingsViewModel = settingsViewModel,
                onOpenLogs = { navController.navigate(Screen.Logs.route) },
            )
        }

        page(Screen.Presets.route) {
            PresetsPage(
                presetViewModel = presetViewModel,
                onNavigateBack = { preset ->
                    preset?.let {
                        appListViewModel.selectedApps.clear()
                        // Select apps in appListViewModel according to preset
                        appListViewModel.selectedApps.addAll(it.apps)
                    }

                    navController.navigateUp()
                },
                appListViewModel = appListViewModel,
            )
        }
    }
    }
}
}
}

private fun NavBackStackEntry.appTarget(): io.github.samolego.canta.ops.AppTarget? {
    val packageName = arguments?.getString("packageName") ?: return null
    val userId = arguments?.getString("userId")?.toIntOrNull() ?: return null
    return io.github.samolego.canta.ops.AppTarget(packageName, userId)
}

/** The list's tab and scroll positions, kept above the panes the list can move between. */
@Stable
class MainListState(val pager: PagerState, val lists: List<LazyListState>)

@Composable
private fun rememberMainListState(): MainListState {
    val pager = rememberPagerState(pageCount = { AppsType.entries.size })
    val installed = rememberLazyListState()
    val removed = rememberLazyListState()
    return remember(pager, installed, removed) { MainListState(pager, listOf(installed, removed)) }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun MainContent(
    onPresetEditFinish: () -> Unit,
    navigateToPage: (route: String) -> Unit,
    enableSelectAll: Boolean,
    presetEditMode: Boolean,
    appListViewModel: AppListViewModel,
    settingsViewModel: SettingsViewModel,
    listState: MainListState,
    twoPane: Boolean,
    openTarget: io.github.samolego.canta.ops.AppTarget?,
) {

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val profileLoadFailed = stringResource(Res.string.profiles_load_failed)
    val profileKind = appListViewModel.selectedProfile?.kind
        ?: if (appListViewModel.selectedUserId == 0 && UserProfile.currentUserId == 0) UserProfile.Kind.PERSONAL else UserProfile.Kind.OTHER
    val headerColor = LocalCanaColors.current.profileTint(profileKind)
    val headerContentColor = when (profileKind) {
        UserProfile.Kind.PERSONAL -> MaterialTheme.colorScheme.onPrimaryContainer
        UserProfile.Kind.WORK -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    // Unfolded there is height to spare, and a fixed bar stays level with the page beside it.
    val scrollBehavior = if (twoPane) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.enterAlwaysScrollBehavior()
    val installedCount = appListViewModel.allApps.count { !it.isUninstalled }
    val removedCount = appListViewModel.allApps.count { it.isUninstalled }

    // Selected tab
    var selectedAppsType by remember { mutableStateOf(AppsType.INSTALLED) }

    var showShizukuDialog by rememberSaveable { mutableStateOf(false) }


    val pagerState = listState.pager

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            selectedAppsType = AppsType.entries[page]
        }
    }


    var showProfilesMenu by remember { mutableStateOf(false) }

    LaunchedEffect(appListViewModel) {
        ShizukuPermission.refresh()
        ShizukuPermission.state.collect { authorization ->
            if (authorization == AuthorizationState.GRANTED) appListViewModel.loadUsers()
        }
    }

    val openProfilesMenu = {
        coroutineScope.launch {
            if (appListViewModel.loadUsers()) {
                showProfilesMenu = true
            } else {
                io.github.samolego.canta.ops.CanaServices.getInstance().uiMessages.post(profileLoadFailed)
            }
        }
    }

    if (showShizukuDialog) ShizukuRequirementDialog { proceed ->
        showShizukuDialog = false
        if (proceed) openProfilesMenu()
    }

    Scaffold(
        modifier = Modifier.imePadding().nestedScroll(scrollBehavior.nestedScrollConnection),
        // Unfolded, messages show once, in the pane beside the list.
        snackbarHost = { if (!twoPane) SnackbarHost(LocalCanaSnackbar.current) },
        topBar = {
            CantaTopBar(
                navigateToPage = navigateToPage,
                appListViewModel = appListViewModel,
                selectedAppsType = selectedAppsType,
                showProfilesMenu = showProfilesMenu,
                onProfilesClick = {
                    // Other profiles can only be seen through Shizuku
                    if (ShizukuPermission.isCantaAuthorized()) {
                        openProfilesMenu()
                    } else {
                        showShizukuDialog = true
                    }
                },
                onProfileSelected = { profile ->
                    coroutineScope.launch {
                        appListViewModel.selectUser(profile, context.packageManager, context)
                    }
                },
                onDismissProfilesMenu = { showProfilesMenu = false },
                containerColor = headerColor,
                scrollBehavior = scrollBehavior,
            )

        },
        bottomBar = {
            if (!presetEditMode) io.github.samolego.canta.ui.component.SelectionActionBar(appListViewModel, selectedAppsType)
        },
        floatingActionButton = {
            if (presetEditMode && appListViewModel.selectedApps.isNotEmpty()) PresetEditFAB(onPresetEditFinish = onPresetEditFinish)
        },
        floatingActionButtonPosition = FabPosition.End,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            io.github.samolego.canta.ui.component.OtaBanner()
            val countedTabLabels = listOf(
                pluralStringResource(Res.plurals.tab_installed_count, installedCount, installedCount),
                pluralStringResource(Res.plurals.tab_removed_count, removedCount, removedCount),
            )
            val tabLabelStyle = MaterialTheme.typography.titleSmall
            val tabTextMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val labelWidthDp = maxWidth / AppsType.entries.size - 32.dp
                val labelWidth = with(density) { labelWidthDp.roundToPx() }
                val stackedTabLabels = countedTabLabels.any {
                    tabTextMeasurer.measure(it, tabLabelStyle, softWrap = false).size.width > labelWidth
                }
                PrimaryTabRow(
                    selectedTabIndex = selectedAppsType.ordinal,
                    contentColor = headerContentColor,
                    containerColor = headerColor,
                ) {
                    AppsType.entries.forEach { currentTab ->
                        Tab(
                            selected = selectedAppsType == currentTab,
                            onClick = {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(currentTab.ordinal)
                                }
                                selectedAppsType = currentTab
                            },
                            text = {
                                val count = if (currentTab == AppsType.INSTALLED) installedCount else removedCount
                                val countedLabel = countedTabLabels[currentTab.ordinal]
                                if (stackedTabLabels) Column(
                                    modifier = Modifier.clearAndSetSemantics {
                                        this[SemanticsProperties.Text] = listOf(AnnotatedString(countedLabel))
                                    },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(stringResource(if (currentTab == AppsType.INSTALLED) Res.string.tab_installed else Res.string.tab_removed),
                                        style = tabLabelStyle, textAlign = TextAlign.Center)
                                    Text(java.text.NumberFormat.getIntegerInstance().format(count),
                                        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                                } else Text(countedLabel, style = tabLabelStyle, textAlign = TextAlign.Center)
                            },
                        )
                    }
                }
            }
            io.github.samolego.canta.ui.component.ActiveFilterChips(appListViewModel)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->

                var isRefreshing by remember { mutableStateOf(false) }

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        coroutineScope.launch {
                            isRefreshing = true
                            appListViewModel.loadInstalled(
                                packageManager = context.packageManager,
                                context = context,
                                forceRefresh = true,
                            )
                            isRefreshing = false
                        }
                    },
                ) {
                    AppList(
                        appType = AppsType.entries[page],
                        appListModel = appListViewModel,
                        settingsViewModel = settingsViewModel,
                        enableSelectAll = enableSelectAll,
                        onOpenDetails = { pkg, user -> navigateToPage(Screen.AppDetail.path(pkg, user)) },
                        listState = listState.lists[page],
                        openPackage = openTarget?.takeIf { it.userId == appListViewModel.selectedUserId }?.packageName,
                    )
                }
            }
        }
    }
}

enum class AppsType { INSTALLED, UNINSTALLED }
