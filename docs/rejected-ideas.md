# Nova Fork: rejected ideas

Part of the Nova Fork context set: start at `CLAUDE.md`. Source: the Claude Doc "Nova Fork: master context register", 12 Dec 2026, built from a word-for-word read of the Fable 5.2 chat (16 Oct to 2 Dec). Check this file before offering any idea: he notices re-offers ("I SEE YOU HAVE INCLUDED PREVIOUSLY DISCARDED OPTIONS").

**Tags used below:**

- **\[Stated\]** his own words or an instruction he typed (quotes are verbatim, spelling kept).
- **\[Decided\]** recorded in the repo's docs or commits as the owner's decision.
- **\[Inferred\]** a conclusion drawn here from the evidence; check with him before relying on it.

## Rejected, declined and deferred

**Rejected or removed** (do not bring these back unless he asks):

| Item | What happened | His reason |
| --- | --- | --- |
| Start Over / "play from here?" pop-ups | Removed (build 148); resume silently at the exact second, or from zero if never started | \[Stated\] 2 Nov: "i dont like the interruptions like mx player… These things can be done by hands so why clutter ???" |
| Kids mode | Rejected | \[Stated\] 2 Nov: "this app aint for kids" |
| Auto-skipping recap chapters | Built in build 153, then reverted | \[Stated\] 3 Nov: "Nah dont skip recap chapters automatically" |
| Deleting files (videos, songs, albums), Recently Deleted | Removed (build 124); playlists can still be deleted | \[Decided\] build 124: shows couldn't be deleted but movies could, "which did not add up" |
| Jumping tab pill, bouncy tab animation | Removed (build 187) | \[Stated\] 3 Nov: "I dont like those jumping thing… i want my app to be ultra fast and snappy" |
| Zoom from poster into title page | Replaced by a plain push (build 151) | \[Stated\] 2 Nov: the animation "is erratic" |
| Pull to enlarge the backdrop | Removed (build 136) | \[Stated\] 27 Oct |
| Dark band under the status bar | Replaced by a soft fade | \[Stated\] 27 Oct, 2 Nov ("black blur in status bar") |
| Months and dates on the empty Search page | Removed; bare poster wall | \[Stated\] 27 Oct |
| Search Cancel button | Removed (build 117) | \[Decided\]: "it broke the uniformity" |
| White logo on launch and pull to refresh | Removed (build 123) | \[Decided\]: "looked cheap" |
| Pop-up HUD after Favorite or Watchlist | Removed (build 117) | \[Decided\]: the buttons show the state |
| Floating capsule tab bar, shrinking dock | Replaced by the classic docked bar (build 109) | \[Decided\] |
| Clips playing in the hero | Dropped (build 51) | \[Decided\] |
| Now-playing bars everywhere | Only on the Audio tab icon, in red (build 127) | \[Decided\]: "too many bars moving" |
| Volume slider and output button in Now Playing | Removed (build 95) | \[Decided\]: the system control centre does both; "the app stays clean" |
| ⋮ menu in the player | Removed; actions in rows under the seek bar (build 136) | \[Stated\] 27 Oct: "dont hide Anything in three dots" |
| Movies, TV Shows filters on the front of All Videos | Moved into the sort menu | \[Stated\] 2 Nov |
| Song lengths in song lists | Left out on purpose | \[Decided\] 1 Dec: Apple Music's own lists don't show them |
| Tilt-following glass shine | Not built | \[Decided\]: battery |
| Haze frosted-glass library | Removed (build 109) | Crash on his Android 16 phone |
| Termux study of the ChatGPT app's UI | Declined | \[Stated\] 3 Nov: "Nah too much hassle" |
| A–B repeat, Volume Boost above 100%, language names in track menus | Built 1 Dec without his pick, removed 12 Dec (commit fdc1f8c) | \[Stated\] 12 Dec: "Remove all 3" (each had been declined before) |

