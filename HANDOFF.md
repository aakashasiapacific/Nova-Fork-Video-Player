# Handoff: read this first

Nova Fork is an Android video player in the spirit of VLC, with a TMDB poster and backdrop library and
separate phone and tablet UIs. This file is for a new Claude session picking the project up.

## Update, 26 December 2026: the speed and polish branch

- **Branch `nova-speed-polish`**, from pull request #4's head (build 306), as a draft pull request into #4's
  branch. The owner asked for "faster startup and UI polish, as a separate build for you to test".
  Nothing of it is in `main`, in #4 or in the `apk` branch until he says merge.
- **His test APK:** `NovaFork-test-arm64-v8a.apk` on the `nova-test-apk` branch. Same key and package, version
  code 307, so it installs over 306 and keeps the library; the name says `1.0.307-test.N`.
- **How it is built and checked:** `.github/workflows/nova-test.yml` builds this branch only, runs every
  test, and drives the app on an Android 16 emulator (`tools/device/`): 306 and the new build started in
  turns, a walk through the pages with pictures, and 2x held into Pop-Up Play. Results go to the
  `nova-test-*` branches. Words in a commit message leave parts out: `[no build]`, `[no tests]`,
  `[no device]`, `[only bench]`, `[only tour]`; `[profile]` records the start again (below).
- **What Android prepares at install:** `app/src/main/baseline-prof.txt` and
  `app/src/main/baselineProfiles/startup-prof.txt` are recorded, not written by hand. To record again, push a
  commit with `[profile]`, fetch `profile_startup.txt` and `profile_all.txt` from `nova-test-profile`, and run
  `python3 tools/device/profile_rules.py profile_startup.txt profile_all.txt`. `installProfile` in
  `app/build.gradle.kts` also writes the form that Android 15 and later read from the APK itself.
- **The app times its own start:** Preferences › About › Library Diagnostics › Opening the app (`StartTimes`). His own
  phone's numbers there are the only ones that count.
- **Before he merges:** delete the `nova-test-*` branches or leave them; nothing in the app uses them.

## Update, 22 December 2026

