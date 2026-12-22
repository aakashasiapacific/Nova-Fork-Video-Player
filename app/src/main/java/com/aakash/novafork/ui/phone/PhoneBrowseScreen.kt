package com.aakash.novafork.ui.phone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.ui.common.DeviceAccessCard
import com.aakash.novafork.ui.common.DeviceAccessNotice
import com.aakash.novafork.ui.common.EndOfListGap
import com.aakash.novafork.ui.common.Hairline
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosIconButton
import com.aakash.novafork.ui.common.IosSpinner
import com.aakash.novafork.ui.common.LocalBottomBarSpace
import com.aakash.novafork.ui.common.NovaDropdownMenu
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.ScanBanner
import com.aakash.novafork.ui.common.deviceAccessNotice
import com.aakash.novafork.ui.common.rightClick
import com.aakash.novafork.ui.dialogs.playlistCountLabel
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.model.BrowseUi
import com.aakash.novafork.ui.model.DialogUi
import com.aakash.novafork.ui.model.PermissionUi
import com.aakash.novafork.ui.model.PlaylistUi
import com.aakash.novafork.ui.model.ScanUi
import com.aakash.novafork.ui.model.SourceUi
import com.aakash.novafork.ui.model.VideoCardUi
import com.aakash.novafork.ui.settings.CardCorner
import com.aakash.novafork.ui.settings.IconTextGap
import com.aakash.novafork.ui.settings.IconTile
import com.aakash.novafork.ui.settings.RowChevron
import com.aakash.novafork.ui.settings.SeparatorInset
import com.aakash.novafork.ui.settings.tileColor

@Composable
fun PhoneBrowseScreen(
    browse: BrowseUi,
    scan: ScanUi,
    permission: PermissionUi,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val dims = LocalNovaDimens.current
    val sources = browse.sources
    val device = remember(sources) { sources.filter { it.type == SourceType.DEVICE } }
    val folders = remember(sources) { sources.filter { it.type == SourceType.FOLDER } }
    val network = remember(sources) { sources.filter { it.type.isNetworkShare || it.type.isMediaServer } }
    val deviceNotice = deviceAccessNotice(permission)

    Column(modifier.fillMaxSize()) {
        PhoneTopBar(
            title = "Sources",
            onBack = actions::back,
            actions = {
                IosIconButton(onClick = actions::refresh, enabled = !scan.running) {
                    NovaIcon(R.drawable.ic_refresh, contentDescription = "Rescan all")
                }
            },
        )
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = EndOfListGap + LocalBottomBarSpace.current),
            ) {
                browseItems(
                    browse = browse,
                    device = device,
                    folders = folders,
                    network = network,
                    permission = permission,
                    deviceNotice = deviceNotice,
                    actions = actions,
                )
            }
        }
    }
}

private fun LazyListScope.browseItems(
    browse: BrowseUi,
    device: List<SourceUi>,
    folders: List<SourceUi>,
    network: List<SourceUi>,
    permission: PermissionUi,
    deviceNotice: DeviceAccessNotice?,
    actions: AppActions,
) {
    // iOS's inset-grouped list, as in Preferences: each section one rounded card.
    if (device.isNotEmpty() || !permission.granted) {
        cardSection(
            "device",
            "On this device",
            device.map { source -> "src:${source.id}" to @Composable { SourceRow(source, actions) } } +
                if (deviceNotice == null && !permission.granted) {
                    listOf("allowDevice" to @Composable { ActionRow(R.drawable.ic_phone_android, "Allow Access to Videos", actions::requestPermission) })
                } else {
                    emptyList()
                },
        )
        if (deviceNotice != null) {
            // Missing access hides camera videos, downloads and screen recordings: say so, with the fix.
            item(key = "deviceAccess") {
                val dims = LocalNovaDimens.current
                DeviceAccessCard(
                    notice = deviceNotice,
                    onAllow = actions::requestPermission,
                    onOpenSettings = actions::openAppSettings,
                    modifier = Modifier.padding(horizontal = dims.gutter, vertical = 8.dp),
                )
            }
        }
    }

    // Not those of a source that isn't there now (device storage turned off): nothing would open.
    val bookmarks = com.aakash.novafork.ui.common.FolderBookmarks.all.filter { mark -> browse.sources.any { it.id == mark.sourceId } }
    if (bookmarks.isNotEmpty()) {
        cardSection(
            "bookmarks",
            "Bookmarks",
            bookmarks.map { mark ->
                "mark:${mark.sourceId}:${mark.path}" to @Composable {
                    ActionRow(R.drawable.ic_bookmark, mark.name) { actions.navigate(Route.BrowseDir(mark.sourceId, mark.path)) }
                }
            },
        )
    }
    cardSection(
        "folders",
        "Folders",
        folders.map { source -> "src:${source.id}" to @Composable { SourceRow(source, actions) } } +
            ("addFolder" to @Composable { ActionRow(R.drawable.ic_create_new_folder, "Add Folder", actions::addFolder) }),
    )
    cardSection(
        "network",
        "Network",
        network.map { source -> "src:${source.id}" to @Composable { SourceRow(source, actions) } } +
            ("addNetwork" to @Composable { ActionRow(R.drawable.ic_add, "Add Network Source", actions::addNetworkSource) }),
    )
    cardSection(
        "streams",
        "Streams",
        browse.streams.map { stream ->
            "stream:${stream.id}" to @Composable {
                StreamRow(stream = stream, onClick = { actions.play(stream.id) }, onLongClick = { actions.openVideo(stream.id) })
            }
        } + listOf(
            "addStream" to @Composable { ActionRow(R.drawable.ic_add, "Add Stream") { actions.showDialog(DialogUi.AddStream) } },
            "openUrl" to @Composable { ActionRow(R.drawable.ic_link, "Open Network Stream") { actions.showDialog(DialogUi.OpenUrl) } },
        ),
    )
    cardSection(
        "playlists",
        "Playlists",
        browse.playlists.map { playlist ->
            "playlist:${playlist.id}" to @Composable { PlaylistRow(playlist = playlist, onClick = { actions.openPlaylist(playlist.id) }) }
        } + ("newPlaylist" to @Composable { ActionRow(R.drawable.ic_playlist_add, "New Playlist…") { actions.showDialog(DialogUi.NewPlaylist()) } }),
    )
}

