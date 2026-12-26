package com.aakash.novafork.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aakash.novafork.R

/**
 * Preferences › Sources › New episode note. Android 13 and later show no note without the
 * notification permission, so turning this on asks for it (the only place Nova does). Refused, the
 * switch goes back off; without the permission it reads off, as no note would come.
 */
@Composable
internal fun NewEpisodeNoteRow(shape: Shape, on: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(notesAllowed(context)) }
    var asking by remember { mutableStateOf(false) }
    // The permission can change in system settings meanwhile.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = notesAllowed(context) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        allowed = granted
        onChange(granted)
    }
    SwitchRow(
        shape = shape,
        icon = R.drawable.ic_tv,
        title = NEW_EPISODE_NOTE,
        checked = asking || (on && allowed),
        onCheckedChange = { turnOn ->
            if (turnOn && !allowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                asking = true
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                onChange(turnOn)
            }
        },
    )
}

internal const val NEW_EPISODE_NOTE = "New Episode Note"

private fun notesAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
