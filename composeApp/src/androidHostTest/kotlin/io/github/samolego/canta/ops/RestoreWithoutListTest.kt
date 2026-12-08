package io.github.samolego.canta.ops

import android.content.Context
import android.net.ConnectivityManager
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.data.FileAppStorage
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.generated.resources.Res
import io.github.samolego.canta.generated.resources.bloat_list_missing
import io.github.samolego.canta.ui.viewmodel.PackageAction
import io.github.samolego.canta.util.BloatListUnavailableException
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Getting an app back never depends on a download: with no debloat list and no network, reinstall,
 * enable, unsuspend and undoing a removal go ahead, while uninstall and disable stay refused.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RestoreWithoutListTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var safety: SafetyInspector
    private lateinit var missing: String

    @Before fun setUp() = runBlocking {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        shadowOf(connectivity).apply { setActiveNetworkInfo(null); setDefaultNetworkActive(false) }
        val settings = CantaSettings(FileAppStorage(File(context.filesDir, "datastore/app_settings.pb")))
        safety = SafetyInspector(context, ShellRunner(context), settings)
        missing = getString(Res.string.bloat_list_missing)
    }

    @Test fun restoringActionsAreCheckedWithoutAList() = runBlocking {
        assertEquals(setOf(PackageAction.REINSTALL, PackageAction.ENABLE, PackageAction.UNSUSPEND),
            PackageAction.entries.filter { it.restores }.toSet())
        assertTrue(PackageAction.entries.none { it.restores && it.removes })
        // The list lookup gives way for them, so the remaining checks (protected packages, roles) still
        // run; those need Shizuku, which a host test does not have.
        assertTrue(safety.guidance(removing = false, restoring = true).isEmpty())
    }

    @Test fun uninstallAndDisableAreStillRefusedWithoutAList() = runBlocking {
        assertThrows(BloatListUnavailableException::class.java) {
            runBlocking { safety.guidance(removing = false, restoring = false) } }
        assertThrows(BloatListUnavailableException::class.java) {
            runBlocking { safety.guidance(removing = true, restoring = true) } }
        for (action in PackageAction.entries.filter { !it.restores }) {
            val report = safety.inspect(listOf(APP), 0, removing = action.removes, restoring = action.restores).getValue(APP)
            assertTrue("$action: ${report.error}", report.error.orEmpty().contains(missing))
        }
        // PackageOps: uninstall (removing) and disable (not removing) both go through requireAllowed.
        for (removing in listOf(true, false)) {
            val refused = runCatching { safety.requireAllowed(APP, 0, emptySet(), removing) }.exceptionOrNull()
            assertTrue("removing=$removing: $refused", refused?.message.orEmpty().contains(missing))
        }
    }

    @Test fun undoingARemovalNeedsNoSafetyCheck() {
        // PackageOps.undo and the history's undo dialog only consult the safety check (and its list)
        // when the plan takes an app away.
        val restoring = listOf(
            record("uninstall", """{"installed":true,"enabled":true,"enabledSetting":0}"""),
            record("uninstall_keep_data", """{"installed":true}"""),
            record("disable", """{"enabled":true,"enabledSetting":0}"""),
            record("suspend", """{"suspended":false}"""),
        )
        for (record in restoring) {
            val plan = RestoreScript.plan(record)
            assertTrue("${record.action}: $plan", plan.commands.isNotEmpty())
            assertFalse("${record.action}: $plan", plan.removes)
        }
        // Undoing an enable, unsuspend or reinstall takes the app away again and is still checked.
        assertTrue(RestoreScript.plan(record("enable", """{"enabledSetting":3}""")).removes)
        assertTrue(RestoreScript.plan(record("unsuspend", """{"suspended":true}""")).removes)
        assertTrue(RestoreScript.plan(record("reinstall", """{"installed":false}""")).removes)
    }

    @Test fun undoingAnEnableIsJudgedByWhatTheAppWasBeforeNotByTheVerb() {
        // `pm default-state` puts back what the manifest says: it disables an app whose manifest disables it.
        val manifestDisabled = RestoreScript.plan(record("enable", """{"enabled":false,"enabledSetting":0}"""))
        assertEquals(listOf(listOf("pm", "default-state", "--user", "0", APP)), manifestDisabled.commands)
        assertTrue(manifestDisabled.removes)
        // A record that does not say whether the app was enabled is checked too.
        assertTrue(RestoreScript.plan(record("enable", """{"enabledSetting":0}""")).removes)
        assertTrue(RestoreScript.plan(record("disable", """{"enabledSetting":0}""")).removes)
        // Only a record of an app that was enabled in its default state restores without the check.
        assertFalse(RestoreScript.plan(record("enable", """{"enabled":true,"enabledSetting":0}""")).removes)
        assertFalse(RestoreScript.plan(record("enable", """{"enabled":true,"enabledSetting":1}""")).removes)
    }

    @Test fun anEssentialAppIsNotDisabledThroughItsDefaultState() {
        val plan = RestoreScript.plan(OperationRecord(id = "e", packageName = "com.android.systemui", userId = 0,
            action = "enable", previousState = """{"enabled":false,"enabledSetting":0}""", afterState = "{}",
            completed = true, success = true, changed = true))
        assertTrue(plan.commands.isEmpty())
        assertTrue(plan.notes.single().startsWith("Refused"))
    }

    private fun record(action: String, state: String) = OperationRecord(id = action, packageName = APP, userId = 0,
        action = action, previousState = state, afterState = "{}", completed = true, success = true, changed = true)

    private companion object {
        const val APP = "com.example.removed"
    }
}
