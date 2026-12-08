package io.github.samolego.canta.ops

import android.content.pm.PackageManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import rikka.shizuku.Shizuku
import java.util.UUID

class ManagementDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val services get() = CanaServices.getInstance()
    private val pkg = "io.github.jordanwoodson.cana.fixture"
    @Before fun ready() = runBlocking {
        check(Build.HARDWARE in setOf("ranchu", "goldfish"))
        withTimeout(30_000) { while (!Shizuku.pingBinder()) delay(100) }
        assertEquals(PackageManager.PERMISSION_GRANTED, Shizuku.checkSelfPermission())
    }
    @Test fun batchUndoUsesCapturedUser() = runBlocking {
        val peerEnabled = services.packageOps.getPackageInfo(pkg, 0)!!.applicationInfo!!.enabled
        val batch = UUID.randomUUID().toString()
        assertTrue(services.packageOps.setEnabled(pkg, 10, false, batchId = batch).success)
        val captured = services.undo.lastBatch()
        assertEquals(listOf("disable"), captured.map { it.action })
        assertTrue(captured.all { it.userId == 10 && it.batchId == batch })
        assertEquals(peerEnabled, services.packageOps.getPackageInfo(pkg, 0)!!.applicationInfo!!.enabled)
        val undo = services.undo.undo(captured)
        assertEquals(undo.toString(), 0, undo.failureCount)
        assertEquals(1, undo.successCount)
        assertTrue(services.packageOps.getPackageInfo(pkg, 10)!!.applicationInfo!!.enabled)
        assertEquals(1, services.undo.undo(captured).skippedCount)
    }
    @Test fun usageDataIsAvailableOnlyForTheCallingProfile() = runBlocking {
        services.selfGrants.grantMissing()
        assertNotNull(UsageRepository(context).lastUsed(0))
        assertNull(UsageRepository(context).lastUsed(10))
    }
}
