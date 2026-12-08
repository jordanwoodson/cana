package io.github.samolego.canta.ui.component

import io.github.samolego.canta.generated.resources.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.ui.AppsType
import io.github.samolego.canta.ui.menu.*
import io.github.samolego.canta.ui.viewmodel.AppListViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CantaTopBar(
    navigateToPage: (route: String) -> Unit,
    appListViewModel: AppListViewModel,
    selectedAppsType: AppsType,
    containerColor: Color,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    var more by remember { mutableStateOf(false) }
    var filters by remember { mutableStateOf(false) }
    // Unfolded, filters open beside the list so it stays visible while they change.
    val twoPane = io.github.samolego.canta.ui.adaptive.LocalPaneLayout.current.twoPane
    var searchActive by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val searchVisible = searchActive || appListViewModel.searchQuery.isNotEmpty()
    val closeSearch = { searchActive = false; appListViewModel.searchQuery = ""; keyboard?.hide(); Unit }
    BackHandler(searchVisible, closeSearch)
    Column(Modifier.background(containerColor)) {
        TopAppBar(title = { CanaWordmark(style = MaterialTheme.typography.titleMedium) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = containerColor),
            scrollBehavior = scrollBehavior,
            actions = {
                IconClickButton(onClick = { if (searchVisible) closeSearch() else searchActive = true },
                    icon = if (searchVisible) Icons.Default.Clear else Icons.Default.Search,
                    contentDescription = stringResource(if (searchVisible) Res.string.close_search else Res.string.search_action))
                IconClickButton(onClick = { if (twoPane) navigateToPage(io.github.samolego.canta.ui.navigation.Screen.Filters.route) else filters = true }, icon = Icons.Default.FilterAlt, contentDescription = stringResource(Res.string.filters_action))
                Box {
                    IconClickButton(onClick = { more = true }, icon = Icons.Default.MoreVert, contentDescription = stringResource(Res.string.more_options_action))
                    MoreOptionsMenu(more, navigateToPage) { more = false }
                }
            })
        if (searchVisible) {
            val searchLabel = stringResource(Res.string.search_apps)
            TextField(value = appListViewModel.searchQuery, onValueChange = { appListViewModel.searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
                    .focusRequester(focus),
                label = { Text(searchLabel) }, singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                leadingIcon = { IconClickButton(onClick = closeSearch, icon = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back)) },
                trailingIcon = { if (appListViewModel.searchQuery.isNotEmpty()) IconClickButton(onClick = { appListViewModel.searchQuery = "" },
                    icon = Icons.Default.Clear, contentDescription = stringResource(Res.string.clear_search_action)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }))
            LaunchedEffect(searchActive) { if (searchActive) { focus.requestFocus(); keyboard?.show() } }
        }
        FiltersMenu(filters && !twoPane, { filters = false }, appListViewModel, selectedAppsType)
    }
}
