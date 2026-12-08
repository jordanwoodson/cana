package io.github.samolego.canta.ui.component

import androidx.compose.runtime.Composable
import io.github.samolego.canta.generated.resources.Res
import io.github.samolego.canta.generated.resources.other_profile_label
import io.github.samolego.canta.util.apps.UserProfile
import org.jetbrains.compose.resources.stringResource

/**
 * Cana manages only the profile it runs in. Records that older versions made for another profile
 * are still shown, labelled with this; null for Cana's own profile.
 */
@Composable
fun otherProfileLabel(userId: Int): String? =
    if (userId == UserProfile.currentUserId) null else stringResource(Res.string.other_profile_label, userId)

/** [text], followed by [otherProfileLabel] when [userId] is another profile. */
@Composable
fun withOtherProfile(text: String, userId: Int): String =
    otherProfileLabel(userId)?.let { "$text · $it" } ?: text
