@file:OptIn(ExperimentalSerializationApi::class)

package io.github.samolego.canta.data.proto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.protobuf.ProtoBuf
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * Cana's stores must read and rewrite the files written by its 3.2.2-based
 * releases, which used protobuf-javalite and Jetpack DataStore. The bytes
 * below were written by those releases' generated classes (and by DataStore's
 * own PreferencesProto), with every field set, so each field number and type
 * is checked. Never change a field number in the models.
 */
class CanaProtoCompatibilityTest {

    private fun hex(value: String) = ByteArray(value.length / 2) { value.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun <T> assertCompatible(serializer: KSerializer<T>, golden: String, expected: T) {
        val bytes = hex(golden)
        assertEquals(expected, ProtoBuf.decodeFromByteArray(serializer, bytes))
        assertContentEquals(bytes, ProtoBuf.encodeToByteArray(serializer, expected))
    }

    private fun record(id: String, sequence: Long) = OperationRecord(
        id = id, batchId = "batch-1", timestampMs = 1764680000123L, userId = 10, packageName = "com.example.app",
        action = "uninstall", previousState = """{"installed":true}""", completed = true, success = true,
        resultMessage = "Done \u2713", afterState = """{"installed":false}""", changed = true, undoOf = "orig-1",
        freedBytes = 5_000_000_000L, recoveryComplete = true, outcomeUnknown = true, installerRequestId = "req-9",
        sequenceNumber = sequence, intendedState = """{"installed":false}""",
    )

    private fun block(packageName: String) = NetworkBlock(
        packageName = packageName, userId = 10, appId = 10123, identity = "sig:abc",
        safetyConditions = """{"vpn":false}""", approvals = listOf("a1", "a2"), status = "applied",
        statusMessage = "ok", checkedAtMs = 1764680000999L,
    )

    @Test
    fun settings() = assertCompatible(AppSettingsProto.serializer(), SETTINGS, AppSettingsProto(
        autoUpdateBloatList = true, confirmBeforeUninstall = true, disableRiskDialog = true,
        latestBloatCommitHash = "abc123", bloatListUrl = "https://example.com/list.json",
        commitsUrl = "https://example.com/commits", allowUnsafeUninstalls = true, hideSuccessDialog = true,
        authEnabled = true, bloatEtag = "W/\"etag\"", bloatLastCheckedMs = 1764680000000L, bloatUnmeteredOnly = true,
        bloatCacheUrl = "https://example.com/list.json", trackerListUrl = "https://example.com/trackers.json",
        useDynamicColor = true, listSourceMigrated = true, settingsRecoveryRequired = true,
    ))

    /** proto3 `optional` keeps an empty profile kind apart from an unset one. */
    @Test
    fun presets() = assertCompatible(PresetsListProto.serializer(), PRESETS, PresetsListProto(listOf(
        CantaPresetProto(name = "Work", description = "Debloat \u2713", createdDate = 1764680000000L,
            apps = listOf("com.a", "com.b"), version = "1", uuid = "uuid-1",
            lockdown = listOf(PresetLockdownProto("com.a", revokePermissions = true, restrictBackground = true,
                denyMetered = true, blockNetwork = true)),
            profileKind = "work"),
        CantaPresetProto(name = "Empty kind", profileKind = ""),
        CantaPresetProto(name = "Any"),
    )))

    @Test
    fun history() = assertCompatible(OperationHistory.serializer(), HISTORY, OperationHistory(
        records = listOf(record("r1", 1), record("r2", 2)), installationId = "install-1",
        quarantinedRecords = listOf(record("q1", 0)), archivedCount = 42, nextSequence = 3,
    ))

    @Test
    fun batches() = assertCompatible(PlannedBatches.serializer(), BATCHES, PlannedBatches(listOf(PlannedBatch(
        id = "b1", title = "Uninstall 2 apps", createdMs = 1764680000000L,
        items = listOf(PlannedBatchItem(key = "k1", packageName = "com.a", userId = 10, action = "uninstall",
            status = "done", message = "ok", success = true, skipped = true, freedBytes = 3_000_000_000L)),
        completed = true, stopRequested = true, interrupted = true, reviewAcknowledged = true,
    ))))

    @Test
    fun management() = assertCompatible(ManagementState.serializer(), MANAGEMENT, ManagementState(
        profiles = listOf(ProfileInventory(10, "fp", listOf("com.a", "com.b"), listOf("android"))),
        pending = listOf(OtaPackageChange(10, "com.c", returned = true, fingerprint = "fp2")),
        notifiedChanges = """["x"]""",
    ))

    @Test
    fun privacy() = assertCompatible(PrivacyDesiredState.serializer(), PRIVACY, PrivacyDesiredState(
        networkBlocks = listOf(block("com.a")), meteredBlocks = listOf(block("com.b")), installationId = "install-2",
    ))

    /** Privacy consent records store a single block, Base64-encoded. */
    @Test
    fun networkBlock() = assertCompatible(NetworkBlock.serializer(), NETWORK_BLOCK, block("com.a"))

    /** Saved views live in a Jetpack DataStore Preferences file; other value kinds must survive a rewrite. */
    @Test
    fun preferences() = assertCompatible(PreferenceMapProto.serializer(), PREFERENCES, PreferenceMapProto(linkedMapOf(
        "views" to PreferenceValueProto(string = """{"schema":1}"""),
        "flag" to PreferenceValueProto(boolean = true),
        "count" to PreferenceValueProto(integer = -3),
        "big" to PreferenceValueProto(long = 1L shl 40),
        "ratio" to PreferenceValueProto(float = 1.5f),
        "precise" to PreferenceValueProto(double = 2.25),
        "set" to PreferenceValueProto(stringSet = PreferenceStringSetProto(listOf("a", "b"))),
        "raw" to PreferenceValueProto(bytes = byteArrayOf(1, 2, 3)),
    )))

    @Test
    fun savedViews() = assertCompatible(PreferenceMapProto.serializer(), VIEWS,
        PreferenceMapProto(mapOf("views" to PreferenceValueProto(string = """{"schema":1}"""))))

    private companion object {
        const val SETTINGS =
            "08011001180122066162633132332a1d68747470733a2f2f6578616d706c652e636f6d2f6c6973742e6a736f6e321b68" +
            "747470733a2f2f6578616d706c652e636f6d2f636f6d6d6974733801400148015208572f2265746167225880c4fff8ad" +
            "3360016a1d68747470733a2f2f6578616d706c652e636f6d2f6c6973742e6a736f6e722168747470733a2f2f6578616d" +
            "706c652e636f6d2f747261636b6572732e6a736f6e7801800101880101"
        const val PRESETS =
            "0a4a0a04576f726b120b4465626c6f617420e29c931880c4fff8ad332205636f6d2e612205636f6d2e622a0131320675" +
            "7569642d313a0f0a05636f6d2e6110011801200128014204776f726b0a0e0a0a456d707479206b696e6442000a050a03" +
            "416e79"
        const val HISTORY =
            "0a9f010a027231120762617463682d3118fbc4fff8ad33200a2a0f636f6d2e6578616d706c652e6170703209756e696e" +
            "7374616c6c3a127b22696e7374616c6c6564223a747275657d400148015208446f6e6520e29c935a137b22696e737461" +
            "6c6c6564223a66616c73657d60016a066f7269672d317080e497d01278018001018a01057265712d399001019a01137b" +
            "22696e7374616c6c6564223a66616c73657d0a9f010a027232120762617463682d3118fbc4fff8ad33200a2a0f636f6d" +
            "2e6578616d706c652e6170703209756e696e7374616c6c3a127b22696e7374616c6c6564223a747275657d4001480152" +
            "08446f6e6520e29c935a137b22696e7374616c6c6564223a66616c73657d60016a066f7269672d317080e497d0127801" +
            "8001018a01057265712d399001029a01137b22696e7374616c6c6564223a66616c73657d1209696e7374616c6c2d311a" +
            "9c010a027131120762617463682d3118fbc4fff8ad33200a2a0f636f6d2e6578616d706c652e6170703209756e696e73" +
            "74616c6c3a127b22696e7374616c6c6564223a747275657d400148015208446f6e6520e29c935a137b22696e7374616c" +
            "6c6564223a66616c73657d60016a066f7269672d317080e497d01278018001018a01057265712d399a01137b22696e73" +
            "74616c6c6564223a66616c73657d202a2803"
        const val BATCHES =
            "0a530a0262311210556e696e7374616c6c203220617070731880c4fff8ad33222c0a026b311205636f6d2e61180a2209" +
            "756e696e7374616c6c2a04646f6e6532026f6b380140014880bcc1960b2801300138014001"
        const val MANAGEMENT =
            "0a1d080a120266701a05636f6d2e611a05636f6d2e622207616e64726f69641210080a1205636f6d2e63180122036670" +
            "321a055b2278225d"
        const val PRIVACY =
            "0a400a05636f6d2e61100a188b4f22077369673a6162632a0d7b2276706e223a66616c73657d32026131320261323a07" +
            "6170706c69656442026f6b48e7cbfff8ad3312400a05636f6d2e62100a188b4f22077369673a6162632a0d7b2276706e" +
            "223a66616c73657d32026131320261323a076170706c69656442026f6b48e7cbfff8ad331a09696e7374616c6c2d32"
        const val NETWORK_BLOCK =
            "0a05636f6d2e61100a188b4f22077369673a6162632a0d7b2276706e223a66616c73657d32026131320261323a076170" +
            "706c69656442026f6b48e7cbfff8ad33"
        const val PREFERENCES =
            "0a170a057669657773120e2a0c7b22736368656d61223a317d0a0a0a04666c6167120208010a140a05636f756e74120b" +
            "18fdffffffffffffffff010a0e0a036269671207208080808080200a0e0a05726174696f1205150000c03f0a140a0770" +
            "72656369736512093900000000000002400a0f0a03736574120832060a01610a01620a0c0a0372617712054203010203"
        const val VIEWS =
            "0a170a057669657773120e2a0c7b22736368656d61223a317d"
    }
}
