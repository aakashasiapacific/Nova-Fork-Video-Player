# Nova Fork: decisions

Part of the Nova Fork context set: start at `CLAUDE.md`. Source: the Claude Doc "Nova Fork: master context register", 12 Dec 2026, built from a word-for-word read of the Fable 5.2 chat (16 Oct to 2 Dec).

**Tags used below:**

- **\[Stated\]** his own words or an instruction he typed (quotes are verbatim, spelling kept).
- **\[Decided\]** recorded in the repo's docs or commits as the owner's decision.
- **\[Inferred\]** a conclusion drawn here from the evidence; check with him before relying on it.

## Vision and the bar

Nova Fork is meant to be a VLC-simple player that looks and feels like Apple's own apps: Apple TV for video, Apple Music for audio, Samsung's player for playback, and the ChatGPT Android app for speed. As of 15 Nov he said it does not reach that bar yet.

**In his words:**

- &#91;Stated\] Origin, 6 Oct: "I want to create a video player which is simple like vlc but with posters and backdrop functionality. For both mobile dpi and tablet dpi different ui and component."
- &#91;Stated\] 12 Oct: he dislikes Material UI and prefers "vlc apple tv app ui"; the target is "a complete ditto of apple tv app". In the original Nova Video Player "the posters and backdrop thing is seamless", with no setup hassle.
- &#91;Stated\] 16 Oct: the Audio tab "will be ditto of apple music"; "i want the maximum immersion" (no big title, clear status bar); big hero posters "so that swiping across them is ultra easy".
- &#91;Stated\] 2 Nov: "I really like how the chatgpt apps behaves on android it is close to perfection… I really like the ui and responsiveness of chatgpt, which is simple blank and snappy. And i want this desing in our app."
- &#91;Stated\] 27 Oct: "the video player still aint samsung ditto", so the player follows Samsung's (One UI) video player, not Apple's.
- &#91;Stated\] Repeated complaint, 3 Nov: "Our app looks cheap knock off side gig"; "the animations and everything in the app looks kinda cheap knockoff not professional. Think harder deeper."
- &#91;Stated\] 15 Nov: "Our app is not marking the bar which i have envisioned." (He sent screenshots with this; they have not been reviewed.)
- &#91;Stated\] 2 Nov: "this app aint for kids".
- &#91;Decided\] 19 Oct: iOS design language, not "fake iOS". Material giveaways (icons, ripples, chips, switches) were the reason it looked fake.

**What "the bar" means in practice** \[Inferred from the above and from what he kept and removed\]:

1. Nothing on screen should look like an Android or Material default.
2. Every motion is fast and plain; fancy motion that is slow, bouncy or jumpy gets removed.
3. No clutter: no pop-ups, no duplicated rows, no extra buttons where a gesture or menu already exists.
4. Copy the real app's layout exactly rather than inventing; he judges against Apple TV, Apple Music and Samsung's player side by side.

**Devices:** his Samsung Galaxy S21 FE (SM-G990B2, Snapdragon 888, Android 16, One UI) is the main test phone; there is also a tablet layout and he uses Samsung DeX. He has no PC or laptop.

## UI and design rules

The app is AMOLED black only, uses iOS's design language with Inter as the font, and copies Apple TV, Apple Music and Samsung's player as closely as possible. These rules are current as of build 286.

