package com.aakash.novafork.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.ui.common.IosSpinner
import com.aakash.novafork.ui.common.IosSwitch
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.common.NovaDropdownMenu
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.NovaAlertDialog
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.RestorePreviewUi
import com.aakash.novafork.ui.theme.IosPalette
import java.text.DateFormat
import java.util.Date

/**
 * Settings › Backup & restore: saving a backup file (optionally with passwords and sign-ins) and
 * restoring one after a summary. Its state comes from [AppActions.backupState].
 */
internal fun backupGroup(actions: AppActions): SettingsGroup = SettingsGroup(
    key = "backup",
    title = "Backup & restore",
    rows = listOf(
        SettingsRow("backup-save", "Back Up", R.drawable.ic_storage, IosPalette.Green) { shape -> BackupRow(shape, actions) },
        SettingsRow("backup-restore", "Restore", R.drawable.ic_restart_alt) { shape -> RestoreRow(shape, actions) },
        SettingsRow("backup-auto", "Automatic Backup", R.drawable.ic_history) { shape -> AutoBackupRow(shape, actions) },
        SettingsRow("backup-folder", "Backup Folder", R.drawable.ic_folder) { shape -> BackupFolderRow(shape, actions) },
    ),
    footer = "Saves settings, sources, history, matches, ratings, notes and playlists to a file. Restoring adds to what is " +
        "here, or brings back watch progress alone. " +
        "Automatic backups are kept in the folder you pick, without passwords; the last 4 stay.",
)

private val AutoOptions = listOf(Option(false, "Off"), Option(true, "Weekly"))

