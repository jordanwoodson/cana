package io.github.samolego.canta.ops

import android.content.Context
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.data.FileAppStorage
import io.github.samolego.canta.util.BloatListRepository
import io.github.samolego.canta.util.RemovalRecommendation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** A list refreshed while the safety check is reading the previous one must reach the next check. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BloatListGuidanceRefreshTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun list(removal: String) = """{"$APP":{"list":"Oem","removal":"$removal","description":"Fixture"}}"""

    @Test fun aListRefreshedWhileGuidanceIsReadIsUsedByTheNextCheck() = runBlocking {
        val settings = CantaSettings(FileAppStorage(File(context.filesDir, "datastore/app_settings.pb")))
        settings.setBloatListUrl("https://example.invalid/uad_lists.json")
        val lists = BloatListRepository(context, settings)
        lists.replaceCached(list("Recommended"))
        val url = settings.snapshot().bloatListUrl
        var refreshed = false
        lists.afterGuidanceRead = {
            if (!refreshed) { refreshed = true; lists.replaceCached(list("Unsafe")) }
        }
        // The first check still sees the list it read; the refresh landed after that read.
        assertEquals(RemovalRecommendation.RECOMMENDED, lists.guidance(url).getValue(APP).removal)
        assertEquals(RemovalRecommendation.UNSAFE, lists.guidance(url).getValue(APP).removal)
    }

    private companion object {
        const val APP = "com.example.rated"
    }
}
