package io.github.samolego.canta.util

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class BloatListClientTest {
    private val downloaded = """{"com.example":{"list":"Google","removal":"Recommended"}}"""
    private val convertedArchive = """{"com.example.browser":{"list":"Misc","removal":"Recommended","description":"",
        "source":"Android Debloat List (MuntashirAkon)"}}"""

    @Test fun downloadUsesEtagThenKeepsCacheOnNotModified() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(downloaded).setHeader("ETag", "\"v1\""))
            server.enqueue(MockResponse().setResponseCode(304).setHeader("ETag", "\"v1\""))
            val dir = Files.createTempDirectory("uad-test").toFile()
            try {
                val cache = BloatListCache(dir.resolve("list.json"))
                val client = BloatListClient()
                val url = server.url("/list").toString()
                val first = cache.refresh(client, url, "")
                assertTrue(first.data.has("com.example"))
                assertEquals("\"v1\"", first.etag)
                val modified = dir.resolve("list.json").lastModified()
                val second = cache.refresh(client, url, first.etag)
                assertTrue(second.data.has("com.example"))
                assertEquals(modified, dir.resolve("list.json").lastModified())
                assertNull(server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("If-None-Match"))
                assertEquals("\"v1\"", server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("If-None-Match"))
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun missingAndCorruptCachesAreNoListButConvertedCachesAreKept() {
        val dir = Files.createTempDirectory("uad-test").toFile()
        try {
            val file = dir.resolve("list.json")
            val cache = BloatListCache(file)
            assertNull(cache.load())
            file.writeText("{broken")
            assertNull(cache.load())
            // Earlier versions cached the Android Debloat List archive in this form; it stays in use.
            file.writeText(convertedArchive)
            assertTrue(cache.load()!!.has("com.example.browser"))
            file.writeText(downloaded)
            assertTrue(cache.load()!!.has("com.example"))
        } finally { dir.deleteRecursively() }
    }

    @Test fun convertedArchiveCacheIsKeptUntilAListDownloads() {
        MockWebServer().use { server ->
            // The archive URL still serves a zip, which is not a list: the converted cache stays.
            server.enqueue(MockResponse().setBody(okio.Buffer().write(byteArrayOf(0x50, 0x4b, 3, 4, 0, 0))))
            server.enqueue(MockResponse().setBody(downloaded).setHeader("ETag", "\"v2\""))
            val dir = Files.createTempDirectory("uad-test").toFile()
            try {
                val file = dir.resolve("list.json").apply { writeText(convertedArchive) }
                val cache = BloatListCache(file)
                val url = server.url("/list").toString()
                assertThrows(Exception::class.java) { cache.refresh(BloatListClient(), url, "\"adl-v1\"") }
                assertTrue(cache.load()!!.has("com.example.browser"))
                val updated = cache.refresh(BloatListClient(), url, "\"adl-v1\"")
                assertTrue(updated.data.has("com.example"))
                assertEquals("\"adl-v1\"", server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("If-None-Match"))
                assertTrue(cache.load()!!.has("com.example"))
                assertFalse(cache.load()!!.has("com.example.browser"))
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun invalidDownloadCannotReplaceGoodCache() {
        for (body in listOf("{broken", "{}", """{"error":"not a list"}""")) {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setBody(body))
                val dir = Files.createTempDirectory("uad-test").toFile()
                try {
                    val file = dir.resolve("list.json").apply { writeText(downloaded) }
                    val cache = BloatListCache(file)
                    assertThrows(Exception::class.java) {
                        cache.refresh(BloatListClient(), server.url("/list").toString(), "")
                    }
                    assertEquals(downloaded, file.readText())
                } finally { dir.deleteRecursively() }
            }
        }
    }

    @Test fun lostCacheDoesNotSendStaleEtag() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            val dir = Files.createTempDirectory("uad-test").toFile()
            try {
                val cache = BloatListCache(dir.resolve("list.json"))
                assertThrows(Exception::class.java) {
                    cache.refresh(BloatListClient(), server.url("/list").toString(), "\"old\"")
                }
                assertNull(server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("If-None-Match"))
                assertNull(cache.load())
            } finally { dir.deleteRecursively() }
        }
    }

    @Test fun delayedResponseIsBoundedByReadTimeout() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(downloaded).setBodyDelay(300, TimeUnit.MILLISECONDS))
            assertThrows(java.net.SocketTimeoutException::class.java) {
                BloatListClient(readTimeoutMs = 50).fetch(server.url("/list").toString(), "")
            }
        }
    }

    @Test fun zipArchivesAreNotListsAndCannotReplaceTheCache() {
        MockWebServer().use { server ->
            val zip = java.io.ByteArrayOutputStream().also { bytes ->
                java.util.zip.ZipOutputStream(bytes).use { it.putNextEntry(java.util.zip.ZipEntry("google.json")); it.write("[]".toByteArray()) }
            }.toByteArray()
            server.enqueue(MockResponse().setBody(okio.Buffer().write(zip)).setHeader("Content-Type", "application/zip"))
            val dir = Files.createTempDirectory("uad-test").toFile()
            try {
                val file = dir.resolve("list.json").apply { writeText(downloaded) }
                assertThrows(Exception::class.java) {
                    BloatListCache(file).refresh(BloatListClient(), server.url("/master.zip").toString(), "")
                }
                assertEquals("application/json", server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("Accept"))
                assertEquals(downloaded, file.readText())
            } finally { dir.deleteRecursively() }
        }
    }
}
