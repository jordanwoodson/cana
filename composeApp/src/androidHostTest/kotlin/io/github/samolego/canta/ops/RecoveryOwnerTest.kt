package io.github.samolego.canta.ops

import io.github.samolego.canta.CANTA_PACKAGE_NAME
import io.github.samolego.canta.CanaPackage
import io.github.samolego.canta.data.proto.OperationRecord
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class RecoveryOwnerTest {
    @Test fun exportedRecoveryUsesCanaOwnerSeparatelyFromTargetProfile() {
        val apk = Files.createTempFile("cana-owner", ".apk").toFile()
        try {
            val record = OperationRecord(id = "network", action = "network", packageName = "test.app", userId = 11, previousState = "{\"ownerUserId\":10,\"appId\":10123,\"networkRule\":0}", changed = true, completed = true)
            val wrappers = "pm() { printf 'path-owner=%s\\n' \"\$3\" >&2; printf '%s\\n' ${RestoreScript.quote("package:${apk.absolutePath}")}; }; " +
                "app_process() { printf 'adapter=%s\\n' \"\$*\"; };\n"
            val process = ProcessBuilder("sh", "-c", wrappers + RestoreScript.generate(listOf(record))).start()
            val output = process.inputStream.bufferedReader().readText()
            val errors = process.errorStream.bufferedReader().readText()
            assertEquals(output + errors, 0, process.waitFor())
            assertTrue(errors, errors.contains("path-owner=10"))
            assertTrue(output, output.contains("--owner-user 10 network-set test.app 11 10123 0"))
        } finally { apk.delete() }
    }

    @Test fun exportedRecoveryRunsTheBuildThatExportedIt() {
        val apk = Files.createTempFile("cana-debug", ".apk").toFile()
        try {
            CanaPackage.name = "$CANTA_PACKAGE_NAME.debug"
            val record = OperationRecord(id = "network", action = "network", packageName = "test.app", userId = 0, previousState = "{\"appId\":10123,\"networkRule\":0}", changed = true, completed = true)
            val wrappers = "pm() { printf 'path-package=%s\\n' \"\$4\" >&2; printf '%s\\n' ${RestoreScript.quote("package:${apk.absolutePath}")}; }; " +
                "app_process() { printf 'adapter-package=%s\\n' \"\$CANA_PACKAGE\"; };\n"
            val process = ProcessBuilder("sh", "-c", wrappers + RestoreScript.generate(listOf(record))).start()
            val output = process.inputStream.bufferedReader().readText()
            val errors = process.errorStream.bufferedReader().readText()
            assertEquals(output + errors, 0, process.waitFor())
            assertTrue(errors, errors.contains("path-package=$CANTA_PACKAGE_NAME.debug"))
            assertTrue(output, output.contains("adapter-package=$CANTA_PACKAGE_NAME.debug"))
        } finally {
            CanaPackage.name = CANTA_PACKAGE_NAME
            apk.delete()
        }
    }
}
