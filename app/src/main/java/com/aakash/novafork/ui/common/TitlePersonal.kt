package com.aakash.novafork.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.data.TitleNotes
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.DialogUi
import com.aakash.novafork.ui.model.TitlePersonalUi
import com.aakash.novafork.ui.theme.NovaColors
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

/** There is a rating or a note to show on the page. */
@OptIn(ExperimentalContracts::class)
internal fun TitlePersonalUi?.isSet(): Boolean {
    contract { returns(true) implies (this@isSet != null) }
    return this != null && (rating != null || !note.isNullOrBlank())
}

/** "Rate or Add Note…" and, for a title TMDB describes, "Details Language…" in a movie's or show's "…" menu. */
@Composable
internal fun TitlePersonalMenuItems(title: String, personal: TitlePersonalUi?, actions: AppActions, close: () -> Unit) {
    if (personal == null) return
    NovaMenuItem(
        text = { Text(if (personal.isSet()) "Rating and Note…" else "Rate or Add Note…") },
        leadingIcon = { NovaIcon(R.drawable.ic_star_outline, contentDescription = null) },
        onClick = {
            close()
            actions.showDialog(DialogUi.TitleNote(title, personal))
        },
    )
    if (personal.hasLanguages) {
        NovaMenuItem(
            text = { Text("Details Language…") },
            leadingIcon = { NovaIcon(R.drawable.ic_language, contentDescription = null) },
            onClick = {
                close()
                actions.chooseTitleLanguage(title, personal)
            },
        )
    }
}

/** The user's own stars and note on the page, small and quiet; a tap opens the sheet they are edited in. */
@Composable
internal fun TitlePersonalRow(title: String, personal: TitlePersonalUi, actions: AppActions, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = "Edit your rating and note") { actions.showDialog(DialogUi.TitleNote(title, personal)) }
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val rating = personal.rating
        if (rating != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GreyCaption("Your rating")
                Stars(rating, size = 14.dp)
            }
        }
        val note = personal.note
        if (!note.isNullOrBlank()) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = IosColors.SecondaryLabel,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Five small stars, [rating] of them filled in the app's blue (TMDB's score keeps its gold one). */
@Composable
internal fun Stars(rating: Int, size: Dp, modifier: Modifier = Modifier) {
    Row(
        modifier.clearAndSetSemantics { contentDescription = "$rating of ${TitleNotes.MAX_STARS} stars" },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (star in 1..TitleNotes.MAX_STARS) {
            NovaIcon(
                if (star <= rating) R.drawable.ic_star else R.drawable.ic_star_outline,
                contentDescription = null,
                tint = if (star <= rating) NovaColors.IosBlue else IosColors.TertiaryLabel,
                modifier = Modifier.size(size),
            )
        }
    }
}

/** A show page's Information: the one fact a show has that no episode's file tells. */
@Composable
internal fun ShowInformation(originalLanguage: String?, modifier: Modifier = Modifier) {
    if (originalLanguage == null) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(title = "Information")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Original Language", style = MaterialTheme.typography.titleSmall)
            Text(originalLanguage, style = MaterialTheme.typography.bodyMedium, color = IosColors.SecondaryLabel)
        }
    }
}
