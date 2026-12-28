package com.aakash.novafork.ui.audio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aakash.novafork.R
import com.aakash.novafork.core.audio.FeedEpisode
import com.aakash.novafork.core.audio.PodcastFeed
import com.aakash.novafork.data.music.PodcastShow
import com.aakash.novafork.data.music.RadioStation
import com.aakash.novafork.data.music.WebAudio
import com.aakash.novafork.ui.common.IosSpinner
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.common.NovaAlertDialog
import com.aakash.novafork.ui.common.NovaDropdownMenu
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.NovaTextField
import com.aakash.novafork.ui.theme.NovaColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Radio: the stations kept here; a tap plays one. */
@Composable
internal fun RadioPage(ctx: PageContext) {
    AudioPage("Radio") {
        header("Radio", ctx)
        row("add") { AddRow("Add Station…") { ctx.onOpen(ADD_STATION) } }
        if (ctx.extras.stations.isEmpty()) row("empty") { Hint("No stations yet. Find one by its name, or add its stream link.") }
        ctx.extras.stations.forEach { station ->
            row("st:${station.url}") {
                val song = remember(station) { WebAudio.song(station) }
                var menu by remember { mutableStateOf(false) }
                Box {
                    ListRow(
                        title = station.name,
                        subtitle = station.about,
                        titleColor = if (song.id == ctx.nowPlayingId) NovaColors.AppleMusicRed else Color.White,
                        art = { Cover(station.image, size = 48, corner = 6) },
                        chevron = false,
                        trailing = { RowMoreButton { menu = true } },
                        onClick = { ctx.actions.play(listOf(song), 0, false) },
                    )
                    NovaDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        NovaMenuItem(
                            text = { Text("Remove Station") },
                            destructive = true,
                            leadingIcon = { NovaIcon(R.drawable.ic_remove_circle, contentDescription = null) },
                            onClick = {
                                menu = false
                                ctx.actions.removeStation(station.url)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Finds stations by name as it is typed (or takes a link): tap one to keep it, again to drop it. */
@Composable
internal fun AddStationPage(ctx: PageContext) {
    var words by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<RadioStation>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var looking by remember { mutableStateOf(false) }
    LaunchedEffect(words) {
        val asked = words.trim()
        error = null
        if (asked.length < 2) {
            found = null
            looking = false
            return@LaunchedEffect
        }
        looking = true
        delay(TYPING_PAUSE_MS)
        ctx.actions.findStations(asked).fold(onSuccess = { found = it }, onFailure = {
            found = null
            error = it.message
        })
        looking = false
    }
    AudioPage("Add Station") {
        header("Add Station", ctx)
        row("field") {
            NovaTextField(
                value = words,
                onValueChange = { words = it },
                placeholder = { Text("Station name or stream link") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        val stations = found
        when {
            looking && stations == null -> row("looking") { Looking() }
            error != null -> row("error") { Hint(error.orEmpty()) }
            stations == null -> row("hint") { Hint("Names are looked up in radio-browser.info, a free public list. Only what you type here is sent.") }
            stations.isEmpty() -> row("none") { Hint("No station by that name.") }
            else -> stations.forEach { station ->
                row("r:${station.url}") {
                    val kept = ctx.extras.stations.any { it.url == station.url }
                    ListRow(
                        title = station.name,
                        subtitle = station.about,
                        art = { Cover(station.image, size = 48, corner = 6) },
                        chevron = false,
                        trailing = {
                            NovaIcon(
                                if (kept) R.drawable.ic_check else R.drawable.ic_add,
                                contentDescription = if (kept) "Added" else "Add",
                                tint = NovaColors.AppleMusicRed,
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        onClick = { if (kept) ctx.actions.removeStation(station.url) else ctx.actions.addStation(station) },
                    )
                }
            }
        }
    }
}

/** Podcasts followed by their feed links. */
@Composable
internal fun PodcastsPage(ctx: PageContext) {
    AudioPage("Podcasts") {
        header("Podcasts", ctx)
        row("add") {
            var adding by rememberSaveable { mutableStateOf(false) }
            AddRow("Add Podcast…", artSize = 56) { adding = true }
            if (adding) {
                AddPodcastDialog(
                    ctx.actions,
                    onDone = { show ->
                        adding = false
                        ctx.onOpen(PODCAST + show.feedUrl)
                    },
                    onDismiss = { adding = false },
                )
            }
        }
        if (ctx.extras.podcasts.isEmpty()) row("empty") { Hint("No podcasts yet. Add one by its feed link (RSS), which most podcast websites show.") }
        ctx.extras.podcasts.forEach { show ->
            row("po:${show.feedUrl}") {
                ListRow(
                    title = show.title,
                    subtitle = show.author,
                    art = { Cover(show.image, size = 56, corner = 8) },
                    onClick = { ctx.onOpen(PODCAST + show.feedUrl) },
                )
            }
        }
    }
}

@Composable
private fun AddPodcastDialog(actions: AudioActions, onDone: (PodcastShow) -> Unit, onDismiss: () -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun add() {
        if (link.isBlank() || busy) return
        busy = true
        error = null
        scope.launch {
            actions.followPodcast(link.trim()).fold(onSuccess = onDone, onFailure = { error = it.message ?: "Couldn't open that link." })
            busy = false
        }
    }
    NovaAlertDialog(
        form = true,
        onDismissRequest = onDismiss,
        title = { Text("Add Podcast") },
        text = {
            NovaTextField(
                value = link,
                onValueChange = {
                    link = it
                    error = null
                },
                placeholder = { Text("Feed link") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { message -> { Text(message) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { IosTextButton(onClick = ::add, enabled = link.isNotBlank() && !busy) { Text(if (busy) "Adding…" else "Add") } },
        dismissButton = { IosTextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One podcast: its cover and episodes, newest first. The kept list shows at once and is then brought up to date. */
@Composable
internal fun PodcastPage(show: PodcastShow, ctx: PageContext) {
    var feed by remember(show.feedUrl) { mutableStateOf<PodcastFeed?>(null) }
    var error by remember(show.feedUrl) { mutableStateOf<String?>(null) }
    var shown by rememberSaveable(show.feedUrl) { mutableIntStateOf(EPISODES_AT_ONCE) }
    LaunchedEffect(show.feedUrl) {
        ctx.actions.episodes(show.feedUrl, refresh = false).onSuccess { feed = it }
        ctx.actions.episodes(show.feedUrl, refresh = true).fold(onSuccess = { if (it != null) feed = it }, onFailure = { error = it.message })
    }
    AudioPage(show.title) {
        row("back") {
            BackRow(ctx) { close ->
                NovaMenuItem(
                    text = { Text("Unfollow") },
                    destructive = true,
                    leadingIcon = { NovaIcon(R.drawable.ic_remove_circle, contentDescription = null) },
                    onClick = {
                        close()
                        ctx.onBack()
                        ctx.actions.unfollowPodcast(show.feedUrl)
                    },
                )
            }
        }
        row("cover") {
            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Cover(show.image, size = 200, corner = 12, modifier = Modifier.padding(top = 8.dp))
                Text(show.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
                show.author?.let { Text(it, fontSize = 17.sp, color = NovaColors.AppleMusicRed, textAlign = TextAlign.Center) }
            }
        }
        val episodes = feed?.episodes
        if (episodes == null) {
            row("loading") { error?.let { Hint(it) } ?: Looking() }
        } else {
            episodes.take(shown).forEach { episode -> row("e:${episode.id}") { EpisodeRow(show, episode, ctx) } }
            if (episodes.size > shown) {
                row("more") { IosTextButton(onClick = { shown += EPISODES_AT_ONCE }) { Text("Show More Episodes") } }
            }
        }
    }
}

@Composable
private fun EpisodeRow(show: PodcastShow, episode: FeedEpisode, ctx: PageContext) {
    val song = remember(show, episode) { WebAudio.song(show, episode) }
    val played = episode.audioUrl in ctx.extras.playedEpisodes
    var menu by remember { mutableStateOf(false) }
    Box {
        ListRow(
            title = episode.title,
            subtitle = episodeLine(episode, played),
            titleColor = when {
                song.id == ctx.nowPlayingId -> NovaColors.AppleMusicRed
                played -> Color.White.copy(alpha = 0.55f)
                else -> Color.White
            },
            chevron = false,
            trailing = { RowMoreButton { menu = true } },
            onClick = { ctx.actions.play(listOf(song), 0, false) },
        )
        NovaDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            NovaMenuItem(
                text = { Text("Play Next") },
                leadingIcon = { NovaIcon(R.drawable.ic_play_next, contentDescription = null) },
                onClick = {
                    menu = false
                    ctx.actions.enqueue(listOf(song), next = true)
                },
            )
            NovaMenuItem(
                text = { Text("Play Last") },
                leadingIcon = { NovaIcon(R.drawable.ic_play_last, contentDescription = null) },
                onClick = {
                    menu = false
                    ctx.actions.enqueue(listOf(song), next = false)
                },
            )
            NovaMenuItem(
                text = { Text(if (played) "Mark as Unplayed" else "Mark as Played") },
                leadingIcon = { NovaIcon(R.drawable.ic_check, contentDescription = null) },
                onClick = {
                    menu = false
                    ctx.actions.setEpisodePlayed(episode.audioUrl, !played)
                },
            )
        }
    }
}

/** "5 Mar · 1 hr 2 min · Played". */
internal fun episodeLine(episode: FeedEpisode, played: Boolean, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
    val day = episode.publishedAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
    val date = day?.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy"))
    val minutes = episode.durationMs?.let { ((it + 30_000) / 60_000).coerceAtLeast(1) }
    val length = minutes?.let { if (it < 60) "$it min" else listOfNotNull("${it / 60} hr", (it % 60).takeIf { m -> m > 0 }?.let { m -> "$m min" }).joinToString(" ") }
    return listOfNotNull(date, length, "Played".takeIf { played }).joinToString(" · ").ifEmpty { null }
}

/** The red "+" row that opens a list of things to add; [artSize] is the covers' below, so the names line up. */
@Composable
private fun AddRow(label: String, artSize: Int = 48, onClick: () -> Unit) {
    ListRow(
        title = label,
        titleColor = NovaColors.AppleMusicRed,
        art = {
            Box(Modifier.size(artSize.dp), contentAlignment = Alignment.Center) {
                NovaIcon(R.drawable.ic_add, contentDescription = null, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(24.dp))
            }
        },
        chevron = false,
        onClick = onClick,
    )
}

@Composable
private fun Looking() {
    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) { IosSpinner(Modifier.size(22.dp)) }
}

private const val TYPING_PAUSE_MS = 500L
private const val EPISODES_AT_ONCE = 100
