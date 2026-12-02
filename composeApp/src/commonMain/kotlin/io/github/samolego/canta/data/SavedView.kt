package io.github.samolego.canta.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A named search, filter and sort of the app list, optionally for one profile. */
data class SavedView(
    val id: String,
    val name: String,
    val userId: Int?,
    val query: String,
    val filterIds: Set<String>,
    val onlySystem: Boolean,
    val sort: String,
    val packages: Set<String> = emptySet(),
) {
    fun appliesTo(user: Int) = userId == null || userId == user
}

/** Saved views as stored since schema 1: `{"schema":1,"views":[...]}`. */
object SavedViewJson {
    fun encode(views: List<SavedView>): String = buildJsonObject {
        put("schema", 1)
        put("views", buildJsonArray {
            views.forEach { view -> add(buildJsonObject {
                put("id", view.id); put("name", view.name)
                put("user", view.userId?.let(::JsonPrimitive) ?: JsonNull)
                put("query", view.query)
                put("filters", JsonArray(view.filterIds.sorted().map(::JsonPrimitive)))
                put("onlySystem", view.onlySystem); put("sort", view.sort)
                put("packages", JsonArray(view.packages.sorted().map(::JsonPrimitive)))
            }) }
        })
    }.toString()

    fun decode(text: String): List<SavedView> = try {
        val json = Json.parseToJsonElement(text).jsonObject
        require(json.getValue("schema").jsonPrimitive.int == 1) { "Unsupported saved views version" }
        json.getValue("views").jsonArray.map { element ->
            val entry = element.jsonObject
            fun string(key: String): String = entry.getValue(key).jsonPrimitive.also { require(it.isString) }.content
            fun strings(key: String): Set<String> = entry.getValue(key).jsonArray.map {
                it.jsonPrimitive.also { value -> require(value.isString) }.content
            }.toSet()
            val user = entry.getValue("user")
            SavedView(string("id"), string("name"), if (user is JsonNull) null else user.jsonPrimitive.int,
                string("query"), strings("filters"), entry.getValue("onlySystem").jsonPrimitive.boolean, string("sort"),
                strings("packages"))
                .also { require(it.id.isNotBlank() && it.name.isNotBlank()) }
        }.also { require(it.map { v -> v.id }.distinct().size == it.size) { "Duplicate saved view" } }
    } catch (e: Exception) { throw IllegalArgumentException("Cannot read saved views", e) }
}

private fun JsonObject.getValue(key: String) = get(key) ?: throw NoSuchElementException("Missing $key")
