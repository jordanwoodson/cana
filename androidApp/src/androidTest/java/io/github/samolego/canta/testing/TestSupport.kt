package io.github.samolego.canta.testing

import io.github.samolego.canta.data.FileAppStorage
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.data.store.StoreSerializer
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.io.File

/** A string as the UI shows it in the device's locale. */
fun str(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

/** A store on [produceFile], as the app opens its stores (atomic file writes). */
fun <T> testStore(
    serializer: StoreSerializer<T>,
    produceFile: () -> File,
): DurableStore<T> = DurableStore(FileAppStorage(produceFile()), serializer)
