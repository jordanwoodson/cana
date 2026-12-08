package io.github.samolego.canta.screenshots

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.window.layout.FoldingFeature
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.TestWindowLayoutInfo
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.crossfade
import coil3.test.FakeImage
import coil3.test.FakeImageLoaderEngine
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.samolego.canta.ops.CanaServices
import io.github.samolego.canta.ui.CantaApp
import io.github.samolego.canta.util.apps.UserProfile
import io.github.samolego.canta.ui.theme.CantaTheme
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.TimeZone

/** A screen size Cana is laid out for. [fold] adds a flat vertical hinge in the middle. */
enum class Device(val qualifiers: String, val fold: Boolean = false) {
    /** Motorola edge 2025 (1220×2712 at 382 dpi). */
    Phone("w511dp-h1136dp-port-notnight-382dpi"),
    /** Pixel 11 Pro Fold cover display (1080×2342). */
    Cover("w443dp-h961dp-port-notnight-390dpi"),
    /** Pixel 11 Pro Fold inner display, unfolded (2076×2152): the list left of the hinge, the page right. */
    Unfolded("w852dp-h883dp-port-notnight-390dpi", fold = true),
    ;

    val fileName = name.replace(Regex("(?<=[a-z])(?=[A-Z])"), "-").lowercase()
}

/**
 * Starts Cana on the fixed device of [ScreenshotFixtures], drives it like a user and captures the
 * screen. References live in `screenshots/reference`; run them with `scripts/screenshots` (see
 * AGENTS.md), not with Gradle directly.
 */
@Config(shadows = [FixturePackageManager::class])
abstract class ScreenshotHarness(private val device: Device) {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val windowLayout = WindowLayoutInfoPublisherRule()

    private var scenario: ActivityScenario<ComponentActivity>? = null

    @OptIn(DelicateCoilApi::class)
    @Before fun fixedEnvironment() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
        // Every app icon is the same plain tile, drawn at once.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val icons = FakeImageLoaderEngine.Builder()
            .default(FakeImage(color = 0xFF6272A4.toInt()))
            .requestTransformer { it.newBuilder().crossfade(false).build() }
            .build()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(icons) }.build())
    }

    @After fun close() {
        scenario?.close()
    }

    /** Starts Cana the way MainActivity does, on the fixed device set up as [ScreenshotFixtures.install] says. */
    protected fun launch(
        shizuku: ShizukuFixture = ShizukuFixture.READY,
        onboarded: Boolean = true,
        history: Boolean = true,
        bloatList: Boolean = true,
    ) {
        RuntimeEnvironment.setQualifiers(device.qualifiers)
        ScreenshotFixtures.install(ApplicationProvider.getApplicationContext(), shizuku, onboarded, history, bloatList)
        scenario = ActivityScenario.launch(ComponentActivity::class.java).onActivity { activity ->
            if (device.fold) {
                val hinge = FoldingFeature(activity, state = FoldingFeature.State.FLAT, orientation = FoldingFeature.Orientation.VERTICAL)
                windowLayout.overrideWindowLayoutInfo(TestWindowLayoutInfo(listOf(hinge)))
            }
            activity.enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
            activity.setContent {
                CantaTheme {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        CantaApp(closeApp = {})
                    }
                }
            }
        }
    }

    protected fun str(resource: StringResource): String = runBlocking { getString(resource) }

    protected fun waitForText(text: String) {
        val matcher = hasText(text, substring = true)
        try {
            compose.waitUntil(timeoutMillis = WAIT_MS) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            System.err.println("No '$text' on screen after ${WAIT_MS / 1000} s. The screen:\n" + compose.onRoot(useUnmergedTree = false).printToString())
            throw e
        }
        compose.waitForIdle()
    }

    /**
     * Waits until no app list load is running. The list is read on background threads, which
     * [compose]'s idle check does not see: without this a capture can land while it still runs.
     */
    private fun waitForInventory() {
        val user = UserProfile.currentUserId
        try {
            compose.waitUntil(timeoutMillis = WAIT_MS) {
                compose.waitForIdle()
                CanaServices.getInstance().inventory.state(user).let { !it.loading && !it.loadingMetadata }
            }
        } catch (e: Throwable) {
            System.err.println("The app list was still loading after ${WAIT_MS / 1000} s: " +
                CanaServices.getInstance().inventory.state(user).copy(apps = emptyList()))
            throw e
        }
        compose.waitForIdle()
    }

    protected fun click(text: String) {
        waitForText(text)
        compose.onAllNodes(hasText(text, substring = true) and hasClickAction())[0].performClick()
        compose.waitForIdle()
    }

    protected fun clickDescription(description: String) {
        compose.onNode(hasContentDescription(description) and hasClickAction()).performClick()
        compose.waitForIdle()
    }

    protected fun capture(screen: String) {
        waitForInventory()
        compose.onRoot().captureRoboImage(
            "${screen}_${device.fileName}.png",
            RoborazziOptions(
                // Half size keeps the references small; any change still shows.
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
                // Exact comparison: a changed pixel is a change.
                compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
            ),
        )
    }

    private companion object {
        /**
         * How long a wait may take before the test fails. Each wait ends as soon as its screen is
         * there, usually in well under a second; the limit only needs to hold on a machine busy with
         * other builds, where a run takes several times as long (10 s was too short there).
         */
        const val WAIT_MS = 60_000L
    }
}
