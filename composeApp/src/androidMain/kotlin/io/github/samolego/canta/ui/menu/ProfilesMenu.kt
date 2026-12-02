package io.github.samolego.canta.ui.menu

import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SupervisedUserCircle
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.ops.CanaServices
import io.github.samolego.canta.ops.ProfileNaming
import io.github.samolego.canta.util.apps.UserProfile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue

@Composable
fun ProfilesMenu(
    showMenu: Boolean,
    profiles: List<UserProfile>,
    selectedUserId: Int,
    onSelect: (UserProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    DropdownMenu(
        expanded = showMenu,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 200.dp, max = 320.dp)
    ) {
        profiles.forEach { profile ->
            DropdownMenuItem(
                text = {
                    Column {
                        Text(profile.displayName())
                        if (profile.blocksShell) {
                            Text(
                                stringResource(Res.string.profile_blocks_shell),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (profile.blocksUninstall) {
                            Text(
                                stringResource(Res.string.profile_blocks_uninstall),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                leadingIcon = { Icon(profile.icon(), contentDescription = null) },
                trailingIcon = {
                    if (profile.id == selectedUserId) {
                        Icon(Icons.Default.Check, contentDescription = null)
                    }
                },
                onClick = {
                    onSelect(profile)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun UserProfile.displayName(): String {
    return ProfileNaming.label(kind, name, id, UserProfile.currentUserId, profileLabels())
}

@Composable
fun profileName(userId: Int): String {
    val profiles by CanaServices.getInstance().profiles.profiles.collectAsStateWithLifecycle()
    val entry = profiles.firstOrNull { it.id == userId }
    return ProfileNaming.label(entry?.kind, entry?.name, userId, UserProfile.currentUserId, profileLabels())
}

@Composable
private fun profileLabels(): ProfileNaming.Labels {
    val resources = LocalResources.current
    return ProfileNaming.Labels(
        personal = stringResource(Res.string.profile_personal),
        work = stringResource(Res.string.profile_work),
        clone = stringResource(Res.string.profile_clone),
        privateProfile = stringResource(Res.string.profile_private),
        user = stringResource(Res.string.profile_user),
        other = stringResource(Res.string.profile_other),
        fallbackUser = stringResource(Res.string.profile_fallback_user, FALLBACK_ID).let { template ->
            { id: Int -> template.replace(FALLBACK_ID, id.toString()) }
        },
    )
}

fun UserProfile.icon(): ImageVector {
    return when (kind) {
        UserProfile.Kind.PERSONAL -> Icons.Default.Person
        UserProfile.Kind.WORK -> Icons.Default.Work
        UserProfile.Kind.CLONE -> Icons.Default.ContentCopy
        UserProfile.Kind.PRIVATE -> Icons.Default.Lock
        UserProfile.Kind.USER -> Icons.Default.AccountCircle
        UserProfile.Kind.OTHER -> Icons.Default.SupervisedUserCircle
    }
}

/** Stands in for the profile id while the localized template is resolved. */
private const val FALLBACK_ID = "\u0000"
