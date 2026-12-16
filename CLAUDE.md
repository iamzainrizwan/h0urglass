# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

h0urglass: an Android app (package `dev.zain.hourglass`) that limits scrolling apps and makes you earn time back with flashcards or reading. See README.md for the user-facing rules.

## Commands

```sh
./gradlew assembleDebug                      # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lintRelease      # unit tests + lint (keep lint clean)
./gradlew testDebugUnitTest --tests dev.zain.hourglass.PageQuizTest   # one test class
./gradlew assembleRelease                    # signed if ~/.android/h0urglass-release.properties exists
```

adb is at `~/Android/Sdk/platform-tools/adb` (not on PATH). Prefs on the phone: `adb shell run-as dev.zain.hourglass cat shared_prefs/config.xml`.

## Constraints

- Plain Java 17, platform APIs only: no androidx, no Kotlin, no libraries (JUnit for tests only). Views are built in code (`Ui`), not XML layouts.
- minSdk 26: Android 8 must work. Android's regex engine is ICU, so escape braces and similar in patterns (past crashes came from this).
- No hardcoded personal data or server addresses in code; everything personal comes from setup. Bump `versionCode` in `app/build.gradle` for a release.

## Architecture

- `GateService` (accessibility service) is the enforcer: watches the foreground app/window and applies links-only sessions, per-window limits, the morning gate, helm focus blocks, downtime and blocked sections (`Sections`: Reels, Shorts). Anything blocked is sent to `LearnActivity`.
- `Config` holds all state in the `config` SharedPreferences: per-app rules, limit windows (four 6-hour windows; midnight free, the rest earned per app), carry-over, earned time. Upgrade migrations live at the top of `Config` as `seeded_vN` flags; add a new flag rather than editing an old one, since migrations that already ran on a phone never run again.
- Earning: `QuizActivity` (cards from `Decks`/`Cards`, spaced repetition) and `ReaderActivity` (notes from `Notes`, with reading checks from `PageQuiz`). `LearnActivity` is the hub a block lands on.
- Reading fills one pot per window (`Config.readThisWindow`, banked by `ReadTimer`, the clock and check button `ReaderActivity` and `RemBrowseActivity` share); passing the check spends `READ_TO_EARN_MS` of it on one app's refresh. A steep app's check instead covers everything read since the last passed check (`Config.readThings`, 30s+ each): two questions per thing, five at most, and misses add none.
- `Picks` (pref `card_picks`, set in `PickActivity`) limits refreshes, boosts and "all" practice to chosen RemNote modules/weeks/topics and deck topics; empty means every card.
- Built-in notes (`assets/notes/*.md`, one per topic of the cs-interview deck) show while that deck is on; each deck card's `"n": "file.md#Heading"` links it to the section that teaches it (`Cards.link`, the quiz's "read" link; `Cards.nextIn` asks linked cards as the reading check, from sections `ReaderActivity` saw). Diagrams are SVGs in `app/src/notes-img/`; `scripts/notes-img.sh` renders them into `assets/notes/img/`, referenced as `![caption](img/x.png)`.
- `Notes` lists notes from configured sources (phone folder via SAF, GitHub repo, pasted, a named folder of helm's file API, never the whole server), caching each source's listing in `index.txt` as an offline fallback. `Markup`/`Highlight`/`Docx` render content.
- `RemCards` reads helm's `<base>/remnote` (put there by `m3m0 sync`, a timer on the laptop: the cards of RemNote modules "Currently Studying", maths pre-rendered to PNG), cached in `files/remnote` for offline. One way: RemNote's due comes in, the phone's own schedule lives in the `remsrs` prefs (missed list lines in `remmiss`), and a card is due when both are. `RemView` draws the parts (maths as `MathSpan` on the text baseline). `QuizActivity` mixes them in (half the time a RemNote card is due) or asks only them when practice is on a module's chip; self-graded, "again" costs no extra cards. `RemBrowseActivity` reads a module's cards like notes (weeks, then cards under their sub-headings, one per rem). A week is a reading page too (id `remnote:MODULE / WEEK`, `RemCards.isPage`): its check asks cards from the topics that were on screen.
- `CardSync` posts every card's progress (`srs` prefs, "box,due,at") to helm's `<base>/cards` and adopts the merged set, the later answer winning per card; the revise mod in Claude Code (`~/rice/claude-mods/revise`) syncs the same endpoint, keyed by question text with the same intervals.
- `Helm` fetches today's plan from an optional self-hosted helm server (`<base>/plan`, bases tried in order from `Config.helmBases`); returns null before 05:00. Ticking a helm block pays the current window.
- `Usage` reads Android's usage stats; `History` logs events; `Backup` writes the nightly `Downloads/h0urglass-backup.json` and handles import.
- Widgets: `HeroWidget`, `TimeWidget`, `LearnWidget` share drawing in `Widgets`; headline text is drawn as bitmaps (`DotFont`). `Crash` is the Application class that records crashes.
- `SetupActivity` is the first-run flow and the settings screen (apps, decks, notes, helm address).
