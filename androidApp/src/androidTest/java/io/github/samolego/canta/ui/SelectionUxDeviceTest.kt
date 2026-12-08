package io.github.samolego.canta.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import io.github.samolego.canta.extension.add
import io.github.samolego.canta.ui.component.SelectionActionBar
import io.github.samolego.canta.ui.theme.CantaTheme
import io.github.samolego.canta.ui.viewmodel.AppListViewModel
import io.github.samolego.canta.ui.viewmodel.PackageAction
import io.github.samolego.canta.util.apps.Filter
import io.github.samolego.canta.util.apps.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** No package mutations: the test deliberately selects an unavailable target. */
class SelectionUxDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun unavailableUsageFilterDoesNotEraseOtherFilters() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        withContext(Dispatchers.Main) {
            val model = AppListViewModel { _, _ -> JSONObject() }
            assertFalse(model.usageAvailable)
            // A previously supported filter must normalize when profile access changes.
            model.activeFilterIds = setOf(Filter.unused.id, "category_carrier")
            model.selectUser(UserProfile(model.selectedUserId + 10, "Other profile", UserProfile.Kind.WORK),
                context.packageManager, context)
            assertEquals(setOf("category_carrier"), model.activeFilterIds)
        }
    }

    @Test fun selectionRemainsReviewableWhenEveryTargetIsHidden() {
        val model = AppListViewModel()
        model.selectedApps.add("example.unavailable")
        model.searchQuery = "no matches"
        compose.setContent { CantaTheme { SelectionActionBar(model, AppsType.INSTALLED) } }
        compose.onNodeWithText("1 selected · 1 hidden").assertIsDisplayed().performClick()
        compose.onNodeWithText("example.unavailable").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithContentDescription("Clear selection").performClick()
        compose.runOnIdle { assertTrue(model.selectedApps.isEmpty()) }
        compose.onNodeWithText("1 selected · 1 hidden").assertDoesNotExist()
    }

    @Test fun actionRequestRetainsUnavailableSelectedTargetsForPreflight() {
        val model = AppListViewModel()
        model.selectedApps.add("example.unavailable")
        compose.setContent { CantaTheme { SelectionActionBar(model, AppsType.INSTALLED) } }
        compose.onNodeWithText("Uninstall").performClick()
        compose.runOnIdle {
            assertEquals(PackageAction.UNINSTALL, model.pendingAction!!.action)
            assertEquals(listOf("example.unavailable"), model.pendingAction!!.requestedPackages)
            assertEquals(model.selectedUserId, model.pendingAction!!.userId)
            assertTrue(model.pendingAction!!.apps.isEmpty())
        }
    }

    @Test fun reviewCanDeselectOneHiddenAppWithoutClearingTheOthers() {
        val model = AppListViewModel()
        model.selectedApps.add("example.first")
        model.selectedApps.add("example.second")
        compose.setContent { CantaTheme { SelectionActionBar(model, AppsType.INSTALLED) } }
        compose.onNodeWithText("2 selected · 2 hidden").performClick()
        compose.onNodeWithContentDescription("Deselect example.first").performClick()
        compose.onNodeWithText("example.first").assertDoesNotExist()
        compose.onNodeWithText("example.second").assertIsDisplayed()
        compose.runOnIdle { assertEquals(setOf("example.second"), model.selectedApps.keys.toSet()) }
    }
}
