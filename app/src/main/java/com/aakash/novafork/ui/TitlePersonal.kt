package com.aakash.novafork.ui

import com.aakash.novafork.data.TitleNotes
import com.aakash.novafork.data.db.TitleNoteEntity
import com.aakash.novafork.ui.model.MediaKind
import com.aakash.novafork.ui.model.ShowDetailsUi
import com.aakash.novafork.ui.model.TitlePersonalUi
import com.aakash.novafork.ui.model.VideoDetailsUi
import java.util.Locale

/** The user's rating, note and language on a movie's or video's page; an episode's are its show's. */
internal fun VideoDetailsUi.withPersonal(index: LibraryIndex, notes: Map<String, TitleNoteEntity>): VideoDetailsUi {
    val item = index.videosById[id] ?: return this
    if (item.kind == MediaKind.EPISODE) return this
    return copy(personal = personalOf(TitleNotes.keyOf(item.video), TitleNotes.videoKey(id), notes))
}

internal fun ShowDetailsUi.withPersonal(notes: Map<String, TitleNoteEntity>, index: LibraryIndex): ShowDetailsUi {
    val fallback = TitleNotes.showKey(key)
    return copy(personal = personalOf(index.showsByKey[key]?.meta?.key ?: fallback, fallback, notes))
}

private fun personalOf(key: String, fallback: String, notes: Map<String, TitleNoteEntity>): TitlePersonalUi {
    val row = notes[key] ?: notes[fallback]
    return TitlePersonalUi(key, fallback, row?.rating, row?.note, row?.language)
}

/** "ko" → "Korean". TMDB's own "cn" is Cantonese and "xx" no language at all; an unknown code shows nothing. */
internal fun languageName(code: String?): String? {
    val clean = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
    return when {
        clean.isEmpty() || clean == "xx" -> null
        clean == "cn" -> "Cantonese"
        else -> Locale.forLanguageTag(clean).getDisplayLanguage(Locale.ENGLISH).takeIf { it.isNotBlank() && !it.equals(clean, ignoreCase = true) }
    }
}
