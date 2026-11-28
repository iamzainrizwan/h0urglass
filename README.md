# h0urglass

screen time you have to earn. an android app that limits the apps you scroll, and makes the way back in useful: answer flashcards or read your own notes.

## how it works

- **limits reset every 6 hours.** the midnight window is free; the 06:00, 12:00 and 18:00 windows have to be earned, per app, with 5 flashcards right or 5 minutes of reading plus 3 questions on what you read.
- **unused time carries.** whatever a window's limit you didn't use (earned or not) rolls into the next window and can be spent before that one is earned. it starts clean at midnight unless you turn on carrying past midnight; steep apps never carry.
- **blocked apps open a learn screen,** not your home screen: your flashcards, your notes, and what you're meant to be doing.
- **links still work.** mark an app links-only and a link from a friend opens it for 10 minutes past its limit (once per link a day), so you don't miss what people send you.
- **steep apps** (the ones that eat your mornings) take 10 cards to earn more time, and every wrong guess adds 2. "idk" is always free.
- **sections, not just apps:** block instagram reels or youtube shorts and keep dms and the feed.
- **morning gate:** the first unlock after sleeping opens learn; scrolling waits for 5 cards or 45 minutes.
- **widgets:** today's date, screen time per window with an hourglass that drains, and a flashcard you answer from the home screen.

## bring your own study material

flashcards:
- anki `.apkg` (export with "support older anki versions"; cloze cards become fill-the-gap)
- quizlet export (term, tab, definition)
- csv: `question,answer,wrong1,wrong2,wrong3,explanation,topic`
- json: `[{"q": "...", "a": "...", "w": ["...", "...", "..."], "x": "why", "t": "topic"}]`
- pasted text, one card per line: `question :: answer`
- photos of paper flashcards, marked yourself
- cards without wrong answers get them from other cards in the deck; everything uses spaced repetition

notes:
- a folder on the phone: an obsidian vault, a google drive or dropbox folder, exports. `.md`, `.txt`, `.docx` and `.pdf`
- a github repo
- pasted text
- reading checks are generated from your notes: bold terms first, then dates, numbers and names, so plain notes work too

optional: a self-hosted helm plan server, for "what you're meant to be on now", blocking during focus blocks, and earning a window by ticking a block.

## install

download the apk from [releases](../../releases), open it, and allow installs from unknown sources. the first launch walks you through setup:

1. accessibility: lets h0urglass see which app is open (on android 13+, if the switch is greyed out: app info → ⋮ → allow restricted settings).
2. usage access: android's own screen-time records.
3. pick apps and their rules, add flashcards and notes, choose habits.
4. for links-only apps: turn off the app's own "open supported links" and turn on h0urglass's.

needs android 8 or newer.

## privacy

everything stays on the phone. no accounts, no analytics, no network calls except the notes sources and plan server you add yourself. a backup is written nightly to `Downloads/h0urglass-backup.json` so a reinstall doesn't lose your history.

## building

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lintRelease
```

release builds are signed from `~/.android/h0urglass-release.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) when it exists. plain java, no androidx, no kotlin.

## licence

MIT
