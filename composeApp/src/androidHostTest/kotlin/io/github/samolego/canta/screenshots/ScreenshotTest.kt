package io.github.samolego.canta.screenshots

import io.github.samolego.canta.generated.resources.Res
import io.github.samolego.canta.generated.resources.about_this_app
import io.github.samolego.canta.generated.resources.history
import io.github.samolego.canta.generated.resources.history_status_partial
import io.github.samolego.canta.generated.resources.more_options_action
import io.github.samolego.canta.generated.resources.privacy_dashboard
import io.github.samolego.canta.generated.resources.welcome_title
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Cana's main screens on every [Device], with Shizuku connected and allowed: the state a user
 * spends their time in. [ScreenshotStatesTest] has the other states, on the phone.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ScreenshotTest(device: Device) : ScreenshotHarness(device) {

    /** The first start; unfolded, the introduction stays left of the hinge. */
    @Test fun welcome() {
        launch(onboarded = false)
        waitForText(str(Res.string.welcome_title))
        capture("welcome")
    }

    /** The installed apps with their debloat ratings; unfolded, a summary opens beside them. */
    @Test fun apps() {
        launch()
        waitForText(LIST_READY)
        capture("apps")
    }

    /** The system apps removed from this profile, with their debloat ratings, ready to restore. */
    @Test fun appsRemoved() {
        launch()
        waitForText(LIST_READY)
        click("Removed · 4")
        waitForText("Meta App Installer")
        capture("apps-removed")
    }

    /** One app's details; unfolded, beside the list it was opened from. */
    @Test fun appDetails() {
        launch()
        click("Meta App Manager")
        waitForText(str(Res.string.about_this_app))
        capture("app-details")
    }

    @Test fun history() {
        launch()
        openFromMenu(str(Res.string.history))
        waitForText(str(Res.string.history_status_partial))
        capture("history")
    }

    @Test fun privacy() {
        launch()
        openFromMenu(str(Res.string.privacy_dashboard))
        waitForText("Spotify")
        capture("privacy")
    }

    private fun openFromMenu(page: String) {
        waitForText(LIST_READY)
        clickDescription(str(Res.string.more_options_action))
        click(page)
    }

    companion object {
        /** An app near the top of the list, on screen on every display once the list has loaded. */
        private const val LIST_READY = "Meta Services"

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun devices() = Device.entries.map { arrayOf<Any>(it) }
    }
}
