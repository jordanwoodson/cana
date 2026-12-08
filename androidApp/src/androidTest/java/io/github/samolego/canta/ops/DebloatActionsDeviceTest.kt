package io.github.samolego.canta.ops

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.github.samolego.canta.util.shizuku.ShizukuPackageInstallerUtils as Packages
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import rikka.shizuku.Shizuku

class DebloatActionsDeviceTest {
    @Test fun actionsAndExactUndoPreserveOtherProfileAndKeptData() = runBlocking {
        check(Build.HARDWARE in setOf("ranchu", "goldfish"))
        withTimeout(30_000) { while (!Shizuku.pingBinder()) delay(100) }
        val services = CanaServices.getInstance()
        val ops = services.packageOps
        val name = "io.github.jordanwoodson.cana.fixture"
        suspend fun undoLast() {
            val record = services.history.records.first().last()
            assertTrue(record.completed && record.success && record.changed)
            val undo = ops.undo(record)
            assertTrue(undo.message, undo.success)
            assertEquals(record.id, services.history.records.first().last().undoOf)
            assertTrue(ops.undo(record).skipped)
        }
        fun adb(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        for ((selected, other) in listOf(0 to 10, 10 to 0)) {
            assertTrue(ops.reinstall(name, selected).success)
            assertTrue(ops.reinstall(name, other).success)
            val before = Packages.applicationEnabledSetting(name, selected)
            val peer = Packages.applicationEnabledSetting(name, other)
            val disabled = ops.setEnabled(name, selected, false)
            assertTrue(disabled.message, disabled.success)
            assertEquals(3, Packages.applicationEnabledSetting(name, selected))
            assertEquals(peer, Packages.applicationEnabledSetting(name, other))
            undoLast()
            assertEquals(before, Packages.applicationEnabledSetting(name, selected))
            // Cana no longer suspends; it lifts a suspension made elsewhere, in the selected profile only.
            for (user in listOf(selected, other)) adb("pm suspend --user $user $name")
            val unsuspended = ops.unsuspend(name, selected)
            assertTrue(unsuspended.message, unsuspended.success)
            assertEquals(0, Packages.getPackageInfo(name, 0, selected)!!.applicationInfo!!.flags and ApplicationInfo.FLAG_SUSPENDED)
            assertNotEquals(0, Packages.getPackageInfo(name, 0, other)!!.applicationInfo!!.flags and ApplicationInfo.FLAG_SUSPENDED)
            adb("pm unsuspend --user $other $name")
            adb("run-as $name --user $selected mkdir -p files")
            adb("run-as $name --user $selected touch files/cana-retained")
            assertTrue(adb("run-as $name --user $selected ls files").contains("cana-retained"))
            val kept = ops.uninstall(name, selected, keepData = true)
            assertTrue(kept.message, kept.success)
            assertNotEquals(0, Packages.getPackageInfo(name, 0, other)!!.applicationInfo!!.flags and ApplicationInfo.FLAG_INSTALLED)
            undoLast()
            assertTrue(adb("run-as $name --user $selected ls files").contains("cana-retained"))
        }
    }
}