| Area | Rule | Source |
| --- | --- | --- |
| Theme | Pure black #000000, dark only. No light theme, no system switch. | \[Stated\] 16 Oct |
| Accent colours | Video, Search and Preferences use iOS blue. Audio uses Apple Music red (#FA2D48). Favourite heart stays red. | \[Stated\] 27 Oct ("Apple music kinda looks colorless so bring back the old reds") |
| Font | Inter (SF Pro may not ship on Android). iOS type scale: large titles bold, body 17. Title Case for headers, buttons, menus. | \[Decided\] builds 56, 59 |
| Icons | Framework7 Icons (SF Symbols style). Change icons only on the Preferences page. | \[Stated\] 2 Nov: "I dont want any icon to be changed except in the preferences page" |
| Preferences icons | Must not look like a cheap copy of iOS; adapt to iOS 27. Currently white outline glyphs, ChatGPT-style. | \[Stated\] 27 Oct, 2 Nov; \[Decided\] build 153 |
| Navigation | Bottom tabs in this order: Video, Audio, Preferences, Search. No app title at the top. Clear, transparent status bar. | \[Stated\] 16 Oct |
| Tab bar | Classic docked iOS bar, solid. Tapping a tab only changes its colour: no pill jump, no bounce. | \[Stated\] 3 Nov: "just the video outline gets colored nothing else" |
| Tablet | Tab bar on the right side, "much like iphone duo". Hero buttons on the right. No rubber stretch. | \[Stated\] 3 Nov |
| Large titles | Keep the elastic rubber stretch on phone. | \[Stated\] 2 Nov: "I like the title elastic rubber stretch dont remove that" |
| Motion | Fast and snappy like the ChatGPT app: 150 to 200 ms page, tab and menu changes, no bounce, no press shrink. Title pages open with a plain push, not a zoom. | \[Stated\] 2 Nov; \[Decided\] builds 149, 151 |
| Glass | Liquid glass defaults to the Tinted end of the Clear-to-Tinted slider. No tilt-following shine (battery). | \[Stated\] 27 Oct |
| Status bar | Soft fade under the clock, never a black band or dark block. | \[Stated\] 27 Oct and 2 Nov |
| Hero | Big, swipeable, page dots in white and grey. Blue Play pill as wide as allowed, glass star and "+" (Watchlist). Mute button at the bottom, not the top (thumb reach). Pages auto-advance. | \[Stated\] 16 Oct; \[Decided\] builds 98, 125 |
| Continue Watching | Progress line along the bottom of the thumbnail. | \[Stated\] 3 Nov |
| Search | Field at the top under the large title, as in Apple TV. No months or dates on the empty page. No Cancel button. | \[Stated\] 27 Oct; \[Decided\] build 117 |
| Video player | A "ditto" of Samsung's player: One UI line icons and glyphs. Nothing hidden behind ⋮: every action in rows under the seek bar. No player-owned brightness or volume swipes; volume keys show an iOS-style pill. | \[Stated\] 27 Oct, 16 Oct |
| Audio side | Apple Music copy: Library = Playlists, Favorites, Recently Played. Mini player shows on the Audio tab only. Now Playing has no volume slider or output button (the system does both). | \[Stated\] 27 Oct; \[Decided\] builds 95, 126, 136 |
| Choices | Pickers or switches, never typed lists. | \[Stated\] 4 Nov: "give me picker tick like you give i mnot typewriter" |
| Text | No sentences cut off with "…": wrap to a second line or fade. | \[Decided\] build 74 |
| Clutter | No pop-ups, toasts or HUDs after an action; the button itself shows the state. No rows shown twice. | \[Decided\] builds 117, 126 |

**More rules from 16 Oct to 9 Nov** (from the full read; the table above wins where they differ):

- &#91;Stated\] 16 Oct: brightness and volume belong to the system: "i dont like adjusting brightness in the app video player and also volume so adjusting volume should be system and brightness be system but about the volume change the animation should be ios style". The swipes were removed; volume keys show an iOS-style bar (right edge in portrait, along the top in landscape, fades after 1.5 s, not shown in picture-in-picture). Build 28.
- &#91;Stated\] 16 Oct, his answers to the opening questions: the library lives in the Video tab and network sources under Preferences; "+" adds to the Watchlist; one search, grouped by type; music from local files.
- &#91;Decided\] 16 Oct, his answer "Pause, no PiP": playing a video in the background is a setting, off by default; music keeps playing in the background; clearing the app from recents stops playback.
- &#91;Stated\] Hero video: 16 Oct "actually playing the long videos in hero poster aint that right so dont auto play it in posters Play only videos under one minute"; then 19 Oct "drop the idea of playing under one minute reels in hero". Nothing plays in the hero.
- &#91;Stated\] 16 Oct, tab bar size: "Nah i check the dock size it looking chopped apple tv developers are perfectly alright with its size". Don't shrink it. Also: "apple tv doesnot colors the tabs they are white and outlines so dont break the design language" (on 3 Nov he allowed only the tapped tab's outline to take the colour).
- &#91;Decided\] 16 Oct: the accent moved from orange to iOS blue #0A84FF; Apple Music red #FA2D48 is for the Audio side only. Settings was renamed "Preferences" with a person icon. The Search tab icon glows as in Apple TV (white disc in a grey pill).
- &#91;Stated\] App icon: he picked option D (a play symbol in a screen). A flat redo in the style of Shazam's iOS 27 icon was rejected: "Nah looks cartoonish previous D icon was alright but we can refine". D stayed as it was (build 35), later with a play symbol ("1 With play").
- &#91;Stated\] Answer of 19 Oct 11:45 (question card): hero in details-page style; the only strip on Home is Continue Watching; the endless timeline is Library › All videos; "Folders, sources and playlists": keep it, last.
- &#91;Decided\] 19 Oct: Library order is All videos, Movies, TV shows; no "Not identified" card; no "Recently added" text label; star button order is Play, star, "+".
- &#91;Stated\] 19 Oct: Now Playing closes by dragging anywhere, not only from the top: "Bad ergo why swiping minimising player screen is fucking at the top in apple music". "star placement is just out of place" led to a 32 dp star.
- &#91;Stated\] 19 Oct: videos with no TMDB match (camera roll, downloaded clips) show one frame, not a poster plus a backdrop; on 7 Nov he asked that they use the thumbnail the phone already makes, "like my samsung gallery app". Files named only by numbers show as "Video · 12 May 2024".
- &#91;Stated\] 19 Oct: "posters are shorter now hard to read", so title-page posters went from 112 to 150 dp.
- &#91;Stated\] 19 Oct 19:19: "Also our app looks fake ios apple design language like the star icon audio icon and many more things". This brought Framework7 icons, iOS switches, inset-grouped Preferences, iOS menus and dialogs and the iOS type scale (build 56).
- &#91;Stated\] 24 Oct: no pop-up after Favorite or Watchlist; the Search Cancel button "breaks the uniformity"; the favourite star is Apple Music's (red and white); the Watchlist "+" turns blue once added; a tick means watched, so other states need other icons ("tick means watched ???").
- &#91;Stated\] 25 Oct: "Complete eradication of empty spaces across the app"; pages end just above the tab bar. App size of 37.1 MB is fine.
- &#91;Stated\] 25 Oct, refresh: the iOS spinner was replaced by an X-style pull-down stretch with the app logo, which was then dropped: "White logo and fill in is kinda bad makes the app look cheap". The library re-scans and refreshes in the background instead.
- &#91;Stated\] 25 Oct: Library loses its Recently added, Movies and TV Shows links; the sources entry is named "Network, streams and playlists"; Search shows posters, not genres, as a "time based downloaded on device long scroll"; Preferences was "overly information dense heavy".
- &#91;Stated\] 26 Oct: the mini player doesn't show on the Video side; the Audio tab icon pulses in red while music plays. "Way too may bars moving".
- &#91;Stated\] 26 Oct: the pause screen fades "into black and white like netflix"; the end of a video looks "like samsung dex video players shows after completing the video".
- &#91;Stated\] 26 Oct: "Apple tv doesnot shows imdb rating in search page"; switches follow iOS 27; switch and accent colours: "In audio red in video blue not green adds character to our app".
- &#91;Stated\] 2 Nov: the Home rest mode (hero full screen, tab bar fades) starts after 6 seconds idle: "10 make it 6 seconds".
- &#91;Stated\] 3 Nov, tablet: hero buttons on the right, no rubber stretch in the tablet layout, navigation on the right "much like iphone duo". Keyboard support: "add keyuboard controls support in our app".
- &#91;Stated\] 3 Nov: poster style is a choice of three: "Only poster or only backdrop or both". A title-page header without the small poster is an optional setting ("set optional, Can be tweaked to preference").
- &#91;Stated\] 7 Nov: "I dont like when i open the app there is loading time And vlc has none".

## Features built

About 500 features are built across 286 builds; he picks new ones from numbered idea lists. The rejections below matter most, because re-suggesting them annoys him (9 Nov: "I SEE YOU HAVE INCLUDED PREVIOUSLY DISCARDED OPTIONS").

**Built, by area** (as of build 286):

- **Library:** device storage, picked folders, SMB, FTP, SFTP, NFS, DLNA, WebDAV, Jellyfin, Emby, Plex, IPTV (.m3u); file-name parser with TMDB matching; videos without a TMDB poster show the phone's own thumbnail over a blur of itself, like Samsung Gallery; folder exclusion; duplicate finder; Library Health; rename in library and Rename File; mark season or show watched; source colours; Coming Up; spoiler-safe episodes; collections; CSV export; backups.
- **Network and downloads (22 Dec, picks 21 to 30):** the next episode's start loads early; playback goes on when the Wi-Fi returns; downloads pause, resume and take whole seasons; Wi-Fi only switch; speed test per source; recent stream links; quality picker for .m3u8; DLNA TVs in the Cast list. A TV gets whole videos only, without the app's subtitles, audio track choice or speed; the phone's own server listens only while casting. Tried against a pretend TV, never a real one.
- **Home and title pages:** big hero (up to three new titles, then what is under way), Continue Watching, Up Next, Watchlist, cast, Starring and Director, trailers, Share Poster Card, 4K and quality badges, Surprise Me (random unwatched movie).
- **Player:** libVLC; silent resume at the exact second; chapters, Skip Intro and Credits (manual), frame preview while scrubbing, fine speed slider, subtitle styling and per-source language, software decoding per video, deinterlace, keyboard shortcuts, Capture, pinch fit or fill, Car Mode, sleep timer, Netflix-style pause screen.
- **Music:** Apple Music-style library, Now Playing as a real sheet with a flying cover, synced lyrics (.lrc, optional LRCLIB), crossfade and gapless, equaliser, smart shuffle, Shuffle Albums, Shortest Song filter, sleep timer, Resume on Headphones, ReplayGain.
- **22 December, his 46 picks:** `docs/ROUND-5-PICKS.md` says which are built, with the commit. He said "build all of them, keep both search additions", then "keep working and dont ask me".
- **System:** widgets (also on the lock screen), Quick Settings tile, Wake-on-LAN, Wi-Fi server discovery, continue from another device (Jellyfin, Emby, Plex), fingerprint lock for hidden videos, crash reporter, diagnostics.


## Build and test workflow

- **No local Android build.** The cloud machine has no Android SDK. Every APK is built by GitHub Actions (`.github/workflows/build.yml`) in the repo `aakashasiapacific/nova-fork-video-player`.
- **Build job:** `:core:test assembleRelease`. The APK goes to the `apk` branch as `NovaFork-latest-arm64-v8a.apk` and `NovaFork-<N>-arm64-v8a.apk`. A failed build writes its log to the `ci-logs` branch; read it there.
- **Screens job:** `:app:testDebugUnitTest` (Robolectric and Roborazzi) puts screenshots on the `screens` branch. Look at them before telling him a UI change is done.
- **Versioning:** `versionCode` is the GitHub run number and `versionName` is `1.0.<run number>`, so the build number he sees is the run number.
- **Work in progress:** put `[skip ci]` in commits that shouldn't build.
- **The `core` module** is plain Kotlin and can be tested in the cloud with a Google Maven mirror.
- **Regex:** Android uses ICU. Escape literal `[ ] { }`. `tools/regex-check` runs in CI because an unescaped `}` once broke the whole scan.
- **His phone:** Samsung Galaxy S21 FE on Android 16 (One UI). He installs the arm64 APK.
- **After every green build:** send him the direct link to the arm64 APK only. \[Stated\]: "I need this one only not the zip", "Only arm".
- **Download link that works without Claude:** https://github.com/aakashasiapacific/Nova-Fork-Video-Player/raw/apk/NovaFork-latest-arm64-v8a.apk always holds the newest build that passed; a failed build never replaces it. He asked for this on 1 Dec, when his subscription was about to end ("find any way by which i can download the latest apk"). He may need to sign in to GitHub on the phone.
- **Version:** Preferences › About shows "Version 1.0.\<build>", so he can tell which build he has.
- **"Hold" means hold.** On 9 Nov he said "hold this task for next 5 hours"; when the timed reminder fired, Claude didn't restart on its own, because a reminder is not his word. Wait for him to say go ("go", "keep working").
- **Ultracode sessions are short and end on hold:** "Ultracode for 5 minutes" (10 Nov) and "Ultracode for 10minutes and then hold" (12 Nov). Claude ran three helpers, checked each helper's change (one wouldn't have compiled), pushed once, sent the link and held. Afterwards he asked "What did you do in these 10 minutes?", so end with a plain list of what was built.
- **Round 3 (9 Nov):** his picks from a numbered features and polish list were built across builds 230–265 (for example IPTV channels page, source colour dots, subtitle language per source, filter by source, folder bookmarks, Share Poster Card, focus rings, Home row stagger, Search tiles and grouped results). Items found already built were reported, not rebuilt.
- **When the library looks wrong:** ask for the diagnostics in Settings › About first.
- **Never claim a fix works on his phone** until he says so.