/** A grey caps header and its [rows] in one rounded card, split by hairlines under the text. */
private fun LazyListScope.cardSection(key: String, title: String, rows: List<Pair<String, @Composable () -> Unit>>) {
    item(key = "header:$key") {
        val dims = LocalNovaDimens.current
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.bodySmall,
            color = IosColors.SecondaryLabel,
            modifier = Modifier.padding(start = dims.gutter + 16.dp, end = dims.gutter, top = 24.dp, bottom = 7.dp),
        )
    }
    rows.forEachIndexed { index, (rowKey, content) ->
        item(key = rowKey) {
            val dims = LocalNovaDimens.current
            val first = index == 0
            val last = index == rows.lastIndex
            val shape = RoundedCornerShape(
                topStart = if (first) CardCorner else 0.dp,
                topEnd = if (first) CardCorner else 0.dp,
                bottomStart = if (last) CardCorner else 0.dp,
                bottomEnd = if (last) CardCorner else 0.dp,
            )
            Column(
                Modifier
                    .padding(horizontal = dims.gutter)
                    .clip(shape)
                    .background(IosColors.GroupedCard),
            ) {
                if (!first) {
                    Box(
                        Modifier
                            .padding(start = SeparatorInset)
                            .fillMaxWidth()
                            .height(Hairline)
                            .background(IosColors.Separator),
                    )
                }
                content()
            }
        }
    }
}

/** iOS Settings' coloured tile, shared with Preferences. */
@Composable
private fun RowIcon(@DrawableRes icon: Int) {
    IconTile(icon, tileColor(icon))
}

/**
 * A row of these cards: icon, text and what is at the end all centred on one line, however many
 * lines the text takes (Material's list row lifts the icon to the top of a tall one).
 */
@Composable
private fun CardRow(
    leadingContent: @Composable () -> Unit,
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(IconTextGap),
    ) {
        leadingContent()
        Column(Modifier.weight(1f)) {
            ProvideTextStyle(MaterialTheme.typography.bodyLarge, headlineContent)
            if (supportingContent != null) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium, supportingContent)
                }
            }
        }
        if (trailingContent != null) trailingContent()
    }
}

@Composable
private fun SourceRow(source: SourceUi, actions: AppActions) {
    var menuOpen by remember { mutableStateOf(false) }
    CardRow(
        modifier = Modifier.clickable { actions.openSource(source.id) },
        leadingContent = { RowIcon(source.type.iconRes()) },
        headlineContent = { Text(source.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                if (source.detail.isNotBlank()) {
                    Text(source.detail, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(countLabel(source.videoCount, "video"), maxLines = 2)
                val error = source.error
                if (!error.isNullOrBlank()) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (source.isScanning) {
                    IosSpinner(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                Box {
                    IosIconButton(onClick = { menuOpen = true }) {
                        NovaIcon(R.drawable.ic_more_vert, contentDescription = "Options for ${source.name}")
                    }
                    NovaDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        NovaMenuItem(
                            text = { Text("Rescan") },
                            leadingIcon = { NovaIcon(R.drawable.ic_refresh, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                actions.rescanSource(source.id)
                            },
                        )
                        if (source.type.isNetworkShare || source.type.isMediaServer) {
                            NovaMenuItem(
                                text = { Text("Edit") },
                                leadingIcon = { NovaIcon(R.drawable.ic_edit, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    actions.editSource(source)
                                },
                            )
                        }
                        NovaMenuItem(
                            text = { Text("Remove") },
                            destructive = true,
                            leadingIcon = { NovaIcon(R.drawable.ic_delete, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                actions.showDialog(DialogUi.ConfirmRemoveSource(source))
                            },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun StreamRow(stream: VideoCardUi, onClick: () -> Unit, onLongClick: () -> Unit) {
    val subtitle = stream.subtitle
    CardRow(
        modifier = Modifier.rightClick(onLongClick).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        leadingContent = { RowIcon(R.drawable.ic_live_tv) },
        headlineContent = { Text(stream.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (!subtitle.isNullOrBlank()) {
            { Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
        trailingContent = {
            NovaIcon(R.drawable.ic_play_arrow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
    )
}

@Composable
private fun PlaylistRow(playlist: PlaylistUi, onClick: () -> Unit) {
    CardRow(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { RowIcon(R.drawable.ic_playlist_play) },
        headlineContent = { Text(playlist.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(playlistCountLabel(playlist.itemCount), maxLines = 2) },
        trailingContent = {
            RowChevron()
        },
    )
}

@Composable
private fun ActionRow(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    CardRow(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { RowIcon(icon) },
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary) },
    )
}
