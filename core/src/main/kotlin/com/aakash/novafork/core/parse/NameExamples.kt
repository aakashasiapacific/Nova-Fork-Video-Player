package com.aakash.novafork.core.parse

/** One line of Preferences' File Names page: a file, the folders it is in (outermost first) and how it is read. */
data class NameExample(val fileName: String, val folders: List<String>, val reads: ParsedName) {
    val path: String get() = (folders + fileName).joinToString("/")
}

data class NameExampleGroup(val title: String, val tip: String, val examples: List<NameExample>)

/**
 * What the File Names help page shows. NameExamplesTest runs every name through [NameParser], so
 * the page never promises a reading the app does not give.
 */
object NameExamples {
    private fun movie(file: String, title: String, year: Int?, folders: List<String> = emptyList(), resolution: String? = null) =
        NameExample(file, folders, ParsedName(ParsedKind.MOVIE, title, year, resolution = resolution))

    private fun episode(
        file: String,
        title: String,
        season: Int?,
        episode: Int?,
        folders: List<String> = emptyList(),
        end: Int? = null,
        name: String? = null,
        year: Int? = null,
        absolute: Int? = null,
        airDate: String? = null,
        resolution: String? = null,
    ) = NameExample(file, folders, ParsedName(ParsedKind.EPISODE, title, year, season, episode, end, name, absolute, airDate, resolution))

    val groups: List<NameExampleGroup> = listOf(
        NameExampleGroup(
            title = "Movies",
            tip = "The title, then the year. The year tells movies of the same name apart.",
            examples = listOf(
                movie("Heat (1995).mkv", "Heat", 1995),
                movie("Dune.Part.Two.2024.2160p.WEB-DL.mkv", "Dune Part Two", 2024, resolution = "2160p"),
                movie("01 - Iron Man (2008).mkv", "Iron Man", 2008),
            ),
        ),
        NameExampleGroup(
            title = "Shows",
            tip = "The show, then S and the season, E and the episode. A folder for the show and one for each season work too.",
            examples = listOf(
                episode("Severance.S01E02.mkv", "Severance", 1, 2),
                episode("Breaking Bad - 1x05 - Gray Matter.avi", "Breaking Bad", 1, 5, name = "Gray Matter"),
                episode("Friends S01E01-E02.mkv", "Friends", 1, 1, end = 2),
                episode("02 - Diversity Day.mkv", "The Office", 1, 2, folders = listOf("The Office (2005)", "Season 01"), name = "Diversity Day", year = 2005),
            ),
        ),
        NameExampleGroup(
            title = "Anime and Daily Shows",
            tip = "Anime may count its episodes without seasons. A daily show may use the date it aired.",
            examples = listOf(
                episode("[SubsPlease] Frieren - 12 (1080p).mkv", "Frieren", 1, 12, absolute = 12, resolution = "1080p"),
                episode("The.Daily.Show.2024.05.12.mkv", "The Daily Show", null, null, airDate = "2024-05-12"),
            ),
        ),
        NameExampleGroup(
            title = "Home Videos",
            tip = "A name straight from a camera or a messenger is kept as a home video and never looked up.",
            examples = listOf(
                NameExample("VID_20240501_123456.mp4", emptyList(), ParsedName(ParsedKind.UNKNOWN, "VID_20240501_123456")),
            ),
        ),
    )
}
