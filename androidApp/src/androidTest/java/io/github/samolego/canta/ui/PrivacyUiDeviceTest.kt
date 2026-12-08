package io.github.samolego.canta.ui

import io.github.samolego.canta.generated.resources.*
import io.github.samolego.canta.testing.str
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import io.github.samolego.canta.data.preset.CantaPresetStore
import io.github.samolego.canta.ops.CanaServices
import io.github.samolego.canta.ops.PrivacyAction
import io.github.samolego.canta.ui.dialog.PrivacyDialog
import io.github.samolego.canta.ui.dialog.preset.PresetApplyDialog
import io.github.samolego.canta.ui.theme.CantaTheme
import io.github.samolego.canta.data.preset.CantaPresetData
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import rikka.shizuku.Shizuku

class PrivacyUiDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val pkg = "io.github.jordanwoodson.cana.fixture"
    private suspend fun ready() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish"))
        withTimeout(30_000) { while (!Shizuku.pingBinder()) delay(100) }
    }
    @Test fun actualPermissionAndBackgroundValuesAndWorkProfileAreVisible() = runBlocking {
        ready()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent { CantaTheme { PrivacyDialog(pkg, 10, {}) } }
        compose.waitUntil(90_000) { compose.onAllNodesWithTag("privacy-permission-android.permission.CAMERA").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(str(Res.string.profile_work)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("privacy-permission-android.permission.CAMERA").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Background activity").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("All network access").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Not blocked").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Revoke 0").performScrollTo().assertIsNotEnabled()
        Unit
    }
    @Test fun backgroundSwitchOpensReviewBeforeChangingLiveState() = runBlocking {
        ready()
        val services = CanaServices.getInstance()
        val before = services.privacy.snapshot(pkg, 10, PrivacyAction.BACKGROUND).toString()
        compose.setContent { CantaTheme { PrivacyDialog(pkg, 10, {}) } }
        compose.waitUntil(90_000) { compose.onAllNodesWithTag("privacy-switch-background").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("privacy-switch-background").performScrollTo().performClick()
        compose.onNodeWithText("Review privacy change").assertIsDisplayed()
        assertEquals(before, services.privacy.snapshot(pkg, 10, PrivacyAction.BACKGROUND).toString())
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(before, services.privacy.snapshot(pkg, 10, PrivacyAction.BACKGROUND).toString())
    }
}
