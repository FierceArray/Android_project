package com.findme.feature.search.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.findme.core.model.LostItem
import com.findme.feature.search.domain.BlindMatchCandidate
import com.findme.feature.search.domain.ObserveBlindMatchesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class BlindMatchViewModel @Inject constructor(
    observeBlindMatches: ObserveBlindMatchesUseCase
) : ViewModel() {
    val matches: StateFlow<List<BlindMatchCandidate>> = observeBlindMatches(activeRoleIsLost = true)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )
}

@Composable
fun BlindSearchMatchRouteCard(
    titleText: String,
    subtitleFormat: (String, Int) -> String,
    cardRadius: Dp = 12.dp,
    contentPadding: Dp = 12.dp,
    smallSpacing: Dp = 8.dp,
    onMatchClick: (LostItem) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BlindMatchViewModel = hiltViewModel()
) {
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    val topMatch = matches.firstOrNull() ?: return

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .clickable { onMatchClick(topMatch.foundItem) },
        shape = RoundedCornerShape(cardRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.width(smallSpacing))

                Column {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(smallSpacing / 2))

                    Text(
                        text = subtitleFormat(topMatch.foundItem.location, matches.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                Text(
                    text = "${topMatch.confidencePercent}%",
                    color = MaterialTheme.colorScheme.background
                )
            }
        }
    }
}