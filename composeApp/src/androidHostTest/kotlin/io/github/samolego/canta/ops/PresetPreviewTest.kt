package io.github.samolego.canta.ops

import io.github.samolego.canta.data.preset.CantaPresetData
import org.junit.Assert.*
import org.junit.Test

class PresetPreviewTest {
    private val original = CantaPresetData("Original", "", 1, setOf("old.app", "same.app", "missing.app"),
        uuid = "stable-id")

    @Test fun matchingIdentityShowsAddedAndDroppedRemovalTargets() {
        val imported = original.copy(name = "Updated", apps = setOf("new.app", "same.app", "missing.app"))
        val review = PresetPreview.reviewImport(imported, listOf(original), emptyList())
        assertEquals(original, review.previous)
        assertEquals(setOf("new.app"), review.diff.addedRemovals)
        assertEquals(setOf("old.app"), review.diff.removedRemovals)
        assertEquals(original, review.previous) // Building a review never replaces the saved entry.
    }

    @Test fun sameNameWithDifferentIdentityIsANewPreset() {
        val review = PresetPreview.reviewImport(original.copy(uuid = "new-id"), listOf(original), emptyList())
        assertNull(review.previous)
        assertEquals(setOf("old.app", "same.app", "missing.app"), review.diff.addedRemovals)
    }

    @Test fun missingPackagesAndAlreadyRemovedPackagesKeepTheirUser() {
        val preview = PresetPreview.forProfiles(original, listOf(PresetProfileInventory(10,
            installedPackages = setOf("same.app"), knownPackages = setOf("same.app", "old.app"))))
        assertEquals(setOf("missing.app"), preview.single().missingPackages)
        assertEquals(setOf("old.app"), preview.single().alreadyRemovedPackages)
        assertEquals(10, preview.single().userId)
    }

    @Test fun unavailableInventoryCannotBeReportedAsMissingOrSuccessfullyChecked() {
        val preview = PresetPreview.forProfiles(original, listOf(PresetProfileInventory(0)))
        assertFalse(preview.single().inventoryAvailable)
        assertTrue(preview.single().missingPackages.isEmpty())
        assertTrue(preview.single().alreadyRemovedPackages.isEmpty())
    }

    @Test fun reviewCapturesCollectionsBeforeCallerChangesThem() {
        val packages = mutableSetOf("first.app")
        val review = PresetPreview.reviewImport(original.copy(apps = packages), emptyList(), emptyList())
        packages += "unreviewed.app"
        assertEquals(setOf("first.app"), review.preset.apps)
    }
}
