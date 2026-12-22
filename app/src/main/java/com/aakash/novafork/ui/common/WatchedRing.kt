package com.aakash.novafork.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aakash.novafork.ui.model.SeasonUi
import com.aakash.novafork.ui.theme.NovaColors

/**
 * How much of a season is watched, small beside its name: a faint ring that fills with blue from
 * the top, closed once every episode is watched. Nothing for a season without episodes.
 */
@Composable
internal fun WatchedRing(season: SeasonUi, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    val total = season.episodes.size
    if (total == 0) return
    val watched = season.episodes.count { it.watched }
    val words = if (watched == total) "Watched" else "$watched of $total watched"
    Canvas(modifier.size(size).semantics { contentDescription = words }) {
        val width = 2.5.dp.toPx()
        val inset = Offset(width / 2, width / 2)
        val box = Size(this.size.width - width, this.size.height - width)
        drawArc(Color.White.copy(alpha = 0.22f), 0f, 360f, useCenter = false, topLeft = inset, size = box, style = Stroke(width))
        if (watched > 0) {
            // Round ends reach a little past the arc: only the closed ring goes all the way.
            drawArc(
                NovaColors.IosBlue,
                startAngle = -90f,
                sweepAngle = 360f * watched / total,
                useCenter = false,
                topLeft = inset,
                size = box,
                style = Stroke(width, cap = if (watched == total) StrokeCap.Butt else StrokeCap.Round),
            )
        }
    }
}
