package com.aakash.novafork.ui

import com.aakash.novafork.ui.model.Route

/**
 * The back stack as text, so Android can keep it while the app is closed behind another one and
 * the same page opens again. One entry a page: its name, and after a colon what it shows.
 */
internal object SavedPages {
    fun encode(stack: List<Route>): ArrayList<String> = stack
        // Hidden Videos asks for a fingerprint on each visit, so it is never opened by itself.
        .takeWhile { it != Route.HiddenVideos }
        .mapTo(ArrayList(), ::encode)

    /** The pages [saved] names, up to the first one this version doesn't know; null when it holds none. */
    fun decode(saved: List<String>?): List<Route>? {
        val stack = ArrayList<Route>()
        for (entry in saved.orEmpty()) stack += decode(entry) ?: break
        // Home is under every page.
        return stack.takeIf { it.firstOrNull() == Route.Home }
    }

    private fun encode(route: Route): String = when (route) {
        Route.Home -> "home"
        Route.Library -> "library"
        Route.Browse -> "browse"
        Route.Settings -> "settings"
        Route.Audio -> "audio"
        Route.Search -> "search"
        Route.ContinueWatching -> "continue"
        Route.UpNext -> "next"
        Route.History -> "history"
        Route.HiddenVideos -> "hidden"
        Route.Upcoming -> "upcoming"
        Route.LibraryHealth -> "health"
        Route.MatchFiles -> "match"
        Route.YearInReview -> "year"
        Route.ImportWatched -> "import"
        Route.NameHelp -> "names"
        is Route.VideoDetails -> "video:${route.videoId}"
        is Route.ShowDetails -> "show:${route.showKey}"
        is Route.BrowseDir -> "folder:${route.sourceId}:${route.path}"
        is Route.Playlist -> "playlist:${route.playlistId}"
        is Route.SettingsPage -> "section:${route.section}"
        is Route.Person -> "person:${route.name}"
        is Route.Genre -> "genre:${route.name}"
        is Route.Channels -> "channels:${route.url}"
    }

    private fun decode(entry: String): Route? {
        val what = entry.substringAfter(':', "")
        return when (entry.substringBefore(':')) {
            "home" -> Route.Home
            "library" -> Route.Library
            "browse" -> Route.Browse
            "settings" -> Route.Settings
            "audio" -> Route.Audio
            "search" -> Route.Search
            "continue" -> Route.ContinueWatching
            "next" -> Route.UpNext
            "history" -> Route.History
            "upcoming" -> Route.Upcoming
            "health" -> Route.LibraryHealth
            "match" -> Route.MatchFiles
            "year" -> Route.YearInReview
            "import" -> Route.ImportWatched
            "names" -> Route.NameHelp
            "video" -> what.toLongOrNull()?.let { Route.VideoDetails(it) }
            "show" -> Route.ShowDetails(what)
            "folder" -> what.substringBefore(':').toLongOrNull()?.let { Route.BrowseDir(it, what.substringAfter(':', "")) }
            "playlist" -> what.toLongOrNull()?.let { Route.Playlist(it) }
            "section" -> Route.SettingsPage(what)
            "person" -> Route.Person(what)
            "genre" -> Route.Genre(what)
            "channels" -> Route.Channels(what)
            else -> null
        }
    }
}
