package io.github.samolego.canta.data

import io.github.samolego.canta.data.proto.PreferenceMapProto
import io.github.samolego.canta.data.proto.PreferenceValueProto
import io.github.samolego.canta.data.proto.ProtoSerializer
import io.github.samolego.canta.data.store.DurableStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Saved views live in a Jetpack DataStore Preferences file, as in the 3.2.2-based releases. */
val SavedViewsSerializer = ProtoSerializer(PreferenceMapProto.serializer(), PreferenceMapProto(), "saved views")

data class SavedViewsState(val views: List<SavedView> = emptyList(), val loading: Boolean = false, val unavailable: Boolean = false)

class SavedViewStore(private val store: DurableStore<PreferenceMapProto>) {
    private val key = "views"
    private val PreferenceMapProto.views: String? get() = preferences[key]?.string
    private fun PreferenceMapProto.withViews(views: List<SavedView>) =
        copy(preferences = preferences + (key to PreferenceValueProto(string = SavedViewJson.encode(views))))

    val state = store.data.map { prefs ->
        try { SavedViewsState(prefs.views?.let(SavedViewJson::decode).orEmpty()) }
        catch (_: Exception) { SavedViewsState(unavailable = true) }
    }.catch { emit(SavedViewsState(unavailable = true)) }
    suspend fun save(view: SavedView) {
        require(view.name.isNotBlank())
        store.updateData { prefs ->
            // Keep malformed data intact for recovery; never replace it with an empty collection.
            val existing = prefs.views?.let(SavedViewJson::decode).orEmpty()
            prefs.withViews(existing.filterNot { it.id == view.id } + view)
        }
    }
    suspend fun delete(id: String) {
        store.updateData { prefs -> prefs.withViews(prefs.views?.let(SavedViewJson::decode).orEmpty().filterNot { it.id == id }) }
    }
}
