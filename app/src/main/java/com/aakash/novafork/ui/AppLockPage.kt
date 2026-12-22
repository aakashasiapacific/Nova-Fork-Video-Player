package com.aakash.novafork.ui

import android.app.Activity
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aakash.novafork.R
import com.aakash.novafork.ui.common.DeviceAuth
import com.aakash.novafork.ui.common.IosButton
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.theme.NovaColors

/**
 * All that shows while Nova Fork is locked. The fingerprint is asked for by itself each time the
 * app comes to the front ([lifecycle] is the covered activity's); after a cancel, Unlock asks again.
 */
@Composable
internal fun AppLockPage(lifecycle: Lifecycle, onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val asking = remember { Asking() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        asking.now = false
        if (result.resultCode == Activity.RESULT_OK) onUnlocked()
    }
    val ask: () -> Unit = {
        if (!asking.now) {
            asking.now = true
            asking.done = true
            asking.signal = DeviceAuth.prompt(context, "Unlock Nova Fork", legacy) { ok ->
                asking.now = false
                if (ok && !asking.gone) onUnlocked()
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (!asking.done) ask()
                // Left for something else: ask again on the way back. On Android 8 to 10 the screen
                // lock is a page of its own, and coming back from that one is not a return.
                Lifecycle.Event.ON_STOP -> if (!asking.now) asking.done = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            asking.gone = true
            asking.signal?.cancel()
            lifecycle.removeObserver(observer)
        }
    }
    Column(
        Modifier.fillMaxSize().background(Color.Black),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NovaIcon(R.drawable.ic_lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
        Text(
            text = "Nova Fork is Locked",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        IosButton(
            onClick = ask,
            modifier = Modifier.widthIn(min = 160.dp).height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NovaColors.IosBlue, contentColor = Color.White),
        ) {
            Text("Unlock", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

/** Where the asking stands; nothing on the page draws from it. */
private class Asking {
    /** The system's prompt is up. */
    var now = false

    /** Asked by itself since the app came to the front. */
    var done = false
    var gone = false
    var signal: CancellationSignal? = null
}
