package io.github.samolego.canta.testing

import io.github.samolego.canta.ops.CanaServices
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource

/**
 * Writes a small debloat list, in the UAD format the app downloads, into the app's own list cache
 * before each test, marked as just checked, so tests that need a list run with the device offline.
 * Put it before any rule that starts an activity (`@get:Rule(order = 0)`).
 */
class SeededBloatList(private val json: String = FIXTURE) : ExternalResource() {
    override fun before() = runBlocking { CanaServices.getInstance().bloatList.replaceCached(json) }

    companion object {
        /** Nothing a device test removes is rated Unsafe. */
        const val FIXTURE = """{
            "io.github.jordanwoodson.cana.fixture": {"list": "Misc", "removal": "Recommended",
                "description": "Cana's device test fixture.", "dependencies": [], "neededBy": [], "labels": []},
            "com.android.printspooler": {"list": "Aosp", "removal": "Advanced",
                "description": "Print spooler.", "dependencies": [], "neededBy": [], "labels": []},
            "com.android.packageinstaller": {"list": "Aosp", "removal": "Unsafe",
                "description": "Installs and removes apps.", "dependencies": [], "neededBy": [], "labels": []}
        }"""
    }
}
