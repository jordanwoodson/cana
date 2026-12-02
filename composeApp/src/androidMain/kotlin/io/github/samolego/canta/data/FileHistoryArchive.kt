package io.github.samolego.canta.data

import io.github.samolego.canta.data.proto.OperationHistory
import io.github.samolego.canta.data.proto.OperationRecord
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import java.io.File
import java.security.MessageDigest

/**
 * Cold history segments as `<sha256 of ids>.pb` files in [directory], each an
 * [OperationHistory] holding only records; written by the 3.2.2-based releases too.
 */
@OptIn(ExperimentalSerializationApi::class)
class FileHistoryArchive(private val directory: File) : HistoryArchive {
    private val lock = Any()

    override fun append(records: List<OperationRecord>) = synchronized(lock) {
        if (records.isEmpty()) return
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create history archive" }
        val key = MessageDigest.getInstance("SHA-256").digest(records.joinToString("\n") { it.id }.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val target = File(directory, "$key.pb")
        if (target.isFile) return // A retried transaction must not duplicate an archive segment.
        val temporary = File.createTempFile("history-", ".tmp", directory)
        try {
            temporary.outputStream().use { stream ->
                stream.write(ProtoBuf.encodeToByteArray(OperationHistory.serializer(), OperationHistory(records = records)))
                stream.fd.sync()
            }
            check(temporary.renameTo(target)) { "Cannot persist history archive" }
        } finally { temporary.delete() }
    }

    override fun read(): List<OperationRecord> = synchronized(lock) {
        directory.listFiles().orEmpty()
            .filter { it.extension == "pb" }
            .flatMap { file -> ProtoBuf.decodeFromByteArray(OperationHistory.serializer(), file.readBytes()).records }
            .distinctBy { it.id }.sortedBy { it.sequenceNumber }
    }
}
