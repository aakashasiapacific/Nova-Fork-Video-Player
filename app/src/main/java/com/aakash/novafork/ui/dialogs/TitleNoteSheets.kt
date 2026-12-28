package com.aakash.novafork.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.data.TitleNotes
import com.aakash.novafork.ui.common.GreyCaption
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosSheet
import com.aakash.novafork.ui.common.IosSpinner
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaTextField
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.DialogUi
import com.aakash.novafork.ui.settings.DetailsLanguages
import com.aakash.novafork.ui.settings.RowSeparator
import com.aakash.novafork.ui.settings.RowSurface
import com.aakash.novafork.ui.settings.RowTitle
import com.aakash.novafork.ui.theme.NovaColors
import androidx.compose.ui.graphics.RectangleShape
import kotlinx.coroutines.delay

/** A pause in typing this long saves the note. */
private const val SAVE_AFTER_MS = 600L

/**
 * The user's own rating and private note: five stars (a tap on the last one again clears them) and
 * a free text field. Everything is saved as it changes and when the sheet goes; nothing to confirm.
 */
@Composable
internal fun TitleNoteSheet(dialog: DialogUi.TitleNote, actions: AppActions) {
    val personal = dialog.personal
    var rating by rememberSaveable(personal.key) { mutableStateOf(personal.rating) }
    var note by rememberSaveable(personal.key) { mutableStateOf(personal.note.orEmpty()) }
    // What is stored already, so an untouched sheet writes nothing.
    val saved = remember(personal.key) { arrayOf<Any?>(personal.rating, personal.note.orEmpty()) }
    val save by rememberUpdatedState {
        if (saved[0] != rating || saved[1] != note) {
            saved[0] = rating
            saved[1] = note
            actions.saveTitleNote(personal, rating, note)
        }
    }
    LaunchedEffect(rating) { save() }
    LaunchedEffect(note) {
        delay(SAVE_AFTER_MS)
        save()
    }
    DisposableEffect(Unit) { onDispose { save() } }
    IosSheet(onDismissRequest = actions::dismissDialog, title = "Rating and Note", subtitle = dialog.title) { _ ->
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.padding(vertical = 8.dp)) {
                for (star in 1..TitleNotes.MAX_STARS) {
                    val on = star <= (rating ?: 0)
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { rating = if (rating == star) null else star }
                            .semantics { selected = rating == star },
                        contentAlignment = Alignment.Center,
                    ) {
                        NovaIcon(
                            if (on) R.drawable.ic_star else R.drawable.ic_star_outline,
                            contentDescription = if (star == 1) "1 star" else "$star stars",
                            tint = if (on) NovaColors.IosBlue else IosColors.TertiaryLabel,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
            }
            NovaTextField(
                value = note,
                onValueChange = { note = it.take(TitleNotes.MAX_NOTE) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                placeholder = { Text("Note") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                maxLines = 8,
            )
            GreyCaption(
                "Tap the same star again to clear your rating. Both stay on this device and in your backups.",
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp),
            )
        }
    }
}

/** One title's details in another language than the rest: a pick is fetched from TMDB, then the sheet goes. */
@Composable
internal fun TitleLanguageSheet(dialog: DialogUi.TitleLanguage, actions: AppActions) {
    val chosen = dialog.personal.language
    val general = DetailsLanguages.firstOrNull { it.value == dialog.general }?.label ?: dialog.general
    val options = remember(general) {
        listOf<Pair<String?, String>>(null to "Same as Preferences ($general)") + DetailsLanguages.map { it.value to it.label }
    }
    var picked by remember { mutableStateOf(chosen) }
    IosSheet(onDismissRequest = actions::dismissDialog, title = "Details Language", subtitle = dialog.title) { _ ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GreyCaption(
                dialog.error ?: "The title, summary, episode names and posters TMDB has in that language.",
                // In line with the languages below, which run to the sheet's edges.
                Modifier.padding(horizontal = 16.dp),
            )
            Box {
                LazyColumn(
                    Modifier.heightIn(max = 476.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    state = rememberLazyListState(options.indexOfFirst { it.first == chosen }.coerceAtLeast(0)),
                ) {
                    itemsIndexed(options, key = { _, option -> option.first.orEmpty() }) { index, (value, label) ->
                        if (index > 0) RowSeparator(start = 16.dp)
                        RowSurface(
                            shape = RectangleShape,
                            onClick = {
                                if (!dialog.working) {
                                    picked = value
                                    actions.setTitleLanguage(dialog.personal, value)
                                }
                            },
                        ) {
                            RowTitle(label, Modifier.weight(1f))
                            when {
                                dialog.working && value == picked -> IosSpinner(Modifier.size(18.dp), strokeWidth = 2.dp)
                                !dialog.working && value == chosen ->
                                    NovaIcon(R.drawable.ic_check, contentDescription = "Selected", tint = NovaColors.IosBlue, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
