# CLAUDE.md: Nova Fork

Quick rules for Claude Code and any other agent working on Nova Fork, the owner's (Aakash's) Android video and music player. The detail lives in `docs/`; read the file that matches your task before you start. Last updated 26 Dec 2026 (build 306, and the test build on `nova-speed-polish`).

**Authority:** his newest message in the current chat, then this file, then `docs/decisions.md`, `docs/rejected-ideas.md`, `docs/bug-history.md`, then `docs/REDESIGN-IDEAS.md` and `docs/APPLE-TV-SPEC.md`.

## Where to look

- `docs/decisions.md`: vision, UI and design rules, features built, build workflow, technical constraints, how he likes to work, open issues and conflicts to check with him.
- `docs/rejected-ideas.md`: everything he removed, declined by number or deferred, and the "never do again" list. Check it before offering any idea.
- `docs/bug-history.md`: every bug, its cause and fix, and whether he confirmed it on his phone.
- `docs/ARCHITECTURE.md`: modules, fixed library list, code contracts. `docs/ROUND-5-PICKS.md`: the 46 features he approved on 22 Dec, all built but one that libVLC can't do. `docs/IDEAS-ROUND-4.md`: superseded, do not offer from it.

## Quick rules

- **Vision:** "simple like vlc but with posters and backdrop functionality". Video copies Apple TV, Audio copies Apple Music, the player copies Samsung's (One UI) player, speed matches the ChatGPT Android app ("simple blank and snappy"). On 15 Nov he said it was "not marking the bar".
- **Design:** pure black, dark only, iOS design language (never Material defaults), Inter font. Blue for Video, Search and Preferences; Apple Music red (#FA2D48) for Audio. Docked tab bar, colour change only. Motion 150 to 200 ms, no bounce. Change icons only on the Preferences page. Pickers or switches, never typed lists.
- **Never:** pop-ups or "resume from here?" prompts (resume silently); toasts after an action; auto-skipping recaps; kids features; deleting media files; libraries outside the fixed list; libVLC past 3.7.2; paid API keys or servers; re-offering a declined idea.
- **Build:** the cloud machine can reach Google's downloads since 22 Dec, so the SDK can be installed and the app compiled, tested and screenshotted locally (Maven Central needs Google's mirror; see `HANDOFF.md`). GitHub Actions builds every APK (`apk` branch), logs failures (`ci-logs`) and screenshots (`screens`). Build number = run number. Use `[skip ci]` for work in progress. Escape literal `[ ] { }` in regex.
- **Test branch:** `nova-speed-polish` builds its own APK, times the start on an emulator and photographs the app (`HANDOFF.md`, first section). His `apk` branch is not touched by it.
- **Start:** nothing new may run at the same moment as the first screen: wait for `AppGraph.awaitOpened()`. A change to Home must keep its first frame whole (`HomeSnapshot`, `OpeningPictures`).
- **Text:** long names fade out (`FadeText`), never "…". Icons in a top bar are `ScrimIconButton`.
- **After a green build:** send him only the arm64 APK link: https://github.com/aakashasiapacific/Nova-Fork-Video-Player/raw/apk/NovaFork-latest-arm64-v8a.apk
- **Working with him:** one agent at a time; helpers only when he says "Ultracode", and stop at his time box. "Hold" means hold until he says go. Once he has picked: "All in one go not in batches". Offer ideas as numbered tick lists, complete, with nothing he declined.
- **Honesty:** never say a fix works on his phone until he confirms (last confirmed: build 241, inferred). Never merge a pull request without his word.
- **Code:** no wildcard imports; no `!!` on disk or network data; rethrow `CancellationException`; heavy work off the main thread; every Room schema change needs a migration.