**How he likes to work with you:**

- One agent at a time. Helper agents only when he says "Ultracode".
- He watches usage and sets time boxes, for example "work for 45min and then pause" and "Ultracode for 10minutes and then hold". Stop when the time is up.
- When he has picked the work: "keep building and dont ask me" and "All in one go not in batches".
- New ideas go to him as numbered lists; he answers yes or no by number. Don't re-offer anything he declined.
- He has extra weekly credit until about 8 January 2027 for fine-tuning (from the repo notes).

* &#91;Stated\] 2 Nov: "Nah i like the one agent at a time way i dont like creating gazillion new chats i like every thing organished" and "Hey dont run agents it's eating up my limits". On 3 Nov he asked for six agents, and on 4 Nov said "Star working without agents".
* &#91;Stated\] Models he chose: "Keep building on opus 5.5 medium" (3 Nov), "All in one go sonnet 5.5 high" (7 Nov). He asks for model advice; give a straight pick.
* &#91;Stated\] He checks in with "Whats the update", "Green ??" and "Download link": answer with where the build stands and the arm64 link.
* &#91;Stated\] Idea lists come complete in one reply and without anything he declined: "I SEE YOU HAVE INCLUDED PREVIOUSLY DISCARDED OPTIONS", then "NOW IT IS MESSED UP GIVE ME THE FULL IDEAS IN ONE REPLY" (9 Nov).
* &#91;Stated\] Long lists go out as tick boxes: "give me picker tick like you give i mnot typewriter" (4 Nov).
* &#91;Stated\] 19 Oct, going to sleep: "keep improvising keep building keep de cluttering keep adding me things and work on apple music dittoing even more precisely".

