package com.aakash.novafork.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/**
 * How far a title was watched, as a thin line along the foot of its Resume button. The same on
 * every page and on tablets, in place of a separate bar under the button. Nothing when unwatched.
 */
fun Modifier.resumeLine(progress: Float?): Modifier {
    val watched = progress?.coerceIn(0f, 1f) ?: 0f
    if (watched <= 0f) return this
    return drawWithContent {
        drawContent()
        val inset = size.height / 2f
        val y = size.height - 7.dp.toPx()
        val stroke = 3.dp.toPx()
        val end = size.width - inset
        drawLine(Color.White.copy(alpha = 0.25f), Offset(inset, y), Offset(end, y), stroke, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.95f), Offset(inset, y), Offset(inset + (end - inset) * watched, y), stroke, StrokeCap.Round)
    }
}
