package io.github.samolego.canta.ops

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.ConnectivityManager
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.data.FileAppStorage
import io.github.samolego.canta.data.bloat.BloatListSource
import io.github.samolego.canta.util.BloatListRepository
import io.github.samolego.canta.util.BloatListUnavailableException
import io.github.samolego.canta.util.RemovalRecommendation
import io.github.samolego.canta.screenshots.FixturePackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Cana bundles no debloat list. These cover the first start with and without a network, an update
 * that already has a list on disk, and a list that earlier versions converted from the Android
 * Debloat List archive. [REMOVED] is a system app removed for the user, as on the Removed tab.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [FixturePackageManager::class])
class BloatListFirstStartTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val server = MockWebServer()
    private val list = """{"$APP":{"list":"Oem","removal":"Recommended","description":"Fixture"}}"""
    private lateinit var settings: CantaSettings
    private lateinit var url: String

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server.start()
        url = server.url("/uad_lists.json").toString()
        settings = CantaSettings(FileAppStorage(File(context.filesDir, "datastore/app_settings.pb")))
        runBlocking { settings.setBloatListUrl(url) }
        FixturePackageManager.removed = setOf(REMOVED)
        for (name in listOf(APP, REMOVED)) shadowOf(context.packageManager).installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply {
                packageName = name
                flags = ApplicationInfo.FLAG_INSTALLED or ApplicationInfo.FLAG_SYSTEM
            }
        })
    }

    @After fun tearDown() {
        FixturePackageManager.removed = emptySet()
        server.shutdown()
        Dispatchers.resetMain()
    }

    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    @Suppress("DEPRECATION") private val network = connectivity.activeNetworkInfo

    private fun online(connected: Boolean) {
        shadowOf(connectivity).apply {
            setActiveNetworkInfo(if (connected) network else null)
            setDefaultNetworkActive(connected)
        }
    }

    private fun cacheFile() = File(context.filesDir, "uad-" + MessageDigest.getInstance("SHA-256")
        .digest(BloatListSource.effectiveUrl(url).toByteArray()).joinToString("") { "%02x".format(it) } + ".json")

    private fun inventory(lists: BloatListRepository) =
        InventoryRepository(context, CoroutineScope(SupervisorJob() + Dispatchers.Main), lists)

    private fun rating(state: InventoryState) = state.apps.single { it.packageName == APP }.bloatData?.removal

    @Test fun firstStartWithNetworkDownloadsTheListAndRatesApps() = runBlocking {
        server.enqueue(MockResponse().setBody(list))
        // Even with automatic updates off, a missing list is downloaded.
        settings.setAutoUpdateBloatList(false)
        val lists = BloatListRepository(context, settings)
        assertNull(lists.cached())
        val inventory = inventory(lists)
        inventory.refresh(0)
        val state = inventory.state(0)
        assertNull(state.error)
        assertEquals(RemovalRecommendation.RECOMMENDED, rating(state))
        assertEquals(1, server.requestCount)
        assertEquals(RemovalRecommendation.RECOMMENDED, lists.guidance(url)[APP]?.removal)
    }

    @Test fun firstStartOfflineListsOnlyRemovedAppsThenRecoversOnRetry() = runBlocking {
        online(false)
        val lists = BloatListRepository(context, settings)
        val inventory = inventory(lists)
        inventory.refresh(0)
        val offline = inventory.state(0)
        // The Installed tab shows "Apps unavailable"; the Removed tab lists removed apps, unrated, so
        // they can be restored without a download.
        assertNotNull(offline.error)
        assertTrue(offline.loaded)
        assertEquals(listOf(REMOVED), offline.apps.map { it.packageName })
        assertTrue(offline.apps.single().isUninstalled)
        assertNull(offline.apps.single().bloatData)
        // Safety checks refuse to run without a list.
        assertThrows(BloatListUnavailableException::class.java) { runBlocking { lists.guidance(url) } }

        online(true)
        server.enqueue(MockResponse().setBody(list))
        inventory.refresh(0)
        val recovered = inventory.state(0)
        assertNull(recovered.error)
        assertEquals(RemovalRecommendation.RECOMMENDED, rating(recovered))
        assertTrue(recovered.apps.map { it.packageName }.containsAll(listOf(APP, REMOVED)))
        assertEquals(RemovalRecommendation.RECOMMENDED, lists.guidance(url)[APP]?.removal)
    }

    @Test fun failedFirstDownloadIsRetriedAtOnce() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody(list))
        val lists = BloatListRepository(context, settings)
        val inventory = inventory(lists)
        inventory.refresh(0)
        assertNotNull(inventory.state(0).error)
        // The daily limit on failed checks does not apply while there is no list.
        inventory.refresh(0)
        assertNull(inventory.state(0).error)
        assertEquals(RemovalRecommendation.RECOMMENDED, rating(inventory.state(0)))
        assertEquals(2, server.requestCount)
    }

    @Test fun updateKeepsTheCachedListOffline() = runBlocking {
        cacheFile().writeText(list)
        online(false)
        val lists = BloatListRepository(context, settings)
        val inventory = inventory(lists)
        inventory.refresh(0)
        assertNull(inventory.state(0).error)
        assertEquals(RemovalRecommendation.RECOMMENDED, rating(inventory.state(0)))
        assertEquals(RemovalRecommendation.RECOMMENDED, lists.guidance(url)[APP]?.removal)
        assertEquals(0, server.requestCount)
    }

    @Test fun listConvertedFromTheArchiveStaysInUseUntilADownloadReplacesIt() = runBlocking {
        cacheFile().writeText("""{"$APP":{"list":"Oem","removal":"Unsafe","description":"",
            "source":"Android Debloat List (MuntashirAkon)"}}""")
        // Last checked long ago: the list is stale and refetched, as any stale cache is.
        settings.setBloatCacheMetadata(BloatListSource.effectiveUrl(url), "\"adl\"", 0L)
        val lists = BloatListRepository(context, settings)
        assertNotNull(lists.cached())

        online(false)
        val inventory = inventory(lists)
        inventory.refresh(0)
        assertNull(inventory.state(0).error)
        assertEquals(RemovalRecommendation.UNSAFE, rating(inventory.state(0)))
        assertEquals(RemovalRecommendation.UNSAFE, lists.guidance(url)[APP]?.removal)

        online(true)
        server.enqueue(MockResponse().setBody(list))
        inventory.refresh(0)
        assertNull(inventory.state(0).error)
        assertEquals(RemovalRecommendation.RECOMMENDED, rating(inventory.state(0)))
        assertEquals("\"adl\"", server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("If-None-Match"))
    }

    @Test fun listServedAsZipLeavesNoList() = runBlocking {
        server.enqueue(MockResponse().setBody(okio.Buffer().write(byteArrayOf(0x50, 0x4b, 3, 4, 0, 0)))
            .setHeader("Content-Type", "application/zip"))
        val lists = BloatListRepository(context, settings)
        val inventory = inventory(lists)
        inventory.refresh(0)
        assertNotNull(inventory.state(0).error)
        assertTrue(inventory.state(0).apps.all { it.isUninstalled })
        assertFalse(cacheFile().exists())
    }

    private companion object {
        const val APP = "com.example.bloat"
        const val REMOVED = "com.example.removed"
    }
}
