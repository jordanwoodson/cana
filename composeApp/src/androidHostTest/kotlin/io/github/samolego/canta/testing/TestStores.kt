package io.github.samolego.canta.testing

import io.github.samolego.canta.data.FileAppStorage
import io.github.samolego.canta.data.store.CorruptionException
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.data.store.StoreMigration
import io.github.samolego.canta.data.store.StoreSerializer
import java.io.File

/** A store on [produceFile], as the app opens its stores (atomic file writes). */
fun <T> testStore(
    serializer: StoreSerializer<T>,
    corruptionHandler: ((CorruptionException) -> T)? = null,
    migrations: List<StoreMigration<T>> = emptyList(),
    produceFile: () -> File,
): DurableStore<T> = DurableStore(FileAppStorage(produceFile()), serializer, corruptionHandler, migrations)
