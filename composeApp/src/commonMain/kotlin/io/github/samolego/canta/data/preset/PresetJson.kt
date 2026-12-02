package io.github.samolego.canta.data.preset

import io.github.samolego.canta.packages.isValidPackageName
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.time.Instant

@OptIn(ExperimentalSerializationApi::class)
private val presetJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

/**
 * Presets shared as JSON files. Imports are untrusted: package names end up
 * in shell commands, so anything malformed rejects the whole file.
 */
object PresetJson {
    fun encode(preset: CantaPresetData): String = presetJson.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("name", preset.name)
        put("description", preset.description)
        put("createdDate", preset.createdDate)
        put("version", preset.version)
        put("apps", JsonArray(preset.apps.map(::JsonPrimitive)))
        if (preset.uuid.isNotBlank()) put("uuid", preset.uuid)
        preset.profileKind?.let { put("profileKind", it) }
        if (preset.lockdown.isNotEmpty()) put("lockdown", buildJsonArray {
            preset.lockdown.forEach { entry -> add(buildJsonObject {
                put("packageName", entry.packageName)
                put("revokePermissions", entry.revokePermissions)
                put("restrictBackground", entry.restrictBackground)
                put("denyMetered", entry.denyMetered)
                put("blockNetwork", entry.blockNetwork)
            }) }
        })
    })

    /** Reads a preset; throws [IllegalArgumentException] (or a JSON error) when it isn't a valid one. */
    fun decode(value: String): CantaPresetData {
        require(value.length <= 2_000_000)
        val json = Json.parseToJsonElement(value).jsonObject
        val apps = requireNotNull(json["apps"]) { "No apps" }.jsonArray
        require(apps.size <= 5000)
        fun packageName(name: String): String {
            require(name.length <= 256 && isValidPackageName(name)) { "Invalid package name" }
            return name
        }
        // Current files list names; older ones list {"packageName": ...} objects.
        val removed = apps.map { entry ->
            packageName(if (entry is JsonObject) entry.string("packageName")!! else entry.text()!!)
        }.toSet()
        val lockdown = (json["lockdown"]?.takeUnless { it is JsonNull }?.jsonArray ?: JsonArray(emptyList()))
        require(lockdown.size <= 5000)
        val settings = lockdown.map { element -> element.jsonObject.let {
            LockdownSettings(packageName(it.string("packageName")!!), it.flag("revokePermissions"),
                it.flag("restrictBackground"), it.flag("denyMetered"), it.flag("blockNetwork"))
        } }
        require(settings.map { it.packageName }.distinct().size == settings.size)
        require(settings.none { it.packageName in removed }) { "A removed app cannot also be locked down" }
        return CantaPresetData(
            name = json.string("name")!!.also { require(it.isNotBlank() && it.length <= 256) },
            description = json.string("description") ?: "",
            createdDate = (json["createdDate"] as? JsonPrimitive)?.let { it.longOrNull ?: it.content.toLongOrNull() } ?: 0,
            apps = removed,
            version = json.string("version") ?: "1.0",
            uuid = json.string("uuid")?.takeIf { it.isNotBlank() }
                ?.also { require(it.length <= 128 && Regex("[A-Za-z0-9_-]+").matches(it)) }
                ?: generateUuid(),
            lockdown = settings,
            profileKind = json.string("profileKind")?.takeIf { it.isNotBlank() }
                ?.also { require(it.length <= 64 && Regex("[A-Z_]+").matches(it)) },
        )
    }

    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.string(key: String): String? = get(key)?.let { element ->
        if (element is JsonNull) null else requireNotNull(element.text()) { "$key must be text" }
    }
    private fun JsonObject.flag(key: String): Boolean = (get(key) as? JsonPrimitive)?.booleanOrNull ?: false
}

private val PRESET_DATE_FORMAT = LocalDateTime.Format {
    monthName(MonthNames.ENGLISH_ABBREVIATED); char(' '); day(); chars(", "); year()
    char(' '); hour(); char(':'); minute()
}

/**
 * Formats a preset's creation time in the device's time zone, e.g.
 * `Sep 29, 2026 13:07`. Month names are English: common code has no
 * locale-aware date formatter.
 */
fun formatPresetDate(timestamp: Long): String =
    PRESET_DATE_FORMAT.format(
        Instant.fromEpochMilliseconds(timestamp).toLocalDateTime(TimeZone.currentSystemDefault())
    )
