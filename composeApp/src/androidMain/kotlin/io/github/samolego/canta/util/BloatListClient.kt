package io.github.samolego.canta.util

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

internal const val MAX_BLOAT_LIST_BYTES = 10 * 1024 * 1024

internal class BloatListClient(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
) {
    data class Response(val data: JSONObject?, val etag: String)

    fun fetch(url: String, etag: String): Response {
        val address = URL(url)
        require(address.protocol in setOf("https", "http")) { "List URL must use HTTP or HTTPS" }
        val connection = address.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            if (etag.isNotEmpty()) connection.setRequestProperty("If-None-Match", etag)
            val receivedEtag = connection.getHeaderField("ETag")
            return when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> Response(null, receivedEtag ?: etag)
                HttpURLConnection.HTTP_OK -> {
                    val bytes = connection.inputStream.use { it.readBloatBytes() }
                    Response(parseBloatList(bytes.toString(Charsets.UTF_8)), receivedEtag.orEmpty())
                }
                else -> throw IOException("Bloat list request failed: HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }
}

internal fun parseBloatList(text: String): JSONObject {
    val json = JSONObject(text)
    require(json.length() > 0) { "Bloat list is empty" }
    for (key in json.keys()) {
        require(json.optJSONObject(key) != null) { "Invalid bloat list entry: $key" }
    }
    return json
}

/** Bound the downloaded file. */
internal fun InputStream.readBloatBytes(limit: Int = MAX_BLOAT_LIST_BYTES): ByteArray {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val size = read(buffer)
        if (size == -1) break
        require(bytes.size() + size <= limit) { "Bloat list exceeds 10 MB" }
        bytes.write(buffer, 0, size)
    }
    return bytes.toByteArray()
}

/** The downloaded list for one URL. Cana bundles no list, so until the first download there is none. */
internal class BloatListCache(private val file: File) {
    data class Updated(val data: JSONObject, val etag: String)

    /**
     * The cached list, or null when it was never downloaded or is unreadable. A list that earlier
     * versions converted from the Android Debloat List archive is in the same format and stays in use
     * until a download replaces it.
     */
    fun load(): JSONObject? {
        if (!file.isFile) return null
        return try { parseBloatList(file.readText()) } catch (_: Exception) { null }
    }

    fun refresh(client: BloatListClient, url: String, etag: String): Updated {
        val current = load()
        val response = client.fetch(url, if (current != null) etag else "")
        val data = response.data
            ?: return Updated(checkNotNull(current) { "Server returned 304 without a valid cached list" }, response.etag)
        store(data)
        return Updated(data, response.etag)
    }

    fun store(data: JSONObject) {
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        try {
            temporary.writeText(data.toString())
            check(temporary.renameTo(file)) { "Could not replace bloat list cache" }
        } finally {
            temporary.delete()
        }
    }
}
