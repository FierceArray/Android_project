package com.findme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.findme.ui.theme.AppDimens

@Composable
fun RoleSelectionScreen(
    trustRating: String,
    avatarPreset: AvatarPreset = AvatarPreset.DEFAULT_CAT_EARS,
    onRoleSelected: (AppRole) -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AppDimens.paddingLarge)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(AppDimens.radiusMedium))
                    .clickable(onClick = onOpenProfile)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .padding(AppDimens.paddingSmall)
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    UserAvatarBadge(
                        preset = avatarPreset,
                        size = AppDimens.iconTouchTarget
                    )
                }

                Spacer(modifier = Modifier.height(AppDimens.radiusSmall))

                Badge(containerColor = MaterialTheme.colorScheme.onSurface) {
                    Text(
                        text = "⭐ $trustRating",
                        color = MaterialTheme.colorScheme.surface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(AppDimens.paddingExtraLarge))

        Text(
            text = stringResource(R.string.role_headline),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(AppDimens.paddingMedium))

        Text(
            text = stringResource(R.string.role_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(AppDimens.paddingExtraLarge))

        RoleCard(
            title = stringResource(R.string.role_lost_title),
            subtitle = stringResource(R.string.role_lost_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.Inventory2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            onClick = { onRoleSelected(AppRole.LOST_SOMETHING) }
        )

        Spacer(modifier = Modifier.height(AppDimens.paddingLarge))

        RoleCard(
            title = stringResource(R.string.role_found_title),
            subtitle = stringResource(R.string.role_found_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.CardGiftcard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            onClick = { onRoleSelected(AppRole.FOUND_SOMETHING) }
        )

        Spacer(modifier = Modifier.height(AppDimens.paddingExtraLarge))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.VolunteerActivism,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(AppDimens.iconSmall)
            )

            Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

            Text(
                text = stringResource(R.string.role_footer),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(AppDimens.paddingLarge))
    }
}