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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DebloatUiDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun unsafeSelectionDefaultsToDisableEvenWhenFilteredOut() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "io.github.jordanwoodson.cana.fixture"
        val model = AppListViewModel { _, _ -> JSONObject("""{"$name":{"removal":"Unsafe"}}""") }
        withContext(Dispatchers.Main) {
            model.loadInstalled(context.packageManager, context)
            model.onlySystem = false
            model.selectedApps.add(name)
            model.searchQuery = "no app matches this query"
            assertEquals(PackageAction.DISABLE, model.defaultAction)
        }
        compose.setContent { CantaTheme { SelectionActionBar(model, AppsType.INSTALLED) } }
        compose.onNodeWithText("1 selected · 1 hidden").assertIsDisplayed()
        compose.onNodeWithText("Disable").assertIsDisplayed()
        compose.onNodeWithContentDescription("More actions").performClick()
        for (action in listOf("Uninstall keeping data", "Uninstall")) {
            compose.onNodeWithText(action).assertIsDisplayed()
        }
        compose.onNodeWithText("Enable").assertDoesNotExist()
        compose.onNodeWithText("Suspend").assertDoesNotExist()
        compose.onNodeWithText("Unsuspend").assertDoesNotExist()
        compose.onNodeWithText("Uninstall keeping data").performClick()
        assertEquals(PackageAction.UNINSTALL_KEEP_DATA, model.pendingAction?.action)
        assertEquals(name, model.pendingAction?.apps?.single()?.packageName)
    }
}