## Technical decisions and constraints

- **App:** Android video and music player, package `com.aakash.novafork`, Kotlin with Jetpack Compose. Modules: `core/` (plain Kotlin: parser, matching, models) and `app/`.
- **Fixed toolchain:** AGP 8.11.1, compileSdk and targetSdk 36, minSdk 26, Java 17, Kotlin 2.0.21, KSP 2.0.21-1.0.28.
- **Fixed libraries:** Compose BOM 2024.12.01 (Material 3 1.3.1, `material-icons-core` only), Lifecycle 2.8.7, Room 2.6.1, Coroutines 1.9.0, kotlinx-serialization 1.7.3, OkHttp 4.12.0, Coil 2.7.0 (`coil.*`, not `coil3`), smbj 0.13.0, activity-compose 1.9.3, core-ktx 1.13.1, profileinstaller 1.4.1, work-runtime 2.9.1. Tests: JUnit 4, Robolectric 4.14.1, Roborazzi 1.32.2.
- **libVLC 3.7.2 is pinned.** Version 3.7.3 and later need Kotlin 2.2.
- **Nothing else may be added** (`docs/ARCHITECTURE.md`): no Hilt, no Navigation-Compose, no DataStore, no `material-icons-extended`, no Accompanist.
- **Font:** Inter (regular, medium, semibold, bold).
- **Database:** Room, now version 10 (own ratings, notes and details language in `title_notes`). Every schema change needs a migration; his watch history must never be wiped.
- **Code conventions:** no wildcard imports; no `!!` on data from disk or network; always rethrow `CancellationException`; strings inline in English; contract files keep their public API.
- **Heavy work off the main thread.** Stopping libVLC on the main thread caused the tab stutter; the app must feel "ultra fast and snappy".
- **Online extras are opt-in** (lyrics from LRCLIB or Deezer, TMDB matching). The app must work offline from the phone's own files.
- **Online radio and podcasts:** station names are looked up in radio-browser.info (free, no key), and only what is typed is sent. Station, podcast and stream links that hold a password or token stay out of a backup made without passwords.
- **Own subtitle font:** libVLC on Android draws plain subtitles only in system fonts, so .srt and .vtt files are handed to it as .ass (`core/subs/OwnFontSubtitles.kt`). The font file is not in backups.
- **Tablet show page follows "Title page header"** \[Inferred\]: as the tablet movie page does, so a poster shows only with "Poster and Backdrop". Not his words; tell him.
- **No paid API keys or paid servers** \[Decided\]: listed among the ruled-out things when round 4 was drawn up (1 Dec).
- **No effects that cost battery or stability:** no tilt sensors, no heavy blur libraries.

