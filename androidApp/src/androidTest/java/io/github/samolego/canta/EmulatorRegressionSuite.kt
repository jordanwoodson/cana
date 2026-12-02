package io.github.samolego.canta

import io.github.samolego.canta.ops.BatchLifecycleDeviceTest
import io.github.samolego.canta.ops.TrackerRepositoryDeviceTest
import io.github.samolego.canta.ops.TrackerScanDeviceTest
import io.github.samolego.canta.ui.AppListLoadingDeviceTest
import io.github.samolego.canta.ui.AppSizeUiTest
import io.github.samolego.canta.ui.CategoryFilterDeviceTest
import io.github.samolego.canta.ui.PresetImportUiDeviceTest
import io.github.samolego.canta.ui.PrivacyDisconnectedUiTest
import io.github.samolego.canta.ui.SelectionUxDeviceTest
import io.github.samolego.canta.ui.ShizukuAuthorizationUiTest
import io.github.samolego.canta.ui.ShizukuLifecycleUiTest
import io.github.samolego.canta.ui.TrackerSourceUiTest
import org.junit.runner.RunWith
import org.junit.runners.Suite

/**
 * The device tests that need no Shizuku server or work profile, run on every
 * pull request. A suite, because Gradle passes only the first of a
 * comma-separated `class` instrumentation argument to the runner.
 */
@RunWith(Suite::class)
@Suite.SuiteClasses(
    CategoryFilterDeviceTest::class,
    AppListLoadingDeviceTest::class,
    PresetImportUiDeviceTest::class,
    SelectionUxDeviceTest::class,
    PrivacyDisconnectedUiTest::class,
    ShizukuAuthorizationUiTest::class,
    ShizukuLifecycleUiTest::class,
    AppSizeUiTest::class,
    TrackerSourceUiTest::class,
    BatchLifecycleDeviceTest::class,
    TrackerScanDeviceTest::class,
    TrackerRepositoryDeviceTest::class,
)
class EmulatorRegressionSuite
