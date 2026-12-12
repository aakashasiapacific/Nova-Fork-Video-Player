# CLAUDE.md: Nova Fork

Context for Claude Code and any other agent working on Nova Fork, the owner's (Aakash's) Android video and music player. Read the quick rules first; the full register follows. Last updated 12 Dec 2026 (build 286). A fuller copy lives in the Claude Doc "Nova Fork: master context register".

**Authority:** his newest message in the current chat, then this file, then `docs/REDESIGN-IDEAS.md`, then `docs/APPLE-TV-SPEC.md`.

## Quick rules

**The vision.** "Simple like vlc but with posters and backdrop functionality." Video side copies the Apple TV app, Audio side copies Apple Music, the player copies Samsung's (One UI) video player, and speed matches the ChatGPT Android app ("simple blank and snappy"). As of 15 Nov he said: "Our app is not marking the bar which i have envisioned."

**Design.**
- Pure black #000000, dark only. iOS design language, never Material defaults. Font: Inter.
- iOS blue for Video, Search, Preferences; Apple Music red (#FA2D48) for Audio.
- Tabs: Video, Audio, Preferences, Search. Docked bar, colour change only, no pill or bounce. Tablet: tab bar on the right.
- Motion 150 to 200 ms, plain push, no bounce, no press shrink. Keep the large-title rubber stretch on phone.
- Status bar: soft fade, never a black band. Search field at the top. Player: every action in rows under the seek bar, nothing behind a three-dot menu.
- Change icons only on the Preferences page. Pickers or switches, never typed lists. No text cut off with an ellipsis.

**Never.**
- No pop-ups or "resume from here?" prompts (resume silently at the exact second); no toasts or HUDs after an action.
- Never re-offer an idea he declined (see the rejected table). He noticed once: "I SEE YOU HAVE INCLUDED PREVIOUSLY DISCARDED OPTIONS".
- No auto-skipping recaps, no kids mode, no deleting media files in the app, no jumping or bouncy animations.
- No new libraries outside the fixed list (no Hilt, Navigation-Compose, DataStore, material-icons-extended, Accompanist). libVLC stays at 3.7.2.
- No features that need a paid API key or a paid server.
- Never claim a fix works on his phone until he confirms. Never merge a PR without his word.

**Build and test.**
- No local Android SDK. GitHub Actions builds everything: `:core:test assembleRelease` puts the APK on the `apk` branch; failures go to `ci-logs`; Roborazzi screenshots go to `screens`. Build number = run number. `[skip ci]` for WIP.
- Escape literal `[ ] { }` in regex (ICU); `tools/regex-check` runs in CI.
- After each green build, give him the direct link to the arm64 APK only ("I need this one only not the zip").
- Permanent download link (newest passing build, works without Claude): https://github.com/aakashasiapacific/Nova-Fork-Video-Player/raw/apk/NovaFork-latest-arm64-v8a.apk
- His phone: Galaxy S21 FE, Android 16, One UI. He has no PC.

**Working with him.**
- "Hold" means hold: a timed reminder is not his go-ahead; wait for his word.
- Ultracode sessions are time-boxed ("Ultracode for 10minutes and then hold"): helpers, check each change, push once, send the link, hold, then list what was built.
- One agent at a time; helper agents only when he says "Ultracode". Respect his time boxes ("work for 45min and then pause").
- Once he has picked: "keep building and dont ask me", "All in one go not in batches".
- Offer ideas as numbered lists; he answers yes or no by number.
- If the library looks wrong, ask for Settings › About diagnostics first.

**Where things stand (12 Dec).** Last phone-confirmed build: 241 (inferred). Builds 242–286 untested. Round 4 picks pending in `docs/IDEAS-ROUND-4.md` (13 items built on 1 Dec; round 3's list text is lost). PRs #1, #2, #3 are drafts; he said "No" to merging PR #3. Room DB is version 9 but `app/schemas` stops at 8.json (check).

**Code conventions.** No wildcard imports; no `!!` on disk or network data; rethrow `CancellationException`; inline English strings; contract files keep their public API; heavy work off the main thread.

---

# Full register


## How to use this file

This is the single source of context for anyone, human or AI agent, working on Nova Fork: what the owner (Aakash) wants, what he has rejected, what is built, what broke and what is still open. Read it before touching code, and update it when he decides something new.

**Order of authority:** his newest message in the current chat, then this file, then `docs/REDESIGN-IDEAS.md`, then `docs/APPLE-TV-SPEC.md`.

**Tags used below:**

- **\[Stated\]** his own words or an instruction he typed (quotes are verbatim, spelling kept).
- **\[Decided\]** recorded in the repo's docs or commits as the owner's decision.
- **\[Inferred\]** a conclusion drawn here from the evidence; check with him before relying on it.

**Sources read (12 Dec 2026):** his 125 messages from the Claude Code chat "Nova Fork Fable 5.2" between 26 Oct and 16 Nov; his 57 messages from "Nova Fork Fable 5.1" (6 to 16 Oct); the repo's `HANDOFF.md`, `docs/REDESIGN-IDEAS.md`, `docs/IDEAS-ROUND-4.md`, `docs/ARCHITECTURE.md` and 373 commits on branch `ccr-987fc293-7gnds9` (to build 286, 1 Dec); the earlier feature map; and his saved notes on the project.

**Update, 12 Dec:** the Fable 5.2 chat is being read word for word, backward from the end, his messages and Claude's replies. Read in full so far: 9 Nov 11:50 UTC to 2 Dec (round 3 building on 9 Nov, the Ultracode sessions of 10 and 12 Nov, the 15–16 Nov fine-tuning pass, and the 1–2 Dec night session). The chat was idle 12–15 Nov and 16 Nov–1 Dec.

**Still to read:** everything before 9 Nov 11:50 UTC in the Fable 5.2 chat, which includes Claude's replies from 16 Oct to 9 Nov and his messages from 16 to 26 Oct. Each read covers only one to three minutes of the chat, so this continues with next week's free credit from the exact point saved in `RESUME-fable52-read.md` (project files, `nova-fork` folder). Until then, his decisions for 16–26 Oct come from `docs/REDESIGN-IDEAS.md`.

## Vision and the bar

Nova Fork is meant to be a VLC-simple player that looks and feels like Apple's own apps: Apple TV for video, Apple Music for audio, Samsung's player for playback, and the ChatGPT Android app for speed. As of 15 Nov he said it does not reach that bar yet.

**In his words:**

- [Stated\] Origin, 6 Oct: "I want to create a video player which is simple like vlc but with posters and backdrop functionality. For both mobile dpi and tablet dpi different ui and component."
- [Stated\] 12 Oct: he dislikes Material UI and prefers "vlc apple tv app ui"; the target is "a complete ditto of apple tv app". In the original Nova Video Player "the posters and backdrop thing is seamless", with no setup hassle.
- [Stated\] 16 Oct: the Audio tab "will be ditto of apple music"; "i want the maximum immersion" (no big title, clear status bar); big hero posters "so that swiping across them is ultra easy".
- [Stated\] 2 Nov: "I really like how the chatgpt apps behaves on android it is close to perfection… I really like the ui and responsiveness of chatgpt, which is simple blank and snappy. And i want this desing in our app."
- [Stated\] 27 Oct: "the video player still aint samsung ditto", so the player follows Samsung's (One UI) video player, not Apple's.
- [Stated\] Repeated complaint, 3 Nov: "Our app looks cheap knock off side gig"; "the animations and everything in the app looks kinda cheap knockoff not professional. Think harder deeper."
- [Stated\] 15 Nov: "Our app is not marking the bar which i have envisioned." (He sent screenshots with this; they have not been reviewed.)
- [Stated\] 2 Nov: "this app aint for kids".
- [Decided\] 19 Oct: iOS design language, not "fake iOS". Material giveaways (icons, ripples, chips, switches) were the reason it looked fake.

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

## Features: built, rejected and deferred

About 500 features are built across 286 builds; he picks new ones from numbered idea lists. The rejections below matter most, because re-suggesting them annoys him (9 Nov: "I SEE YOU HAVE INCLUDED PREVIOUSLY DISCARDED OPTIONS").

**Built, by area** (as of build 286):

- **Library:** device storage, picked folders, SMB, FTP, SFTP, NFS, DLNA, WebDAV, Jellyfin, Emby, Plex, IPTV (.m3u); file-name parser with TMDB matching; videos without a TMDB poster show the phone's own thumbnail over a blur of itself, like Samsung Gallery; folder exclusion; duplicate finder; Library Health; rename in library and Rename File; mark season or show watched; source colours; Coming Up; spoiler-safe episodes; collections; CSV export; backups.
- **Home and title pages:** big hero (up to three new titles, then what is under way), Continue Watching, Up Next, Watchlist, cast, Starring and Director, trailers, Share Poster Card, 4K and quality badges, Surprise Me (random unwatched movie).
- **Player:** libVLC; silent resume at the exact second; chapters, Skip Intro and Credits (manual), frame preview while scrubbing, fine speed slider, A–B repeat, Volume Boost (125, 150, 200%), subtitle styling and per-source language, track names read as languages, software decoding per video, deinterlace, keyboard shortcuts, Capture, pinch fit or fill, Car Mode, sleep timer, Netflix-style pause screen.
- **Music:** Apple Music-style library, Now Playing as a real sheet with a flying cover, synced lyrics (.lrc, optional LRCLIB), crossfade and gapless, equaliser, smart shuffle, Shuffle Albums, Shortest Song filter, sleep timer, Resume on Headphones, ReplayGain.
- **System:** widgets (also on the lock screen), Quick Settings tile, Wake-on-LAN, Wi-Fi server discovery, continue from another device (Jellyfin, Emby, Plex), fingerprint lock for hidden videos, crash reporter, diagnostics.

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

Many other ideas were declined by number (for example "4 no 6 no 15 no 17 no 23 no" on 2 Nov). Those lists sit in Claude's replies in the Fable 5.2 chat and were not read for this file, so check there before re-offering an old idea.

**Deferred by him:**

- Android Auto: "Skip" (4 Nov); needs a car or a PC emulator to test.
- "in future builds not now" (2 Nov, idea 17 of that list; the idea itself isn't recorded here).
- Round 4: 100 UI ideas and 100 features in `docs/IDEAS-ROUND-4.md`, offered 1 Dec, waiting for his picks; about 13 were built that night.

## Bugs and fixes

Status words: **Confirmed** means he said it works on his phone. **Fixed (untested)** means a green build with the fix, but no word from him on the phone. Build numbers are GitHub Actions run numbers.

| When | Problem | Cause and fix | Status |
| --- | --- | --- | --- |
| 12 Oct | Crash after granting all-files access (build 8) | Fixed in the next builds | Confirmed (later builds ran) |
| 14–16 Oct | Videos without a poster not showing; scan found nothing | `ReleaseTokens` BRACKETS regex had an unescaped `}`, which Android's ICU regex rejects. Escaped in builds 23–24; `tools/regex-check` added to CI | Confirmed 16 Oct: "installed it, videos show now" |
| Oct | TMDB posters, scan, watched marks, Audio tab | Built and checked | Confirmed build 28 |
| Late Oct | Haze frosted glass crashed library pages on Android 16 | Haze removed (build 109) | Fixed |
| Late Oct | Crash when swiping from Audio to Video | Fixed in build 114 | Fixed (untested) |
| Late Oct | Stutter on tab change | libVLC was stopped on the main thread; moved off it (build 118) | Fixed (untested) |
| Late Oct | Album cover blinked or left a ghost during the fly-up | Fixed in builds 103 and 107 | Fixed (untested) |
| Late Oct | Refresh logo timing | Fixed in build 122, then the logo was removed (build 123) | Closed |
| 2 Nov | Black blur band in the status bar | Soft fade, and status-bar icons now follow the picture (build 141) | Fixed (untested) |
| 2 Nov | Hero to title page animation "erratic" | Zoom replaced with a plain push (build 151) | Fixed (untested) |
| 7 Nov | Slow start, loading screen shown before VLC was ready | Last Home screen drawn at once from cache, plus a baseline profile (build 211) | Fixed (untested) |
| Nov | Coming Up icon colour wrong in one theme | Theme attribute fixed | Fixed (untested) |
| 15–16 Nov | Fine-tuning pass after he said the app wasn't at the bar: about twenty fixes, checked in the build screenshots. Lines under the title-page picture removed; one glass Back circle everywhere; titles fade only when cut off, never "…"; caption spacing; Search tiles three across; solid phone tab bar; evenly spaced player buttons; portrait seek-bar times aligned; one icon per Preferences row, outline icons throughout; pop-up titles in Title Case; form buttons aligned with fields; tablet tab name fits, episodes clear the tab bar, dates read "17 Jan 2025" | Builds about 262–271 | Fixed (untested) |
| 16 Nov | Indian release names misread; "Scam 1992 S01E01" took 1992 as the year | Parser fix on branch `ccr-indian-release-names`, PR #3, build 272 (inferred: build 273 onward came from the main work branch on 1 Dec) | Not merged: he said "No" to merging |
| 1 Dec | Build 284 failed: `Unresolved reference 'spotColor' / 'ambientColor'` in `MusicPlayerUi.kt` | Renamed to `spotShadowColor` / `ambientShadowColor` (commit `1004089`) | Build 286 green, untested |

**Last build he confirmed on the phone:** build 241 (inferred from the project's notes of 11 Dec). Everything in builds 242–286 is untested on his Galaxy S21 FE.

**Never tested on a device at all** (inferred from the repo notes): background audio and lock-screen controls, Chromecast, network servers (SMB, Jellyfin and the rest), subtitle downloads, most of the music player, the volume pill.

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
10. **What builds 273–286 added** was sent to him on 2 Dec after he asked "what did you implemented ??": 13 items (A–B Repeat, Volume Boost, language track names, episode name in the player, Up Next end time, blue speed pill, Surprise Me, Watchlist and Favorites sort, rounded watched line, Shuffle Albums, Shortest Song, cover-colour glow, Search × and mic crossfade). He hasn't reacted to them yet.
11. **Round 3's full idea list is lost.** Claude noted on 1 Dec that last round's list text was no longer saved, so a few round 4 ideas may repeat ones he passed on. Check `docs/REDESIGN-IDEAS.md` before offering anything.
12. **Search field tucking away** (round 3 polish 61, build 262): the field now slides up out of sight as you scroll. That reverses an earlier choice to pin it under the title, and Claude asked him to say if he'd rather keep it fixed. He never answered.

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

## Technical decisions and constraints

- **App:** Android video and music player, package `com.aakash.novafork`, Kotlin with Jetpack Compose. Modules: `core/` (plain Kotlin: parser, matching, models) and `app/`.
- **Fixed toolchain:** AGP 8.11.1, compileSdk and targetSdk 36, minSdk 26, Java 17, Kotlin 2.0.21, KSP 2.0.21-1.0.28.
- **Fixed libraries:** Compose BOM 2024.12.01 (Material 3 1.3.1, `material-icons-core` only), Lifecycle 2.8.7, Room 2.6.1, Coroutines 1.9.0, kotlinx-serialization 1.7.3, OkHttp 4.12.0, Coil 2.7.0 (`coil.*`, not `coil3`), smbj 0.13.0, activity-compose 1.9.3, core-ktx 1.13.1, profileinstaller 1.4.1, work-runtime 2.9.1. Tests: JUnit 4, Robolectric 4.14.1, Roborazzi 1.32.2.
- **libVLC 3.7.2 is pinned.** Version 3.7.3 and later need Kotlin 2.2.
- **Nothing else may be added** (`docs/ARCHITECTURE.md`): no Hilt, no Navigation-Compose, no DataStore, no `material-icons-extended`, no Accompanist.
- **Font:** Inter (regular, medium, semibold, bold).
- **Database:** Room, now version 9. Every schema change needs a migration; his watch history must never be wiped.
- **Code conventions:** no wildcard imports; no `!!` on data from disk or network; always rethrow `CancellationException`; strings inline in English; contract files keep their public API.
- **Heavy work off the main thread.** Stopping libVLC on the main thread caused the tab stutter; the app must feel "ultra fast and snappy".
- **Online extras are opt-in** (lyrics from LRCLIB or Deezer, TMDB matching). The app must work offline from the phone's own files.
- **No paid API keys or paid servers** \[Decided\]: listed among the ruled-out things when round 4 was drawn up (1 Dec).
- **No effects that cost battery or stability:** no tilt sensors, no heavy blur libraries.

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

---

**Sources and coverage.** Built on 12 Dec 2026 from his own messages in the Fable 5.1 chat (6–16 Oct) and the Fable 5.2 chat (26 Oct–2 Dec), Claude's replies in the Fable 5.2 chat from 9 Nov to 2 Dec, plus the repo's `HANDOFF.md`, `docs/REDESIGN-IDEAS.md`, `docs/IDEAS-ROUND-4.md`, `docs/ARCHITECTURE.md` and the commit log up to build 286. Not read yet: his messages from 16–26 Oct, Claude's replies from 16 Oct to 9 Nov, and his screenshots. Lines marked inferred came from the repo, not from his words.