/** "Automatic Backup": Off or Weekly, with the day of the last one under the title. */
@Composable
private fun AutoBackupRow(shape: Shape, actions: AppActions) {
    val backup by actions.backupState().collectAsState()
    var open by remember { mutableStateOf(false) }
    val last = backup.lastAutoAt
    val current = AutoOptions.first { it.value == backup.autoWeekly }.label
    RowSurface(shape = shape, onClick = { open = true }, minHeight = TwoLineRowHeight) {
        RowIcon(R.drawable.ic_history)
        Column(Modifier.weight(1f)) {
            RowTitle("Automatic Backup")
            if (backup.autoWeekly) {
                Text(
                    text = if (last == null) "No automatic backup yet" else "Last automatic backup: ${shortDate(last)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = IosColors.SecondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RowValue(current)
                NovaIcon(R.drawable.ic_chevron_up_down, contentDescription = null, tint = IosColors.SecondaryLabel, modifier = Modifier.size(14.dp))
            }
            NovaDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                AutoOptions.forEach { option ->
                    NovaMenuItem(
                        text = { Text(option.label) },
                        leadingIcon = {
                            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                                if (option.value == backup.autoWeekly) {
                                    NovaIcon(R.drawable.ic_check, contentDescription = "Selected", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        onClick = {
                            open = false
                            if (option.value != backup.autoWeekly) {
                                actions.setAutoBackup(option.value)
                                // Weekly needs a place to write to.
                                if (option.value && backup.autoFolderName == null) actions.pickBackupFolder()
                            }
                        },
                    )
                }
            }
        }
    }
}

/** "Backup Folder": where automatic backups go; a tap picks another. */
@Composable
private fun BackupFolderRow(shape: Shape, actions: AppActions) {
    val backup by actions.backupState().collectAsState()
    RowSurface(shape = shape, onClick = actions::pickBackupFolder) {
        RowIcon(R.drawable.ic_folder)
        RowTitle("Backup Folder", Modifier.weight(1f))
        RowValue(backup.autoFolderName ?: "Not set")
        RowChevron()
    }
}

/** "Back Up", with the day of the last backup in grey (or a spinner while one is made). */
@Composable
private fun BackupRow(shape: Shape, actions: AppActions) {
    val backup by actions.backupState().collectAsState()
    var asking by remember { mutableStateOf(false) }
    val last = backup.lastBackupAt
    val lastText = remember(last) { if (last == null) "Never" else date(last) }
    RowSurface(shape = shape, onClick = { if (!backup.working) asking = true }) {
        RowIcon(R.drawable.ic_storage, IosPalette.Green)
        RowTitle("Back Up", Modifier.weight(1f))
        if (backup.working) IosSpinner(Modifier.size(20.dp), strokeWidth = 2.dp) else RowValue(lastText)
    }
    if (asking) {
        BackupDialog(
            onBackUp = { includeSecrets ->
                asking = false
                actions.exportBackup(includeSecrets)
            },
            onDismiss = { asking = false },
        )
    }
}

@Composable
private fun BackupDialog(onBackUp: (includeSecrets: Boolean) -> Unit, onDismiss: () -> Unit) {
    var includeSecrets by remember { mutableStateOf(false) }
    NovaAlertDialog(
        form = true,
        onDismissRequest = onDismiss,
        title = { Text("Back Up") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Settings, sources, watch history, manual matches and playlists go into a file you pick.")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(value = includeSecrets, role = Role.Switch, onValueChange = { includeSecrets = it })
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Include passwords and sign-ins", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    IosSwitch(checked = includeSecrets, onCheckedChange = null)
                }
                if (includeSecrets) {
                    Text(
                        text = "The file will hold share passwords, server sign-ins and API keys in plain text. " +
                            "Anyone who gets the file can read them: keep it somewhere private.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        text = "Without them, you enter passwords and sign in to servers again after restoring.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { IosTextButton(onClick = { onBackUp(includeSecrets) }) { Text("Back Up") } },
        dismissButton = { IosTextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun RestoreRow(shape: Shape, actions: AppActions) {
    val backup by actions.backupState().collectAsState()
    val waiting = backup.waiting
    RowSurface(shape = shape, onClick = { if (!backup.working) actions.importBackup() }) {
        RowIcon(R.drawable.ic_restart_alt)
        RowTitle("Restore", Modifier.weight(1f))
        // Restored history still waiting for its videos to be scanned.
        if (waiting > 0) RowValue("$waiting waiting")
    }
    val confirm = backup.confirm
    if (confirm != null) {
        RestoreDialog(confirm, onRestore = actions::confirmRestore, onCancel = actions::cancelRestore)
    }
}

@Composable
internal fun RestoreDialog(preview: RestorePreviewUi, onRestore: (progressOnly: Boolean) -> Unit, onCancel: () -> Unit) {
    var progressOnly by remember { mutableStateOf(false) }
    val made = remember(preview.createdAt) { if (preview.createdAt > 0) dateTime(preview.createdAt) else null }
    NovaAlertDialog(
        form = true,
        onDismissRequest = onCancel,
        title = { Text("Restore This Backup?") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val origin = listOfNotNull(
                    made?.let { "Made $it" },
                    preview.appVersion.takeIf { it.isNotBlank() }?.let { "Nova Fork $it" },
                ).joinToString(" · ")
                if (origin.isNotEmpty()) {
                    Text(origin, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (preview.videos > 0) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .toggleable(value = progressOnly, role = Role.Switch, onValueChange = { progressOnly = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Only watch progress", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        IosSwitch(checked = progressOnly, onCheckedChange = null)
                    }
                }
                if (progressOnly) {
                    SummaryLine(count(preview.videos, "video with watch history", "videos with watch history"))
                    Text(
                        text = "Resume points, watched marks and plays of videos. Settings, sources, playlists and everything " +
                            "else stay as they are here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    return@Column
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SummaryLine(count(preview.settings, "setting", "settings"))
                    SummaryLine(count(preview.sources, "source", "sources"))
                    SummaryLine(count(preview.videos, "video with watch history", "videos with watch history"))
                    SummaryLine(count(preview.matches, "manual match", "manual matches"))
                    if (preview.songs > 0) SummaryLine(count(preview.songs, "song with plays", "songs with plays"))
                    if (preview.saved > 0) SummaryLine(count(preview.saved, "watchlist or favorites entry", "watchlist and favorites entries"))
                    SummaryLine(count(preview.playlists, "playlist", "playlists"))
                }
                Text(
                    text = "Settings are replaced. Sources, watch history and playlists are added to what is here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (preview.includesSecrets) {
                        "It holds passwords and sign-ins: they are restored too."
                    } else {
                        "It holds no passwords or sign-ins: enter them again where a source asks."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { IosTextButton(onClick = { onRestore(progressOnly) }) { Text("Restore") } },
        dismissButton = { IosTextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun SummaryLine(text: String) {
    Text("• $text", style = MaterialTheme.typography.bodyMedium)
}

private fun count(n: Int, one: String, many: String): String = if (n == 1) "1 $one" else "$n $many"

private fun dateTime(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

private fun shortDate(epochMs: Long): String =
    java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(Date(epochMs))

private fun date(epochMs: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
