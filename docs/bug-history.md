# Nova Fork: bug history

Part of the Nova Fork context set: start at `CLAUDE.md`. Source: the Claude Doc "Nova Fork: master context register", 12 Dec 2026, built from a word-for-word read of the Fable 5.2 chat (16 Oct to 2 Dec).

**Tags used below:**

- **\[Stated\]** his own words or an instruction he typed (quotes are verbatim, spelling kept).
- **\[Decided\]** recorded in the repo's docs or commits as the owner's decision.
- **\[Inferred\]** a conclusion drawn here from the evidence; check with him before relying on it.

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
| 22 Dec | Bug hunt, music (builds 289+): a crossfade into a broken song went silent; End of Song and End of Album failed with Repeat One or a restored queue; pausing while a song loads didn't hold; the queue's Save lost songs; LRCLIB lyrics loaded only after a restart; widget buttons died with the app; one stray picture became every song's cover; an untagged song crashed its album page | Commits `58bca30` to `7b84d5d` | Fixed (untested) |
| 22 Dec | Bug hunt, player: a pause while loading was lost; a lost connection ended the video; a resume point was lost when leaving at once; a paused video came back black; casting and background play let the phone sleep; a picked subtitle vanished on a reopen | Commits `615fa3f` to `260b691` | Fixed (untested) |
| 22 Dec | Every video started libVLC with a subtitle scale of 0 | In `VlcEngine.SubtitleStyle.options`, `size` inside `buildList` meant the list's own size. The per-video option mostly hid it. Commit `d58cc91` | Fixed (untested) |
| 22 Dec | Bug hunt, library and backup: a moved or renamed video lost its place; saved shows and media-server shows weren't found after a restore; passwords in stream links went into backups; new-episode alerts fired for new sources | Commits `e1f3b29` to `d3c2cec` | Fixed (untested) |
| 22 Dec | Bug hunt, screens: the source filter and Source Colours did nothing; "The Big Short" couldn't be searched; Select Videos failed in the List layout; Channels and History could crash; a Home row stopped following the finger past its neighbours | Commits `d9b62b7` to `811af26`, `5f4ab42` | Fixed (untested) |
| 22 Dec | Slow start, tabs, Search and scrolling | Smaller start snapshot read off the main thread, fewer redraws (`3a92a24` to `6a24599`). Measured on Linux only | Fixed (untested) |
| 22 Dec | Third hunt: a video hidden, or a source removed, just before leaving could still be on the Home page the next start opens with, for a moment | Leaving the app no longer waits 3 s to keep the new page (`MainViewModel`) | Fixed (untested) |
| 22 Dec | Third hunt: Year in Review listed a year with "0 min" for a video opened for a moment | Such years are left out (`yearReviews`) | Fixed (untested) |
| 22 Dec | Third hunt: Import Watched didn't find anime files numbered without seasons in a Trakt export | Compared by the number through all seasons, when all the show's files count that way and one has it (`WatchedMatcher`) | Fixed (untested) |
| 22 Dec | Third hunt: a backup file cut off half-way was called "not a Nova Fork backup" | Its first line is enough to know it, and it is called damaged (`BackupCodec`) | Fixed (untested) |
| 22 Dec | Third hunt: restoring titles with a language of their own took their posters away until TMDB answered | They are marked to be fetched again and keep what they have (`MetadataDao.fetchAgain`) | Fixed (untested) |
| 22 Dec | Third hunt: with 5,300 videos every change (a watched mark, a poster arriving) read all details again, built every title again and sorted the library up to four times | Details are kept while only videos change (`VideoDao.observePresent`), an index takes over what a change left alone (`LibraryIndex.build(previous)`), the months are shared. A watched mark shows after 112 ms instead of 177 ms; on Linux, not a phone | Fixed (untested) |
| 22 Dec | Second hunt: the upgrade to database version 10 (and 6 and 9) wiped every title's cast until TMDB answered again: with no connection or TMDB blocked, actor pages and searches by actor found nothing | The upgrade marks titles to be fetched again (`updatedAt` 0) and keeps what they have. A test fills versions 1 to 9 and compares every row after the upgrade | Fixed (untested) |
| 22 Dec | Second hunt: a title given its own language while the library was being refreshed went back to the old one | A refresh only stores what it fetched if the title's language is still the same (`MetadataEnricher.storeIn`) | Fixed (untested) |
| 22 Dec | Second hunt: a show backed up without its details (TMDB blocked) lost its watchlist place, star, rating and note when restored where it is matched | The restore finds the show by its files' names (`BackupManager.matchedShowHere`) | Fixed (untested) |
| 22 Dec | Second hunt: "The library is still loading" instead of an import, when Android had closed the app behind the file picker | The import now reads the library itself and waits for it (`LibraryTools.freshIndex`) | Fixed (untested) |
| 22 Dec | Second hunt: age ratings still on their way when the country was changed were kept as the new country's, for good | They are stored under the country they were asked for (`TitleExtras`) | Fixed (untested) |
| 22 Dec | Second hunt: Import Watched refused or misread a CSV a spreadsheet had saved again (semicolons, tabs, Windows letters); one stray quote swallowed every row after it; two unidentified copies of a film without a year were "not found" | Separator and lettering are read from the file, a quote only opens a field at its start (`WatchedFiles`); copies are accepted together when nothing tells them apart (`WatchedMatcher`) | Fixed (untested) |
| 22 Dec | A TV or USB-C display plugged in before the video was opened only mirrored the phone | `CableScreen` asked the window for its screen, which it hasn't got yet when the player starts. It asks the activity now. Commit `9737331` | Fixed (untested) |
| 22 Dec | A damaged (cut short) font could be added as the own subtitle font, and subtitles then lacked letters | `FontFile` checked only that the names could be read. Every part must lie inside the file now. Commit `63c8873` | Fixed (untested) |
| 22 Dec | With an own font, Arabic and Hebrew subtitles had their full stops and dashes on the wrong side, and {\an8} inside another tag was shown as text | The .ass style said left to right (Encoding 1, now -1), and only a tag at the line's start was kept. Commit `e442a96` | Fixed (untested) |
| 22 Dec | Pressing Play while another app held the sound for a moment played both together | `PlaybackAudio` still believed it held audio focus and didn't ask for it. Video and music. Commit `c769185` | Fixed (untested) |
| 22 Dec | Radio, a podcast or a song still loading started playing over a phone call or a video | `MusicPlayer` ignored losing audio focus unless sound was already out. Loading and skipping a failed song count too now, as in the video player. Commit `363aabd` | Fixed (untested) |
| 22 Dec | A podcast episode always started from the beginning when its feed doesn't give its length | The place was kept but only used when the length was known beforehand (`LongAudio`). Commit `1a0ffd2` | Fixed (untested) |
| 22 Dec | Podcast titles with accents or other scripts garbled, for feeds not in UTF-8 | `WebAudio` ignored the encoding the feed itself names. Commit `b5be557` | Fixed (untested) |
| 22 Dec | A song renamed with Fix Name kept its old name in playlists | Only the library and Now Playing applied the fixed names; `MusicRepository` does for playlists and queues too. Commit `aaf97d8` | Fixed (untested) |
| 22 Dec | A subtitle file picked by hand was gone after Try Again, or on playing a finished or repeating video again | `PlayerController` opened the video afresh without the choices made for it. Commit `b11fc81` | Fixed (untested) |
| 22 Dec | The next video could start quiet and dark after closing one during the sleep timer's fade | `PlayerController.stop` ended the fade without putting the volume back. Commit `6f9531d` | Fixed (untested) |
| 22 Dec | After taking earbuds out mid-video, the speaker kept the earbuds' audio delay | The delay per output was only looked up when a video started; now on every resume. Commit `b50bf4a` | Fixed (untested) |
| 22 Dec | An own font added while a video waited paused didn't show in the next video, and subtitles converted earlier kept the old layout | libVLC learned the font's folder only when it started; it is a per-video option now. Converted copies are renewed. Commit `ca91147` | Fixed (untested) |
| 22 Dec | App opened without any network: when the Wi-Fi came, the failed video, scan and downloads didn't go on by themselves | The first network was always taken for how things were at the start. Now only when there was one (`NetworkWatch`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | A download paused and then cancelled from its notification left the "Download paused" notification, whose Resume fetched it again | Nothing removed that notification on a cancel (`DownloadService.stop`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | A download paused while it was reconnecting said "Paused · Reconnecting…" until it was resumed | The note of the running try was kept with the pause and in the saved list | Fixed (untested): not confirmed on his phone |
| 22 Dec | A download whose unfinished file was deleted from another app ended with "Downloaded" and no video | Android writes on to a deleted file without an error; finishing it now checks that it is still there (`MediaStorePartial.publish`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | Downloads crawled or stalled with the screen off | The download service held no wake or Wi-Fi lock, and a foreground service alone lets the phone sleep. It now holds both while something downloads | Fixed (untested): not confirmed on his phone |
| 22 Dec | Turning on Wi-Fi Only while a download ran over mobile data didn't stop it | The rule was only asked when a file was opened; now once a second as well | Fixed (untested): not confirmed on his phone |
| 22 Dec | Pause or Cancel did nothing for up to a minute while a download was waiting for a server that didn't answer, and held up the next one; a connection could stay open behind it | The wait for the first answer couldn't be cancelled, and an answer that came after the cancel was never closed (`RemoteFiles`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | On Android 8 the list of unfinished downloads went into Android's own backup; on another phone it could point at someone else's video there and write into it | `downloads.json` was left out of the backup for Android 9 and later only | Fixed (untested): not confirmed on his phone |
| 22 Dec | With Wi-Fi Only on, opening a channel list (.m3u) still fetched it over mobile data | The list has its own download, which never asked the rule (`MainViewModel.loadChannels`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | A saved stream link sent to a DLNA TV failed with "Videos from FTP, SFTP and NFS can't be sent to a TV", though the same link typed in worked | Saved links have a source of their own, which was taken for one the app can't read (`TvContent`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | After the Wi-Fi dropped during a cast to a DLNA TV, Try Again failed every time until the cast was stopped and started anew | The commands and the phone's video server stayed tied to the old Wi-Fi connection. Opening on the TV now takes the present one (`TvPlayer.load`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | On a DLNA TV that doesn't report a video's length, the end showed "Stopped on TV", the next episode didn't follow and the place wasn't saved | The end was told from the TV's own length only. The library's is used when the TV gives none, if it is known (`TvPlayer.load`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | Skipping to a video that couldn't play (gone from the library, or held by Wi-Fi Only) during a cast left the last one playing on the DLNA TV behind the error | Only a video that couldn't be read stopped the TV; now any failure before the hand-over does (`PlayerController.showError`). No test: the player needs libVLC | Fixed (untested): not confirmed on his phone |
| 22 Dec | Download Season fetched episodes again that were on the phone, when another show's download already had the same file name ("01.mkv") or the original had no extension | Android saved them as "01 (1).mkv" or with .mkv added, and only the original name was looked for (`SeasonDownloads`) | Fixed (untested): not confirmed on his phone |
| 22 Dec | Turned down for another app's sound and then paused by it, video or music could play on at 30% volume | Only Android's "focus regained" turned it back up, which doesn't come when Play is pressed by hand. `PlaybackAudio` ends the turning down when the sound is lost. Commit `832a315` | Fixed (untested) |
| 22 Dec | Music cleared from recents didn't come back paused on the Audio tab when the app was opened again soon after | The kept queue was read only when the app's process starts, and Android usually keeps it running. `MusicPlayer.close` reads it back now. Commit `ec670c0` | Fixed (untested) |
| 22 Dec | After a long pause or a restart, Next, Previous or a song in Up Next played without a notification, and the music could stop on leaving the app | Only Play started `MusicService` again. Commit `37aa052` | Fixed (untested) |
| 22 Dec | With repeat on, a damaged file, or a queue whose files are gone, was opened again for ever, also with the screen off | Video and music stop once everything in the queue (three tries at least) ended or failed without playing (`SilentRuns`). Commit `9f66799` | Fixed (untested) |
| 22 Dec | With background play on, leaving the player after a video had finished kept the notification and the phone awake | The end with nothing to follow didn't clear `playRequested` in `PlayerController`. Commit `899fa1b` | Fixed (untested) |
| 22 Dec | With a crossfade set, the next song could start at full volume just as the sleep timer faded the music out | The crossfade wasn't held back in the timer's last seconds. Commit `985809a` | Fixed (untested) |
| 22 Dec | Skipping quickly through songs with Sound Check on left files open, in the end too many | The loudness tag was read after the song was opened; a skip in between never closed it. Commit `ee8c2f7` | Fixed (untested) |
| 22 Dec | If the app ended during a sleep timer (Android 16), its "Music stops in" note stayed | It now has the timer's own end as its time limit. Commit `3e98ea8` | Fixed (untested) |
| 22 Dec | Tapping the microphone in Search crashed the app if the phone's speech app had been switched off since Search was opened | Whether there is one was asked only on opening Search, and the start wasn't guarded. Commit `9696e35` | Fixed (untested) |

**Earlier fixes, 16 Oct to 26 Oct** (from the full read):

- 16 Oct, builds 25–27: an independent review of the new audio engine found five bugs in the music foreground service and in backup; all fixed. Build 28 then ran on his phone.
- 16 Oct, build 32: two builds uploading the APK at the same time clashed; the workflow now runs one build at a time (concurrency group).
- 19 Oct: crash in libVLC's `AWindow` (NullPointerException, app 1.0.47); the player got its own TextureView (build 50).
- 19 Oct: hero art "misaligned by half a cm"; one shared `BackdropPosterHeader` now draws both (build 51). Hero auto-advance slowed to 3.5 s per page.
- 19 Oct, builds 52–54: a compile error (`maxWidth`) broke two builds; fixed.
- 25 Oct: swipes had "friction… like three stutters"; removed and tuned.
- 25 Oct: the refresh animation timing was wrong; fixed, then the logo refresh was removed.

**Last build he confirmed on the phone:** build 241 (inferred from the project's notes of 11 Dec). Everything in builds 242–286 is untested on his Galaxy S21 FE.

**Never tested on a device at all** (inferred from the repo notes): background audio and lock-screen controls, Chromecast, network servers (SMB, Jellyfin and the rest), subtitle downloads, most of the music player, the volume pill.
