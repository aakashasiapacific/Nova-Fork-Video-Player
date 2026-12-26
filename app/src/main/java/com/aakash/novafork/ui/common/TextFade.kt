package com.aakash.novafork.ui.common

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/**
 * Cut-off text fades away at the end of its last line instead of ending in "…" (iOS 27). Pair
 * with maxLines and TextOverflow.Clip; [lines] is that maxLines, to find the last line. Text that
 * fits is left whole: [cut] says whether it was cut off (the Text's `hasVisualOverflow`). Only cut
 * text is drawn through a layer of its own (the fade needs one); the rest costs nothing extra.
 */
fun Modifier.fadeLastLine(lines: Int, cut: () -> Boolean): Modifier = this
    .drawWithContent {
        if (!cut()) {
            drawContent()
            return@drawWithContent
        }
        drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), Paint()) }
        drawContent()
        val lineHeight = size.height / lines.coerceAtLeast(1)
        val top = size.height - lineHeight
        val start = size.width * 0.72f
        drawRect(
            brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = start, endX = size.width),
            topLeft = Offset(start, top),
            size = Size(size.width - start, lineHeight),
            blendMode = BlendMode.DstOut,
        )
        drawIntoCanvas { it.restore() }
    }

/** A few lines of a longer text (a result's overview): cut at [lines], it fades out instead of ending in "…". */
@Composable
fun FadingText(text: String, style: TextStyle, color: Color, lines: Int, modifier: Modifier = Modifier) {
    var cut by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = lines,
        // One line runs on under the fade; wrapped, it would drop its last word unseen ("2h 47m" as "2h").
        softWrap = lines > 1,
        overflow = TextOverflow.Clip,
        onTextLayout = { cut = it.hasVisualOverflow },
        modifier = modifier.fadeLastLine(lines) { cut },
    )
}

/**
 * The app's Text for anything that may be longer than its place (a title, a file or folder name):
 * what doesn't fit fades out at the end of the last line instead of ending in "…" (owner).
 */
@Composable
fun FadeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) = FadeText(AnnotatedString(text), modifier, color, fontSize, fontWeight, textAlign, lineHeight, maxLines, onTextLayout, style)

@Composable
fun FadeText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    var cut by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        modifier = modifier.fadeLastLine(maxLines) { cut },
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        textAlign = textAlign,
        lineHeight = lineHeight,
        maxLines = maxLines,
        // One line runs on under the fade; wrapped, it would drop its last word unseen.
        softWrap = maxLines > 1,
        overflow = TextOverflow.Clip,
        onTextLayout = {
            cut = it.hasVisualOverflow
            onTextLayout(it)
        },
        style = style,
    )
}
