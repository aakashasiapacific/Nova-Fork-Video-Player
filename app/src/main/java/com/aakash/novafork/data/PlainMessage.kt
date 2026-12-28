package com.aakash.novafork.data

/**
 * What went wrong, for the screen: this error's own words, else [otherwise]. Never a class name,
 * which the release build shortens to something like "a1"; an error that only wraps another one
 * carries the other's class in its message, so that one's words are taken.
 */
internal fun Throwable.plainMessage(otherwise: String): String {
    val inner = cause
    if (inner != null && inner !== this && message == inner.toString()) return inner.plainMessage(otherwise)
    return message?.takeIf { it.isNotBlank() } ?: otherwise
}
