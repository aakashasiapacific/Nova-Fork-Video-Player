package com.aakash.novafork.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.aakash.novafork.ui.model.Artwork

/**
 * What stands before a folder's name in Browse: small posters of what is in it, one behind the
 * other, or [icon] when the library has none for it. As wide either way, so the names line up.
 */
@Composable
internal fun FolderPosters(posters: List<Artwork>, modifier: Modifier = Modifier, icon: @Composable () -> Unit) {
    Box(modifier.size(width = PosterWidth + PosterStep * 2, height = PosterHeight), contentAlignment = Alignment.Center) {
        if (posters.isEmpty()) {
            icon()
            return@Box
        }
        val spread = PosterStep * (posters.size - 1)
        posters.forEachIndexed { index, artwork ->
            val shape = RoundedCornerShape(4.dp)
            Box(
                Modifier
                    .zIndex(-index.toFloat())
                    .offset(x = PosterStep * index - spread / 2)
                    .size(PosterWidth, PosterHeight)
                    .clip(shape)
                    .background(IosColors.GroupedCard)
                    .border(Hairline, IosColors.Separator, shape),
            ) {
                PosterArt(artwork = artwork, title = "", modifier = Modifier.fillMaxSize(), showTitleOnPlaceholder = false)
            }
        }
    }
}

private val PosterWidth = 32.dp
private val PosterHeight = 48.dp
private val PosterStep = 10.dp
