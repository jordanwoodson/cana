package io.github.samolego.canta.ui

import io.github.samolego.canta.generated.resources.*
import io.github.samolego.canta.testing.str
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.samolego.canta.MainActivity
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test

class ShizukuLifecycleUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun profileAuthorizationSurvivesRecreationAndCanBeClosedAndReopened() {
        assumeFalse("Requires an unauthorized app", ShizukuPermission.isCantaAuthorized())
        compose.waitUntil(30_000) {
            compose.onAllNodesWithText("Welcome to Cana").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("profile-chip").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Welcome to Cana").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText(str(Res.string.welcome_acknowledge)).performScrollTo().performClick()
            compose.onNodeWithText(str(Res.string.welcome_continue)).assertIsEnabled().performClick()
            compose.onNodeWithText("Skip for now").performClick()
        }
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("profile-chip").fetchSemanticsNodes().isNotEmpty() }
        val title = str(Res.string.shizuku_required)
        val close = str(Res.string.close)
        compose.onNodeWithTag("profile-chip").performClick()
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(close).performClick()
        compose.onNodeWithText(title).assertDoesNotExist()
        compose.onNodeWithTag("profile-chip").performClick()
        compose.onNodeWithText(title).assertIsDisplayed()
    }
}
