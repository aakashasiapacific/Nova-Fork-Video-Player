package com.aakash.novafork.ui.player

import androidx.compose.runtime.Composable
import com.aakash.novafork.ui.model.PlayerActions
import com.aakash.novafork.ui.model.PlayerUiState
import com.aakash.novafork.ui.model.TrackUi

/** The versions a .m3u8 stream comes in, Auto first; nothing for a video with only one. */
@Composable
internal fun QualityOptions(state: PlayerUiState, actions: PlayerActions) {
    if (state.qualities.isEmpty()) return
    OptionHeader("Quality")
    TrackOptions(
        tracks = listOf(TrackUi(AUTO, "Auto", selected = state.quality == null)) +
            state.qualities.mapIndexed { index, quality -> TrackUi(index, quality.label, selected = quality.bandwidth == state.quality) },
        emptyText = "",
        onSelect = { id -> actions.selectQuality(state.qualities.getOrNull(id)?.bandwidth) },
    )
}

private const val AUTO = 1_000