- **State:** build 294 held all of it; builds 298 and later add a second bug hunt and detail pass (pull request #4). Of the 46 features the owner picked on 22 December
  (`docs/ROUND-5-PICKS.md`), 45 are built; the other (how much of a network video has loaded) is not
  possible with libVLC 3.7.2. All of it was merged into `main` that day.
- **Not confirmed:** nothing since build 241 has been confirmed on the owner's phone. Ask what looks or
  feels wrong there before building more. A real DLNA TV, a TV by cable, a real Letterboxd or Trakt export
  and the upgrade of the real library to database version 10 have never been tried.
- **Next:** nothing is waiting to be built. `docs/IDEAS-ROUND-4.md` is superseded; check
  `docs/rejected-ideas.md` before offering anything.
- **Owner's standing rules** (keep them):
  - no pop-ups or toasts; no deleting anything; no auto-skip of intros/recaps; no Start Over;
  - tabs only change colour (no pill, no bounce); the phone's large titles keep their rubber stretch;
  - tablet: tab bar on the right side, no rubber bounce;
  - change icons only inside Preferences;
  - choices as pickers or switches, never typed lists;
  - Video, Search and Preferences use iOS blue; Audio uses Apple Music red; AMOLED black only;
  - work solo; helper agents only when the owner says "Ultracode"; the owner is usage-conscious;
  - give the arm64 APK link after every green build.

## Where things are

- **Repo:** `aakashasiapacific/Nova-Fork-Video-Player`
- **Branches and PRs:**
  - `main` has all the work: PR #1 and PR #2 were merged on 22 December 2026.
  - Start new work on a branch from `main` whose name begins with `ccr-`: GitHub Actions only builds those
    and `main`.
  - PR #3 (Indian release names) is open but the owner declined it. Never merge a PR without their word.
- **Latest APK** (always the newest CI build, arm64 for the owner's Galaxy S21 FE):
  https://github.com/aakashasiapacific/Nova-Fork-Video-Player/raw/apk/NovaFork-latest-arm64-v8a.apk
- **Docs:** `docs/ARCHITECTURE.md` (modules, contracts, toolchain: read it before coding) and
  `docs/APPLE-TV-SPEC.md` (target UI spec), and `docs/REDESIGN-IDEAS.md` (the owner's decisions,
  which come before the spec).
- **Last green build:** see the newest run under Actions; its number is the build number in the APK's name.

## Building and testing

- **Local builds work (since 22 December 2026).** Install the command-line tools from dl.google.com with
  `platforms;android-36` and `build-tools;35.0.0`, set `ANDROID_HOME`, and point Maven Central at Google's
  mirror in `~/.gradle/init.d/` (Central itself often answers 429). Then `gradle :app:compileDebugKotlin` and
  `gradle :app:testDebugUnitTest --tests '*PhoneScreensTest'`; screenshots land in `app/build/screens`.
- **If the local setup is not available:** the Android SDK and Google Maven used to be blocked here.
  GitHub Actions (`.github/workflows/build.yml`) is the only real build.
  - The **build** job runs `:core:test assembleRelease` and publishes the APKs to the `apk` branch
    (fixed `NovaFork-latest-<abi>.apk` names). On failure it pushes the logs to the `ci-logs` branch.
  - The **screens** job runs `:app:testDebugUnitTest` (Robolectric and Roborazzi screenshots). It publishes
    PNGs, test XML and the generated Room schema JSON to the `screens` branch.
  - Put `[skip ci]` in a commit message to save a WIP commit without building.
- **The `core` module (pure Kotlin/JVM) can be tested locally.** Make a small Gradle project anywhere
  (outside the repo), with this `settings.gradle.kts`:
  ```kotlin
  pluginManagement { repositories { maven("https://maven-central.storage-download.googleapis.com/maven2/"); gradlePluginPortal() } }
  dependencyResolutionManagement { repositories { maven("https://maven-central.storage-download.googleapis.com/maven2/") } }
  rootProject.name = "core-harness"
  include(":core")
  project(":core").projectDir = file("/home/user/nova-fork-video-player/core")
  ```
  and this `build.gradle.kts`:
  ```kotlin
  plugins {
      id("org.jetbrains.kotlin.jvm") version "2.0.21" apply false
      id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
  }
  ```
  Then run `/opt/gradle/bin/gradle :core:test --no-daemon -q`. Use Google's mirror of Maven Central,
  as above: Maven Central itself answers the container with "429 Too Many Requests".
- **Regexes:** escape every literal `[ ] { }`. Android uses ICU, which is stricter than the JVM (see
  `tools/regex-check/`, which CI runs).
- **App code must be compile-exact.** Use explicit imports and real signatures, and grep the repo for
  existing patterns. libVLC is pinned at 3.7.2, because 3.7.3+ needs Kotlin 2.2.
- **Room.** The schema is exported to `app/schemas/`; the database is now at version 10, with manual
  migrations in `NovaDatabase.MIGRATIONS`. After a version bump, commit the new `N.json` that the build
  writes there (or copy it from the `screens` branch).
- **Keys** (in `gradle.properties`, each overridable by an env var / repository secret of the same name):
  - `TMDB_API_KEY` is set: a built-in v3 key from the owner.
  - `OPENSUBTITLES_API_KEY` is empty. The owner hasn't sent one yet; users can type a key in Settings.

## What's done

The list below is from the first rounds. `docs/decisions.md` › Features built and `docs/ROUND-5-PICKS.md`
have the rest.

- **Player:** libVLC playback, tracks, subtitles, gestures, PiP, resume and up-next.
- **Library:** TMDB posters with local artwork as a fallback, and Identify.
- **Phone and tablet UIs:** separate, in the iOS style of `docs/decisions.md` (never Material defaults).
- **Playlists and queue:** with shuffle and repeat (Room v2).
- **Background audio:** `PlaybackService` with a MediaSession notification.
- **Chromecast:** through libVLC renderers.
- **Network sources (Room v3):** SMB, FTP, SFTP, NFS, DLNA/UPnP, WebDAV, Jellyfin, Emby and Plex.
- **Audio engine (Room v4), local only:** music from the phone and picked folders, tags, cover art
  (cover.jpg or embedded), synced .lrc lyrics, songs in playlists, the watchlist table, a music
  player with its own notification, and the Audio tab. See
  `docs/ARCHITECTURE.md` › Music.
- **OpenSubtitles downloads.**
- **Backup and restore:** a JSON file through the file picker.
- **Crash reporter:** an in-app Share dialog.
- **Library diagnostics:** Settings › About.
- **Leaving the player** pauses the video, unless "Background play for videos" is on (off by
  default). Picture-in-picture only starts from its button. Music always plays in the background.
  Clearing the app from recents stops both.
- **Player:** no brightness/volume swipes (the phone's own apply); the volume keys show an
  iOS-style pill instead of the system panel (`docs/REDESIGN-IDEAS.md` §7).

Each feature round had independent reviews and a fix pass.

**Fixed and confirmed by the owner on build 24: no videos appeared on the phone.** The file-name
parser's `BRACKETS` regex in `core/parse/ReleaseTokens.kt` had an unescaped `}`. The JVM accepts that,
so every test passed, but Android's regex engine (ICU) rejects it. As a result, every scan on a phone
failed after 0.1 s, from the first version until this fix. It was found through the owner's Library
diagnostics report (Settings › About), which is the first thing to ask for when the library looks wrong
on a device. `tools/regex-check/run.sh` now compiles every regex with ICU in CI, so this can't happen
again unnoticed. The owner's phone has All files access but not READ_MEDIA_VIDEO; since build 23, All
files access counts as full access.

**Confirmed by the owner on build 28 (screenshot of Home):**
- Live TMDB lookups work on the phone: posters, backdrops and ratings.
- The library scan works.
- Watched marks show.
- The Audio tab is in the bottom bar.

The owner hasn't yet reported on music playback, lyrics, the lock-screen controls or the new
volume indicator.

## Open items, most urgent first

1. **The owner's phone test** of the newest build (see the update above), and whether it now meets the bar:
   on 15 November they said it was "not marking the bar".
   - They want a "complete ditto" of the Apple TV app. Screenshots from their brother's iPhone were
     mentioned but never arrived; update `docs/APPLE-TV-SPEC.md` from them when they do.
   - Keep the phone and tablet component families separate.
2. **OpenSubtitles API key:** put it in `gradle.properties` (`OPENSUBTITLES_API_KEY=`) once the owner
   sends it.
3. **Not yet tested on a real device:**
   - background audio and lock-screen controls;
   - Chromecast;
   - network and media servers;
   - subtitle downloads;
   - the Audio tab (music scan, album art, lyrics), music in the background, and the music
     notification;
   - the player's iOS-style volume indicator and its volume-key handling.
4. **Ideas noted, not built:** see `docs/REDESIGN-IDEAS.md` for the full list. Sections 0–6 cover the
   redesign; section 7 (the player's brightness and volume) is done.

## Working with the owner

- **Usage limits.** The owner is on limited usage and doesn't want sessions burned:
  - Work only for the time they give, then stop: commit (`[skip ci]` if it's WIP), push, report, and wait.
  - Prefer working solo. For a big round, one independent review agent before or alongside CI
    is fine; the owner agreed to that for the audio engine. Multi-agent workflows used about 1–2.4M tokens per feature round, so run one
    only when the owner agrees.
- **Communication:**
  - Ask clarifying questions before long answers (the owner's stated preference).
  - Write in plain language and give the APK link after each green build.
  - Don't claim a fix works on their phone until the owner confirms it. Say what is proven (tests, CI)
    and what isn't.
- After pushing, CI results arrive as events on the PR the session watches. Check `apk` / `ci-logs` / `screens` to see the outcome.