**Declined by number** (his answers to Claude's numbered idea lists; quotes are his). A later yes overrides an earlier no; those reversals are listed under Open issues.

- 24 Oct: bouncing tab icons (7); A–Z letter index on All Videos ("nah this aint our phone book").
- 25 Oct: blue dot on new videos (9); hero sound fading (21: "we have removed shorts from the hero").
- 26 Oct: "More Like This" row (7); Unwatched filter (8); glass shine that follows the phone's tilt ("no unnecessary battery drain").
- 2 Nov morning: episode thumbnails that fill as you watch (4); album tint on album pages (6); A–B repeat (15); smart playlists (17); Kids profile (23).
- 2 Nov afternoon: "Resume from 42:10 or start over?" capsule (12); picture-in-picture for music (15: "nah apple music dont have it"); parental PIN (20: "this app aint for kids"). Smart next-episode downloads (17) were deferred: "in future builds not now".
- 3 Nov 07:38: one-hand reach pull-down (4); brightness and volume edge swipes (8).
- 3 Nov 07:46: pinch to zoom the picture (3); two subtitle tracks at once (4); battery check on the end time (6); Recently Added row on Home (7); dropping old Continue Watching items after 30 days (8); renaming only the shown title (9: "nah it should be file rename"); folder view toggle (10); hiding a video (11); pull down for Quick Search (16).
- 3 Nov 13:37: next episode downloads on Wi-Fi (1); A–Z letter strip (2); A–B repeat (5); "Because you watched…" row (11).
- 3 Nov 14:03: genre rows on Home (3); Unwatched filter (4); keeping a video's sound playing when locked (7); voice search (12).
- 3 Nov 15:55: rating as plain text instead of a chip (4); "use this frame as poster" (25); your own collections (26); volume boost above 100% (30); tap an album cover for full screen (37); long-press an album to Shuffle (39); separate equaliser for headphones and speaker (40); quality chips in Search (45). Idea 38, a Folders view in Music: "you decide maybe yes".
- 4 Nov: Recently Added row (1); Top Rated row (2); time-of-day greeting (4); smart collections (11); decade filter (12); filter by source (13). Android Auto (46): "Skip". Picks for 17–50 went through a question card and were not recovered.
- 9 Nov round 3, features not picked: rule-based smart video playlists (1); renaming seasons (3); specials hidden by default (4); merging split shows (5); preferring or avoiding SDH subtitles (13); choosing the watched threshold (19); marking watched at the credits (20); resuming a few seconds early (22); absolute anime episode numbers (28); "Previously on" summary (34); GIF of the last 5 seconds (43); audio boost above 100% (44); brightness, contrast and saturation controls (46); pinch to resize subtitles (51); album sort options (53); hiding very short tracks (57); a play queue for videos (58); album artist versus track artist switch (60); free pinch-zoom with panning (63); looping a video (64); shuffling a show's episodes (65); mono and balance (69); Top Songs on artist pages (75); music by genre (76) and by decade (77); disc headings in albums (79); queue history (80); bit depth and sample rate on Now Playing (83); play counts on song rows (84); Android Auto (86); a visualiser (88); clearing the picture cache (92); Google Assistant (99).
- 9 Nov round 3, UI polish not picked: running times as "1 h 52 m" (3); red remove-type menu items (6); See All tile at row ends (7); pickers opening at the current choice (12); clear (x) button in text fields (16); grey year under grid titles (20); more line spacing in the overview (24); a Play button that stays on screen (30); bigger mini player play target (31); two-line album titles (35); languages written in full in audio and subtitle menus (36); grey artist under album titles (38); long-press to copy the timestamp (42); fit-mode name flash (43); next song's title under Now Playing controls (47); rounded cover with shadow in the mini player (52); clock and battery in the player (53); About page with a large icon (59); category tiles on empty Search (63); results grouped by type (64); counts beside sort filters (65); large-title crossfade into the top bar (70); a tick at the end of a row (76); separators starting at the text (87); blue only for links and actions (88); tap the version to copy it (100).
- 7 Nov (200 ideas on a tick page): he picked new ideas 1, 2, 3, 5, 7, 8, 11, 16, 25, 27, 28, 32, 33, 36, 38, 39, 40, 42, 44, 46, 49, 50, 51, 53, 54, 55, 56, 58, 61, 62, 63, 64, 67, 69, 70, 71, 72, 73, 75, 77, 78, 79, 81, 82, 83, 84, 90, 91, 93–100, and UI polish 2–7, 9, 11, 13–19, 21–27, 30, 31, 36–40, 43, 45, 52, 53, 55, 57–60, 62, 66–79, 82, 84, 85, 87, 89–97, 99, 100. The idea texts were on the page, which no longer opens, so the unpicked ones can't be named.

**Deferred by him:**

- Android Auto: "Skip" (4 Nov), and not picked in round 3 (9 Nov). It needs a car or a PC emulator to test.
- Smart downloads of the next episode: "17 in future builds not now" (2 Nov), then "1 no" when offered again on 3 Nov. Treat it as declined for now.
- A "spotiflac like feature" (downloading songs in the best quality) was an idea he raised on 26 Oct. \[Inferred\] It was not built; ask before starting it.
- Round 4: 100 UI ideas and 100 features in `docs/IDEAS-ROUND-4.md`, offered 1 Dec, waiting for his picks; about 13 were built that night.

## Never do again

1. Never add a pop-up that asks something he can do by hand (Start Over, "resume from here?", confirmation HUDs). Resume silently.
2. Never re-suggest an idea he has declined. Check the rejected table first.
3. Never auto-skip recaps or other content on his behalf.
4. Never hide actions behind a ⋮ menu in the player.
5. Never add bouncing, jumping or shrinking animations, or anything that makes the app feel slower.
6. Never put kids features in this app.
7. Never bring back deleting media files from inside the app.
8. Never add a library outside the fixed list, or upgrade libVLC past 3.7.2 without moving to Kotlin 2.2 on purpose.
9. Never use an unescaped `[ ] { }` in a regex.
10. Never tell him something works on his phone before he has tested it.
11. Never send the zip or the full APK set; send the arm64 APK link only.
12. Never merge a pull request without his word; he declined PR #3.
13. Never run several agents at once unless he says "Ultracode", and never run past a time box he set.
14. Never build a feature that needs a paid key or a paid server.
15. Never copy a feature just because another app has it if Apple Music or the reference app doesn't do it that way ("nah apple music dont have it").
