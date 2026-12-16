<p align="center">
  <img src="docs/img/logo.svg" width="112" alt="h0urglass logo">
</p>

<h1 align="center">h0urglass</h1>

screen time you have to earn. an android app that limits the apps you scroll, and makes the way back in useful: answer flashcards or read your own notes.

all black, dot-matrix type, red accents. plain java on platform apis: no androidx, no kotlin, no libraries, no accounts.

| home | learn | earning time back |
|---|---|---|
| ![home tab: screen time, windows, banks, 12-week heatmaps](docs/img/home.png) | ![learn tab: cards due, notes](docs/img/learn.png) | ![a flashcard](docs/img/quiz.png) |

## what's in it

- **every limited app has a bank** of minutes that empties at midnight. each 6-hour window (00, 06, 12, 18) gives one refresh that adds the app's allowance: 5 flashcards right, or 5 minutes of reading plus 3 questions on what you read. reading adds up across notes and remnote weeks for the whole window, wherever you open them from, and each refresh spends 5 minutes of it. the midnight refresh is free.
- **boosts** add a bigger chunk (10 cards for +30m) a couple of times a day, per app.
- **steep apps** (the ones that eat your mornings) take 10 cards, every wrong guess adds 2, or 5 minutes of reading and 2 questions on each thing you read (5 at most), and their bank empties at the end of each window. "idk" is always free.
- **short form is one budget:** tiktok, instagram reels and youtube shorts share it, so reels aren't a way round a tiktok limit. dms and the feed stay on the app's own bank.
- **blocked apps power off** like an old crt and land on a block screen: why, every way back in, a countdown to the next refresh, and your flashcards and notes below. the last minute of a bank counts down in seconds at the top of the app first.
- **links still work.** mark an app links-only and a link from a friend opens it for 10 minutes, free.
- **category caps and downtime:** a daily total across a category, and a time every limited app rests.
- **one icon, three tabs:** home (screen time, the four windows, each bank, 12-week heatmaps; pull down to refresh), learn (cards due, earn back, notes, your streak) and settings.
- **widgets:** today's date and helm, screen time with a dot hourglass that drains a grain a minute, and a flashcard you answer from the home screen.

| reading your notes | widgets |
|---|---|
| ![the reader, with a reading timer](docs/img/reader.png) | ![date, screen time and flashcard widgets](docs/img/widgets.png) |

## bring your own study material

flashcards:
- anki `.apkg` (export with "support older anki versions"; cloze cards become fill-the-gap)
- quizlet export (term, tab, definition)
- csv: `question,answer,wrong1,wrong2,wrong3,explanation,topic`
- json: `[{"q": "...", "a": "...", "w": ["...", "...", "..."], "x": "why", "t": "topic"}]`
- pasted text, one card per line: `question :: answer`
- photos of paper flashcards, marked yourself
- remnote, through a helm server: the cards of the modules you've set to "currently studying", put there by [m3m0](https://github.com/iamzainrizwan/m3m0)'s `sync`. maths, pictures, cloze gaps and lists show as they do in remnote; you mark them yourself (again, hard, good, easy), and a list shows one line at a time with a tick or a cross each. a card is due when remnote and the phone both say so, and answers stay on the phone
- pick what gets asked: "cards for refreshes" on the learn tab ticks whole remnote modules, weeks or single topics, and deck topics, for refreshes, boosts and practice
- cards without wrong answers get them from other cards in the deck; everything uses spaced repetition

notes:
- built in with the computer science deck: data structures, algorithms, complexity, python, java, c++ and systems, with diagrams. every card links to the section that teaches it ("read: … ›" under its explanation), and reading checks on these notes ask the deck's cards from the sections you've read
- a folder on the phone: an obsidian vault, a google drive or dropbox folder, exports. `.md`, `.txt`, `.docx` and `.pdf`
- a github repo
- a folder on a helm server (only that folder is read)
- pasted text
- reading checks are generated from your notes: bold terms first, then dates, numbers and names, so plain notes work too

optional: a self-hosted helm plan server, for "what you're meant to be on now", blocking during focus blocks (with "open anyway" until the block ends), and refreshing every app by ticking a block, from helm or from home.

## install

download the apk from [releases](../../releases), open it, and allow installs from unknown sources. the first launch walks you through setup:

1. accessibility: lets h0urglass see which app is open (on android 13+, if the switch is greyed out: app info → ⋮ → allow restricted settings).
2. usage access: android's own screen-time records.
3. pick apps and their rules, add flashcards and notes. everything is editable later under settings.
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
