package io.github.samolego.canta.data.store

import io.github.samolego.canta.data.AppBlobStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Stored bytes that can't be decoded; the bytes stay on disk untouched. */
class CorruptionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Encodes and decodes one stored value; [decode] throws [CorruptionException] for unreadable bytes. */
interface StoreSerializer<T> {
    val defaultValue: T
    fun decode(bytes: ByteArray): T
    fun encode(value: T): ByteArray
}

/** Upgrades a value read from older releases, like a DataStore migration. */
interface StoreMigration<T> {
    suspend fun shouldMigrate(current: T): Boolean
    suspend fun migrate(current: T): T
}

/**
 * One durable value with Jetpack DataStore's guarantees, on [AppBlobStorage]:
 * it is read lazily, [updateData] runs one transaction at a time and only
 * publishes a value once it is written, and a failed write throws.
 *
 * Unreadable stored data makes [data] and [updateData] throw
 * [CorruptionException] and leaves the file as it is, unless
 * [corruptionHandler] supplies a replacement, which is then written.
 * Missing data reads as [StoreSerializer.defaultValue].
 */
class DurableStore<T>(
    private val storage: AppBlobStorage,
    private val serializer: StoreSerializer<T>,
    private val corruptionHandler: ((CorruptionException) -> T)? = null,
    private val migrations: List<StoreMigration<T>> = emptyList(),
) {
    private val mutex = Mutex()
    private val current = MutableStateFlow<T?>(null)
    private var failure: CorruptionException? = null

    /** The current value, then every committed update. Throws if the stored value is unreadable. */
    val data: Flow<T> = flow {
        ensureLoaded()
        emitAll(current.filterNotNull())
    }

    /** Applies [transform] atomically; returns the written value. Throws when it can't be read or written. */
    suspend fun updateData(transform: suspend (T) -> T): T = mutex.withLock {
        val before = loadLocked()
        val after = transform(before)
        if (after != before) {
            write(after)
            current.value = after
        }
        after
    }

    private suspend fun ensureLoaded() {
        if (current.value != null) return
        mutex.withLock { loadLocked() }
    }

    private suspend fun write(value: T) = storage.write(serializer.encode(value))

    private suspend fun loadLocked(): T {
        current.value?.let { return it }
        failure?.let { throw it }
        // A read error (unlike unreadable content) is retried by the next caller.
        val bytes = withContext(Dispatchers.IO) { storage.read() }
        var value = try {
            if (bytes == null) serializer.defaultValue else serializer.decode(bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val corruption = e as? CorruptionException ?: CorruptionException("Unreadable stored data", e)
            val handler = corruptionHandler
            if (handler == null) {
                failure = corruption
                throw corruption
            }
            handler(corruption).also { write(it) }
        }
        for (migration in migrations) {
            if (migration.shouldMigrate(value)) {
                value = migration.migrate(value)
                write(value)
            }
        }
        current.value = value
        return value
    }
}