## Open issues and choices waiting for him

1. **Phone test of builds 242–286.** Nothing after build 241 is confirmed. Ask him to install the newest arm64 APK and say what is wrong before building more on top.
2. **Round 4 picks.** `docs/IDEAS-ROUND-4.md` lists 100 UI ideas and 100 features (1 Dec). Built so far: UI 3, 42, 48, 51, 55, 59 and features 9, 15, 21, 25, 39, 53, 65. UI 68 was left out on purpose. Ask him for the numbers he wants.
3. **Three draft pull requests.** PR #1 (`ccr-d205f787-t31r46` into `main`), PR #2 (`ccr-987fc293-7gnds9` into PR #1's branch, the newest work) and PR #3 (Indian release names, which he declined to merge). `main` is far behind; ask him before merging anything.
4. **Screenshots from 15 Nov** that he called "not the bar" were fixed in a pass, but he hasn't said whether the result meets the bar.
5. **Samsung (One UI) player** was built from memory, not matched to a screenshot.
6. **Apple TV screenshots** from his brother's iPhone 17 were mentioned as a reference but never added to the spec.
7. **OpenSubtitles API key** was never sent, so subtitle downloads can't work yet.
8. **Room schema 9** (inferred): the database is at version 9, but `app/schemas` stops at `8.json`. Check that the schema export is committed.
9. **Stale notes** (inferred): `HANDOFF.md` still says the database is version 5 in places. Update it when you next touch the docs.
10. **What builds 273–286 added** was sent to him on 2 Dec after he asked "what did you implemented ??": 13 items (A–B Repeat, Volume Boost, language track names, episode name in the player, Up Next end time, blue speed pill, Surprise Me, Watchlist and Favorites sort, rounded watched line, Shuffle Albums, Shortest Song, cover-colour glow, Search × and mic crossfade). On 12 Dec he had three of them removed: A–B Repeat, Volume Boost and language track names.
11. **Round 3's full idea list is lost.** Claude noted on 1 Dec that last round's list text was no longer saved, so a few round 4 ideas may repeat ones he passed on. Check `docs/REDESIGN-IDEAS.md` before offering anything.
12. **Search field tucking away** (round 3 polish 61, build 262): the field now slides up out of sight as you scroll. That reverses an earlier choice to pin it under the title, and Claude asked him to say if he'd rather keep it fixed. He never answered.

**Conflicts found in the full read** (check with him):

- **Settled 12 Dec:** A–B repeat, Volume Boost above 100% and language names in the track menus had all been declined before, came back in round 4 and were built on 1 Dec without his pick. Asked about them, he said "Remove all 3". They were removed in commit `fdc1f8c` (reverting `22d3341`, `3dbdcba` and `bfe9744`).
- **Renaming:** on 3 Nov 07:46 he declined renaming only the shown title ("it should be file rename"), then picked "Rename how a movie or show is shown in the app, without touching the file" on 3 Nov 15:55. Ask which he wants.
- **Reversed to yes later** (the newer answer stands): hiding a video (no 3 Nov 07:46, yes 3 Nov 14:03 and 9 Nov); filter by source (no 4 Nov, yes 9 Nov); two subtitle languages at once (no 3 Nov, yes 9 Nov).
