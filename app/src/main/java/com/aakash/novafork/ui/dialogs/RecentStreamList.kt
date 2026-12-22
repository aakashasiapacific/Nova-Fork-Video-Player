package com.aakash.novafork.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.data.RecentStreams
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosIconButton
import com.aakash.novafork.ui.common.NovaIcon

/** The links opened last, under the address field: a tap opens one, its cross forgets it. */
@Composable
internal fun RecentStreamList(onOpen: (url: String) -> Unit) {
    val context = LocalContext.current
    val store = remember { RecentStreams(context) }
    var streams by remember { mutableStateOf(store.list()) }
    if (streams.isEmpty()) return
    Column {
        Text("Recent", style = MaterialTheme.typography.bodySmall, color = IosColors.SecondaryLabel, modifier = Modifier.padding(start = 4.dp))
        streams.forEach { stream ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stream.shown.substringAfter("://"),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClickLabel = "Play") { onOpen(stream.url) }
                        .heightIn(min = 44.dp)
                        .padding(start = 4.dp, top = 12.dp, bottom = 12.dp),
                )
                IosIconButton(
                    onClick = {
                        store.remove(stream.url)
                        streams = store.list()
                    },
                ) {
                    NovaIcon(
                        R.drawable.ic_close,
                        contentDescription = "Forget ${stream.shown}",
                        tint = IosColors.SecondaryLabel,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
