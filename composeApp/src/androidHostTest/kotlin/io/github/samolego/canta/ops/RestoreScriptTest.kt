package io.github.samolego.canta.ops

import io.github.samolego.canta.data.proto.OperationRecord
import org.junit.Assert.*
import org.junit.Test

class RestoreScriptTest {
    @Test fun exportedRecoveryDefersRemovalToCanaInsteadOfRunningAnUnguardedUninstall() {
        val script = RestoreScript.generate(listOf(record("reinstall", "{\"installed\":false}")))
        // Execute the generated script with a fake pm that records any mutation.
        val dir = java.nio.file.Files.createTempDirectory("cana-restore-test").toFile()
        try {
            val marker = java.io.File(dir, "called")
            java.io.File(dir, "pm").apply {
                writeText("#!/bin/sh\nprintf called > " + RestoreScript.quote(marker.absolutePath) + "\n")
                setExecutable(true)
            }
            val process = ProcessBuilder("sh", "-c", script).apply {
                environment()["PATH"] = dir.absolutePath + ":" + environment()["PATH"]
            }.start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 2, process.waitFor())
            assertFalse("Export must not run a removal without Cana's live profile guard", marker.exists())
        } finally { dir.deleteRecursively() }
    }
    @Test fun meteredRecoveryRestoresThePolicyForTheRecordedUid() {
        val plan = RestoreScript.plan(record("metered", "{\"appId\":10153,\"meteredPolicy\":0,\"desiredMetered\":false}"))
        assertEquals(listOf(listOf("cana_metered", "1010153", "0")), plan.commands)
        assertTrue(plan.notes.isEmpty())
        assertTrue(RestoreScript.plan(record("metered", "{\"appId\":9,\"meteredPolicy\":0}")).commands.isEmpty())
        assertTrue(RestoreScript.plan(record("metered", "{\"appId\":10153,\"meteredPolicy\":2}")).commands.isEmpty())
    }
    @Test fun meteredRecoveryScriptMovesTheUidBetweenNetpolicyLists() {
        val dir = java.nio.file.Files.createTempDirectory("cana-metered-test").toFile()
        try {
            val log = java.io.File(dir, "log")
            // A fake cmd that lists 1010153 as denied and records every change.
            java.io.File(dir, "cmd").apply {
                writeText("#!/bin/sh\ncase \"\$3\" in\n  restrict-background-blacklist) [ \"\$2\" = list ] && { echo 'Restrict background blacklisted UIDs: 1010153 1010200'; exit 0; } ;;\n" +
                    "  restrict-background-whitelist) [ \"\$2\" = list ] && { echo 'Restrict background whitelisted UIDs: none'; exit 0; } ;;\nesac\n" +
                    "echo \"\$*\" >> " + RestoreScript.quote(log.absolutePath) + "\n")
                setExecutable(true)
            }
            java.io.File(dir, "pm").apply {
                writeText("#!/bin/sh\necho 'package:test.app uid:1010153'\n")
                setExecutable(true)
            }
            fun run(policy: Int): String {
                log.delete()
                val script = RestoreScript.generate(listOf(record("metered", "{\"appId\":10153,\"meteredPolicy\":$policy}")))
                val process = ProcessBuilder("sh", "-c", script).apply {
                    environment()["PATH"] = dir.absolutePath + ":" + environment()["PATH"]
                    redirectErrorStream(true)
                }.start()
                val output = process.inputStream.bufferedReader().readText()
                assertEquals(output, 0, process.waitFor())
                return if (log.exists()) log.readText().trim() else ""
            }
            assertEquals("netpolicy remove restrict-background-blacklist 1010153", run(0))
            assertEquals("", run(1))
            assertEquals("netpolicy remove restrict-background-blacklist 1010153\nnetpolicy add restrict-background-whitelist 1010153", run(4))
        } finally { dir.deleteRecursively() }
    }
    @Test fun uidRecoveryRunsOnlyWhileTheAppStillOwnsTheRecordedUid() {
        val dir = java.nio.file.Files.createTempDirectory("cana-owner-test").toFile()
        try {
            val log = java.io.File(dir, "log")
            val listing = java.io.File(dir, "listing")
            // A fake pm that answers `pm list packages` with the listing file, and a cmd that records every call.
            java.io.File(dir, "pm").apply {
                writeText("#!/bin/sh\necho \"\$*\" >> " + RestoreScript.quote(log.absolutePath) +
                    "\ncat " + RestoreScript.quote(listing.absolutePath) + "\n")
                setExecutable(true)
            }
            java.io.File(dir, "cmd").apply {
                writeText("#!/bin/sh\n[ \"\$2\" = list ] && exit 0\necho \"\$*\" >> " + RestoreScript.quote(log.absolutePath) + "\n")
                setExecutable(true)
            }
            val script = RestoreScript.generate(listOf(
                record("network", "{\"appId\":10153,\"networkRule\":0}", user = 0),
                record("metered", "{\"appId\":10153,\"meteredPolicy\":1}"),
            ))
            fun run(pmOutput: String): Pair<Int, String> {
                log.delete()
                listing.writeText(pmOutput)
                val process = ProcessBuilder("sh", "-c", script).apply {
                    environment()["PATH"] = dir.absolutePath + ":" + environment()["PATH"]
                    redirectErrorStream(true)
                }.start()
                val output = process.inputStream.bufferedReader().readText()
                return process.waitFor() to (if (log.exists()) log.readText() else "") + output
            }
            // Owned by the recorded app: both settings are put back, as before.
            val (owned, ownedLog) = run("package:test.app.extra uid:1010999\npackage:test.app uid:1010153\npackage:test.app uid:10153\n")
            assertEquals(ownedLog, 0, owned)
            assertTrue(ownedLog, ownedLog.contains("list packages -U --user 10 test.app"))
            assertTrue(ownedLog, ownedLog.contains("list packages -U --user 0 test.app"))
            assertTrue(ownedLog, ownedLog.contains("netpolicy add restrict-background-blacklist 1010153"))
            assertTrue(ownedLog, ownedLog.contains("connectivity set-package-networking-enabled true test.app"))
            // Several UIDs on one line, as newer Android versions print them.
            val (several, severalLog) = run("package:test.app uid:10153,1010153\n")
            assertEquals(severalLog, 0, several)
            assertTrue(severalLog, severalLog.contains("netpolicy add restrict-background-blacklist 1010153"))
            // Uninstalled, reinstalled under another UID, or only a package whose name contains it: nothing is changed.
            for (other in listOf("", "package:test.app uid:1010200\npackage:test.app uid:10200\n",
                    "package:test.app.extra uid:1010153\npackage:test.app.extra uid:10153\n")) {
                val (code, text) = run(other)
                assertEquals(text, 2, code)
                assertFalse(text, text.contains("netpolicy add"))
                assertFalse(text, text.contains("set-package-networking-enabled"))
                assertTrue(text, text.contains("Skipped test.app (user 10)"))
                assertTrue(text, text.contains("Skipped test.app (user 0)"))
                assertTrue(text, text.contains("2 manual steps"))
            }
        } finally { dir.deleteRecursively() }
    }
    @Test fun networkRecoveryUsesConnectivityInTheMainUserAndAManualStepInProfiles() {
        val main = RestoreScript.plan(record("network", "{\"appId\":10123,\"networkRule\":1,\"chainEnabled\":false,\"desiredBlock\":false}", user = 0))
        assertEquals(listOf(listOf("cmd", "connectivity", "set-package-networking-enabled", "true", "test.app")), main.commands)
        val blocked = RestoreScript.plan(record("network_reapply", "{\"appId\":10123,\"networkRule\":2}", user = 0))
        assertEquals("false", blocked.commands.single()[3])
        val profile = RestoreScript.plan(record("network", "{\"appId\":10123,\"networkRule\":0}"))
        assertTrue(profile.commands.isEmpty())
        assertTrue(profile.notes.single().contains("Restart the device"))
        assertTrue(RestoreScript.plan(record("network", "{\"appId\":10123,\"networkRule\":2}")).notes.single().contains("cannot be reapplied"))
        val script = RestoreScript.generate(listOf(record("network", "{\"appId\":10123,\"networkRule\":1}")))
        assertFalse(script.contains("app_process"))
        assertFalse(script.contains("set-chain3-enabled"))
        assertTrue(script.contains("manual_steps=1"))
    }
    @Test fun savedRestrictionRecordsNeedNoRecovery() {
        for (action in listOf("network_forget", "metered_forget", "network_desired_restore", "metered_desired_restore")) {
            val plan = RestoreScript.plan(record(action, "{\"appId\":10123,\"desiredBlock\":true,\"desiredMetered\":true}"))
            assertEquals(action, RestorePlan(emptyList()), plan)
        }
    }
    @Test fun exemptStandbyAndImmutablePermissionsAreNotRestoredWithInvalidCommands() {
        val background = RestoreScript.plan(record("background", "{\"runAnyInBackground\":\"default\",\"standbyBucket\":5}"))
        assertEquals(1, background.commands.size)
        val permissions = RestoreScript.plan(record("permissions", "{\"permissions\":[{\"name\":\"fixed\",\"granted\":true,\"flags\":16}]}"))
        assertTrue(permissions.commands.isEmpty())
    }
    private fun record(action: String, state: String, user: Int = 10, name: String = "test.app") =
        OperationRecord(id = action, packageName = name, userId = user, action = action, previousState = state, afterState = "{}", completed = true, success = true, changed = true)

    @Test fun shellArgumentsAreLiteralIncludingQuotesAndSubstitutions() {
        val value = "a'b;\$(printf injected)\nline"
        val process = ProcessBuilder("sh", "-c", "printf '%s' " + RestoreScript.quote(value)).start()
        assertEquals(value, process.inputStream.bufferedReader().readText())
        assertEquals(0, process.waitFor())
    }

    @Test fun reverseHistoryIncludesPartialChangesAndPendingButSkipsUnchangedFailures() {
        val first = record("uninstall", "{\"installed\":true}")
        val partial = record("disable", "{\"enabledSetting\":0}").copy(success = false)
        val noChange = record("suspend", "{\"suspended\":false}").copy(changed = false, success = false)
        val script = RestoreScript.generate(listOf(first, partial, noChange))
        assertTrue(script.indexOf("'default-state'") < script.indexOf("'install-existing'"))
        assertTrue(script.contains("'--user' '10' 'test.app'"))
        assertFalse(script.contains("'unsuspend'"))
        val pending = first.copy(completed = false, changed = false)
        assertTrue(RestoreScript.generate(listOf(pending)).contains("'install-existing'"))
    }

    @Test fun preservesComponentAndAppEnabledStatesInsteadOfAlwaysEnabling() {
        val plan = RestoreScript.plan(record("component", "{\"component\":\"test.app/.Tracker\",\"enabledSetting\":2}"))
        assertEquals(listOf("pm", "disable", "--user", "10", "test.app/.Tracker"), plan.commands.single())
        assertEquals("enable", RestoreScript.plan(record("disable", "{\"enabledSetting\":1}")).commands.single()[1])
    }

    @Test fun restoresRecordedBackgroundMeteredAndPermissionValues() {
        val background = RestoreScript.plan(record("background", "{\"runAnyInBackground\":\"foreground\",\"standbyBucket\":20}"))
        assertEquals(listOf("cmd", "appops", "set", "--user", "10", "test.app", "RUN_ANY_IN_BACKGROUND", "foreground"), background.commands.first())
        assertEquals(listOf("am", "set-standby-bucket", "--user", "10", "test.app", "20"), background.commands.last())
        val metered = RestoreScript.plan(record("metered", "{\"appId\":10083,\"meteredPolicy\":4}"))
        assertEquals(listOf("cana_metered", "1010083", "4"), metered.commands.single())
        val permissions = RestoreScript.plan(record("permissions", "{\"permissions\":[{\"name\":\"android.permission.CAMERA\",\"granted\":true,\"flags\":1}]}"))
        assertTrue(permissions.commands.any { it.take(2) == listOf("pm", "grant") })
        assertTrue(permissions.commands.any { it.last() == "user-set" })
        assertFalse(permissions.commands.any { it.take(2) == listOf("pm", "set-permission-flags") && it.last() == "user-fixed" })
    }

    @Test fun unknownStateAndIrrecoverableUpdateAreExplicitManualSteps() {
        val reset = record("remove_updates", "{\"installed\":false,\"updatedSystemApp\":true}").copy(afterState = "{\"installed\":false,\"updatedSystemApp\":false}")
        val plan = RestoreScript.plan(reset)
        assertTrue(plan.commands.isEmpty())
        assertTrue(plan.notes.any { it.contains("APK") })
        assertTrue(RestoreScript.plan(record("disable", "{}")).notes.isNotEmpty())
        assertTrue(RestoreScript.generate(listOf(reset)).contains("manual_steps=1"))
    }

    @Test fun restoresAbsentGlobalSettingWithDeleteAndNetworkWithPreviousBoolean() {
        val system = RestoreScript.plan(record("system", "{\"settings\":{\"private_dns_mode\":null,\"wifi_scan_always_enabled\":\"1\"}}"))
        assertTrue(system.commands.contains(listOf("settings", "delete", "global", "private_dns_mode")))
        assertTrue(system.commands.contains(listOf("settings", "put", "global", "wifi_scan_always_enabled", "1")))
        val network = RestoreScript.plan(record("network", "{\"networkEnabled\":true}", user = 0))
        assertTrue(network.commands.flatten().contains("true"))
    }
}
