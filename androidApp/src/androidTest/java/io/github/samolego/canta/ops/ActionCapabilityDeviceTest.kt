package io.github.samolego.canta.ops

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.github.samolego.canta.util.shizuku.ShizukuPackageInstallerUtils as Packages
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import io.github.samolego.canta.testing.SeededBloatList
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import rikka.shizuku.Shizuku

class ActionCapabilityDeviceTest {
    @get:Rule val list = SeededBloatList()
    @Test fun shellActionsAreVerifiedPerProfile() = runBlocking {
        check(Build.HARDWARE in setOf("ranchu", "goldfish"))
        withTimeout(30_000) { while (!Shizuku.pingBinder()) delay(100) }
        val services = CanaServices.getInstance()
        val pkg = "io.github.jordanwoodson.cana.fixture"
        suspend fun exec(vararg args: String) {
            val result = services.shell.exec(args.toList())
            assertTrue("${args.toList()}: ${result.message}", result.success)
        }
        fun adb(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        val workUser = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("workUser")?.toInt() ?: 10
        for ((selected, other) in listOf(0 to workUser, workUser to 0)) {
            assertTrue(services.packageOps.reinstall(pkg, selected).success)
            assertTrue(services.packageOps.reinstall(pkg, other).success)
            val original = Packages.applicationEnabledSetting(pkg, selected)
            val peer = Packages.applicationEnabledSetting(pkg, other)
            try {
                exec("pm", "disable-user", "--user", "$selected", pkg)
                assertEquals(3, Packages.applicationEnabledSetting(pkg, selected))
                assertEquals(peer, Packages.applicationEnabledSetting(pkg, other))
                exec("pm", "enable", "--user", "$selected", pkg)
                exec("pm", "suspend", "--user", "$selected", pkg)
                assertNotEquals(0, Packages.getPackageInfo(pkg, 0, selected)!!.applicationInfo!!.flags and ApplicationInfo.FLAG_SUSPENDED)
                assertEquals(0, Packages.getPackageInfo(pkg, 0, other)!!.applicationInfo!!.flags and ApplicationInfo.FLAG_SUSPENDED)
                exec("pm", "unsuspend", "--user", "$selected", pkg)
                adb("run-as $pkg --user $selected mkdir -p files")
                adb("run-as $pkg --user $selected touch files/cana-retained")
                assertTrue(adb("run-as $pkg --user $selected ls files").contains("cana-retained"))
                val removed = services.packageOps.uninstall(pkg, selected, keepData = true)
                assertTrue(removed.message, removed.success)
                assertTrue(services.packageOps.reinstall(pkg, selected).success)
                assertTrue("DELETE_KEEP_DATA must preserve the marker", adb("run-as $pkg --user $selected ls files").contains("cana-retained"))
            } finally {
                exec("pm", "unsuspend", "--user", "$selected", pkg)
                exec("pm", if (original == 0) "default-state" else "enable", "--user", "$selected", pkg)
                services.packageOps.reinstall(pkg, selected)
            }
        }
    }
}
