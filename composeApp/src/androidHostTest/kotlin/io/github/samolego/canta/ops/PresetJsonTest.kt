package io.github.samolego.canta.ops

import io.github.samolego.canta.data.preset.*
import io.github.samolego.canta.util.*
import org.junit.Assert.*
import org.junit.Test

class PresetJsonTest {
    @Test fun exportedIdentityAllowsAnImportedRevisionToMatchTheExistingPreset() {
        val preset = CantaPresetData("Original", "", 1, setOf("remove.me"),
            uuid = "84809721-5876-4efe-a1b0-2c5124242500")
        val restored = PresetJson.decode(PresetJson.encode(preset))
        assertEquals(preset.uuid, restored.uuid)
    }

    @Test fun legacyImportsWithoutIdentityStillReceiveAnIdentity() {
        val restored = PresetJson.decode("{\"name\":\"Legacy\",\"apps\":[]}")
        assertTrue(restored.uuid.isNotBlank())
    }
    @Test fun importsThatCarryAProfileKindLoadAsOrdinaryPresetsAndDropIt() {
        for (kind in listOf("\"WORK\"", "\"PERSONAL\"", "\"work\"", "\"FUTURE_PROFILE\"", "\"\"", "null")) {
            val imported = PresetJson.decode("{\"name\":\"Profile\",\"description\":\"\",\"createdDate\":1," +
                "\"apps\":[\"test.app\"],\"uuid\":\"profile-id\",\"profileKind\":$kind}")
            assertEquals(CantaPresetData("Profile", "", 1, setOf("test.app"), imported.version, "profile-id"), imported)
            assertFalse(PresetJson.encode(imported).contains("profileKind"))
            val review = PresetPreview.reviewImport(imported, emptyList(), listOf(PresetProfileInventory(0,
                installedPackages = emptySet(), knownPackages = setOf("test.app"))))
            assertEquals(setOf("test.app"), review.diff.addedRemovals)
            assertEquals(setOf("test.app"), review.profiles.single().alreadyRemovedPackages)
        }
    }
    @Test fun oldStringAndObjectArraysKeepUninstalledAndOtherProfilePackages() {
        for (apps in listOf("[\"other.profile.app\"]", "[{\"packageName\":\"other.profile.app\"}]")) {
            val preset = PresetJson.decode("{\"name\":\"Old\",\"description\":\"\",\"createdDate\":1,\"apps\":$apps}")
            assertEquals(setOf("other.profile.app"), preset.apps)
            assertEquals("1.0", preset.version)
        }
    }
    @Test fun olderPrivacyLockdownImportsIgnoredAndIsNotExported() {
        val older = "{\"name\":\"Privacy\",\"apps\":[\"remove.me\"],\"uuid\":\"older-id\",\"lockdown\":" +
            "[{\"packageName\":\"keep.me\",\"revokePermissions\":true,\"restrictBackground\":true," +
            "\"denyMetered\":true,\"blockNetwork\":true},{\"packageName\":\"remove.me\",\"blockNetwork\":true}]}"
        val imported = PresetJson.decode(older)
        assertEquals(CantaPresetData("Privacy", "", 0, setOf("remove.me"), "1.0", "older-id"), imported)
        val exported = PresetJson.encode(imported)
        assertFalse(exported.contains("lockdown"))
        assertEquals(imported, PresetJson.decode(exported))
    }
    @Test fun malformedPackageNamesAreRefused() {
        assertTrue(runCatching { PresetJson.decode("{\"name\":\"x\",\"apps\":[\"bad name\"]}") }.isFailure)
    }
}
