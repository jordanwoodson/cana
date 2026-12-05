package io.github.samolego.canta.screenshots

import io.github.samolego.canta.generated.resources.Res
import io.github.samolego.canta.generated.resources.history
import io.github.samolego.canta.generated.resources.history_empty_title
import io.github.samolego.canta.generated.resources.inventory_unavailable_title
import io.github.samolego.canta.generated.resources.more_options_action
import io.github.samolego.canta.generated.resources.privacy_dashboard
import io.github.samolego.canta.generated.resources.privacy_dashboard_empty
import io.github.samolego.canta.generated.resources.welcome_acknowledge
import io.github.samolego.canta.generated.resources.welcome_continue
import io.github.samolego.canta.generated.resources.welcome_skip
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The other states of Cana's main screens, on the phone: Shizuku not ready, nothing saved yet, apps that can't load. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ScreenshotStatesTest : ScreenshotHarness(Device.Phone) {

    @Test fun shizukuMissing() = connectShizuku(ShizukuFixture.MISSING, "welcome-shizuku-missing")
    @Test fun shizukuStopped() = connectShizuku(ShizukuFixture.STOPPED, "welcome-shizuku-stopped")
    @Test fun shizukuNotAuthorised() = connectShizuku(ShizukuFixture.NOT_AUTHORISED, "welcome-shizuku-not-authorised")
    @Test fun shizukuReady() = connectShizuku(ShizukuFixture.READY, "welcome-shizuku-ready")

    /** The second welcome step, which tells the user what Shizuku still needs. */
    private fun connectShizuku(shizuku: ShizukuFixture, screen: String) {
        launch(shizuku = shizuku, onboarded = false)
        click(str(Res.string.welcome_acknowledge))
        click(str(Res.string.welcome_continue))
        waitForText(str(Res.string.welcome_skip))
        capture(screen)
    }

    /** The apps screen when the debloat list was never downloaded and can't be read. */
    @Test fun appsError() {
        launch(bloatList = false)
        waitForText(str(Res.string.inventory_unavailable_title))
        capture("apps-error")
    }

    @Test fun historyEmpty() {
        launch(history = false)
        openFromMenu(str(Res.string.history))
        waitForText(str(Res.string.history_empty_title))
        capture("history-empty")
    }

    @Test fun privacyEmpty() {
        launch(privacy = false)
        openFromMenu(str(Res.string.privacy_dashboard))
        waitForText(str(Res.string.privacy_dashboard_empty))
        capture("privacy-empty")
    }

    private fun openFromMenu(page: String) {
        waitForText("Meta Services")
        clickDescription(str(Res.string.more_options_action))
        click(page)
    }
}
