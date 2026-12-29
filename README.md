# Glossa Pocket

The phone version of Glossa, for Android. It works on its own when the PC is off and syncs with the PC when both are on.

**On the phone alone**
- Books (EPUB, Kindle MOBI / AZW3 / PRC, PDF, FB2, Word .docx, ODT, RTF, web pages, Markdown or text) with the words coloured by what you know, and a chapter list.
- Videos with subtitle files (.srt / .vtt): words coloured on the subtitle, repeat the line, step to the previous / next line, a second line for the translation.
- YouTube videos downloaded by the phone itself, with their subtitles: share one from the YouTube app to Glossa Pocket, or Watch → Library → YouTube link. The app carries yt-dlp for this and keeps it up to date.
- Tap any word for its dictionary entry (your wty zip files, read directly, offline, with inflected forms and IPA).
- Known / Save / Make card. Cards go straight into AnkiDroid, with the picture and the sound of the line cut from the video on the phone, or wait for the PC.

**With the PC** (Glossa → Settings → Phone access switched on)
- Sync both ways: your known words, card states and looked-up words come from the PC; words you mark known, looked-up words and waiting cards go to the PC.
- The suggestions, Subscriptions, Watch later and playlists of your YouTube channel for the language (Watch → Discover).
- Copy a video with its subtitles, or a book from the Reader, over Wi-Fi.

## Getting the app (GitHub builds it for you)

1. On github.com press **+ → New repository**, name it `batch-mine-pocket`, keep it **Private**, create it.
2. On the new repository's page: **uploading an existing file** → drag in *everything inside this folder* (the `app` folder, `.github`, `build.gradle`, `settings.gradle`, `gradle.properties`, ...). Press **Commit changes**.
   The folder `.github` starts with a dot; if your file manager hides it, turn on "show hidden files". (Or unzip on the PC and upload with GitHub Desktop.)
3. Open the **Actions** tab. A run called "Build the app" starts by itself (about 5 minutes). When it has a green tick, open it and download **GlossaPocket** at the bottom (a zip with `GlossaPocket.apk` inside).
4. Copy `GlossaPocket.apk` to the phone and open it. Android asks once to allow installing from that app (Files / Chrome): allow it.

A new version installed over the old one keeps your words, books and dictionaries.

## Updating (Glossa on the PC does it)

Once: clone this repository to the PC (GitHub Desktop → Clone, or `git clone`), then in Glossa on the PC: **Settings → Backup and updates →
Glossa Pocket into your GitHub folder** (it finds the clone by itself; "Look for the folder" if not). From then on, when a newer
`glossa-pocket.zip` lands in Downloads, Glossa unpacks it into that folder, commits and pushes it (Ask / By itself / Off). GitHub builds the
app (about 5 minutes) and the phone offers it under **Settings → Updates**. Pushing uses git's own sign-in on the PC (GitHub Desktop or
`gh auth login` sets it up); without it, Glossa commits and tells you to push.

By hand instead: unpack `glossa-pocket.zip` straight into the clone (its files are at the top of the zip, so "Extract here" inside the
folder is right), then commit and push.

## Guides (26 Dec 2026)

Every page, panel and menu explains itself in steps the first time you open it: the part it is about is lit, and a card says what each button there does. OK goes on,
Back goes back, Skip guide closes it, and "1 of 6" at the top lists the steps. The first one goes round the app. A video waits while a guide is open.
Again: the ? at the top of a page or panel, or Settings → Guides, which lists all 129, goes to the page of the one you tap, and can switch them off or show them all again.

The texts are in `app/src/main/assets/guides/*.txt` (how they are written: `core/GuideText.java`), what opens them is `Guide.java`. **A new page or panel needs a guide, and a
button that gets another name needs it there too**: `GuideTest` fails otherwise, and `GuideWalk…Test` goes to every page and looks for every button a guide names.

## The Latin plan on the phone (28 Dec 2026)

Words → Latin plan, with Latin chosen: the plan of Glossa on the PC (Words → Latin plan there), a quarter of an hour a day. It needs the newest Glossa on the PC, where the plan is set up once.

- **Today**: words to repeat, one step of the chapter, three questions, with one button. Home says what is left of it.
- **The steps of a chapter**: its words, the notes before you read, listening, reading (in the Reader, at the place where the chapter begins), grammar, exercises, extra stories, telling it in your own words, and the check with ten questions.
- **Without the PC**: the chapter you are at and the next one are on the phone, with sound, pictures, answers and (over Wi-Fi) the recordings. Exercises are marked on the phone by the PC's own rules (`core/LatinMark`); what you do changes the plan at once (`core/LatinDay`) and waits until the PC has it, and the PC until Anki is open.
- Correcting your sentences needs the AI of the PC. Told without it, they are kept and corrected later.
- `LatinPlan` keeps the plan and the line of answers, `LatinPage` is the page, `LatinRun` the words and questions, `LatinText` notes, stories, recordings and telling. The texts and exercises come from your PC; none are in the app.
- Checked with tests and with a real Glossa in the cloud. Not tried on a real phone.

## Your books on both sides (28 Dec 2026)
- **Books you add on the phone go to the PC's Reader** (`OwnBooks`), over Wi-Fi after a sync and while charging, the last read first, one at a time. A book the PC has already is
  not sent: the two are tied together. From then on place, name, shelf, highlights and bookmarks go both ways. Web pages kept as books stay on the phone. Settings → The PC →
  *Your books to the PC* switches it off.
- **Highlights catch up** (`PcNotes`, `core/Highlights`): one made, changed or taken off while the PC is off goes there with the next sync, and those made on the PC come here.
  A book that is no longer on the PC keeps its highlights on the phone. Needs a Glossa on the PC of the same day or later for the books, and to take highlights off here that were taken off there.

## What next (28 Dec 2026)
- **Words → What next** (`NextWords`, the PC's `/api/nextup`): the next hour or so of everything you have, by the words you will meet again elsewhere; **your goal** with the steps
  that lead up to it; the **key words** of a title, to save for cards or mark as known; and **Meet them again**, what brings back words you are about to forget. Home shows the best three
  under *Next for your words*. The PC counts; the phone keeps the last list and the key words you opened, so they are there with the PC off.

## Corrected words, other versions of a passage (28 Dec 2026)
- **Claude without the PC** (`AiLink`, `core/ClaudeApi`): with a key in Settings → Claude the phone asks Claude directly while the PC is off. The PC is asked first; what the phone spent goes there with the next sync, so one monthly limit counts both. The key is never in a backup.
- **Correct the text** (`TextFix`, `core/Fix`): hold a paragraph, or the word card → More. One place or the whole book; highlights keep up. The PC's copy is corrected with the next
  sync, and what is corrected on the PC changes the copy here.
- **⇆ Other versions** (`Versions`): the passage you are on in the Vulgate, Erasmus, Castellio, the Greek …, a chapter at a time, kept for when the PC is off. *Read here* opens the
  version at the same place. Both need a Glossa on the PC with `/api/pocket/versions` and `/api/pocket/fix`.

## Books from ReadEra (26 Dec 2026)

Read → Add a book → From ReadEra takes a backup of the reading app ReadEra (.bak). The backup has no books in it, only what ReadEra knows of them, so the books are taken
from their folder on the phone, found by size and name. Each goes to the language its text is in; place, quotes (as highlights), bookmarks, notes, stars, series and collections
(as shelves) come along. It works in the background, goes on after a stop, and a newer backup adds only what is new (`FromReadEra`, `core/ReadEra`).

## Shelves of your own, folders sorted by language (27 Dec 2026)

- **Shelves**: hold a book → Shelves, or Read → Filter → Change my shelves. With the PC linked they are the PC's shelves too: a book of the PC changes there, a book of the phone stays here (`OwnShelves`, `core/Shelves`).
- **Add a folder** looks into each book and puts it with the language its text is in (`BookFolder`, `core/BookLang`). It works in the background. One file opened by hand goes to its language too.

## New look for lists, books and series, and twelve new things (26 Dec 2026)

- **Changing the language**: the button at the top has the flag and the name; the panel under it shows for each language what you read and watched last, and how many words you know (`Langs`, `Flag`).
- **How hard it is**: one mark with a word, a colour and the share of words you know, the same on books, series, episodes and in the lists (`Ease`).
- **Editing**: title, author, stars, level, tags and more on one page; the cover from the internet, your pictures, the camera or a scene of the video (`EditInfo`, `CoverPick`). A book or series from the PC takes the changes along with the sync.
- **Series pages, list rows and menus** drawn anew (`SeriesPage`, `Kit.pictureRow`, `Menu`).
- **Latin by chapter** (Words → Latin plan, in Latin): Familia Romana from the first chapter: its points, its text when the book is in your library, drills of the endings it brings (`LatinPath`, `core/LatinForms`).
- **Correct my writing** (Words): a few sentences, corrected by the AI on the PC, each change with its reason (`Writing`).
- **In another language…** (player menu): the other dub of the episode, at the same line (`DubSwitch`).
- **Your grammar books** (Words → Grammar, and on the page of a point): the page of your PDF on the PC that treats it, with zoom, contents and search. The last 150 pages stay on the phone (`GramBooks`, `Zoom`).
- **Loop a stretch…** (player menu): several lines round and round, with a pause if you like (`Stretch`).
- **Calendar** (Home → This week): what each day held, on the phone and the PC (`DayCal`).
- **The word card opens small** (`WordSheet`, `Rise`): word, main meaning, 🔊 and the buttons; dragged up it is whole. A tap on another word of the
  page takes its place, ‹ or Back returns (`UnderCard`). ▶ plays the line again, "Meaning here" stands in the card, "Known" can be undone.
  With the PC on, ✨ says in a few words what the word means in the sentence; the AI can tick the meanings that fit. On the whole card the first entry is
  open and the others are one line each; ❝ opens an example, ⓘ forms, origin and synonyms. All of it can be set under More ▾ → The popup (`WordSheet.popRows`).
- **Look up over other apps**: the tile and marked text open the word card on top of the app you are in (`Quick`).
- **Hear them as one audio**: your marked and replayed lines one after the other (`HardAudio`).
- **Listening queue**: podcasts, episodes and audiobooks in your order (`Later`).
- **Speed** is kept for each series, podcast and audiobook (`core/Speeds`).
- **Say when the PC is done** (Settings → The PC): a notification when a transcript or a video is ready (`Ready`).
- **Your own picture on a card**: from the gallery or the camera (`FramePick`). On cards the PC makes it needs the newest Glossa there.

## Picked words (29 Dec 2026)

A second way to watch, as on the PC (player menu → Picked words…, off at the start). You say how many cards a video should give: one every so many minutes, or a fixed number. The best new words are chosen, each with its clearest line, spread over the video.

- Their lines are marked in the list and in the subtitle, with yellow marks on the time line (green once the card is made).
- The video stops after each: **Keep**, **Skip** (the next best word takes its place) or **I know it**. It can also play the line once more before it asks, or play on without a stop. Skip and I know it have an Undo.
- Words from earlier in the video, for example those that came in for a skipped one, are asked at the end, each after its line.
- With the PC in reach, its frequency lists, the other episodes and your history say what a word is worth; without it the frequency lists in the phone's dictionaries do.
- Code: `core/Picked` (the rules, the same as the PC's `mine_gui_picks.js`), `Picks` (the question, the list), hooks in `Player`. Checked with a stand-in for the video player, not on a phone.

## Grammar explained in more depth (25 Dec 2026)

- **The page of a grammar point** (Words → Grammar) shows the PC's long explanation for German, Italian, Ancient Greek and Latin: the idea, how to get it more easily, examples by use with the form in colour (tap one to hear it), how Croatian and English do it, and how to tell it from the points it is mixed up with. Once opened, it stays on the phone.
- **In my videos**: the lines of your videos and podcasts with that point, played one after the other. **Listen first**: you hear a line, and its text comes when you tap; the next one waits for that. **In my books**: sentences of your books. The PC finds the lines (`/api/pocket/grammar/find`), so it needs the newest Glossa there. `GramDeep.java`.

## Book contents and word counts (26 Dec 2026)
- **Contents**: "Zweites Kapitel: Der Rat von Elrond" instead of only "ZWEITES KAPITEL", with the parts and books as headings over their chapters ("ZWEITER TEIL: DIE ZWEI TÜRME", "DRITTES BUCH"). Where the count starts again without a heading there is a line between them. Books already on the phone get this the first time they are opened; the text and your place in it stay as they were.
- **Words**: how many words each chapter has (Contents), how many words the book has and how many you have read (the book's page, and the top of the Contents). Only words in the language of the book count: an English introduction, notes or a translation are left out, and the book's page says how many. To see it while reading: Reader options → Page → “At the bottom of the page” → “Words read”.
- Added before 26 Dec 2026 and no headings for the parts? In many books they are pictures, which older versions left out. Open the book's file again: the book you have gets the names, and your text and place stay (28 Dec 2026).
- Checked with tests (`coretest/toc-cases.json`, `count-cases.json`) and tried on free EPUBs and old novels in German, Italian and French. Not tried on a real phone. In languages with Latin letters a single foreign sentence can slip through; a whole introduction does not.

## Thirteen new things (25 Dec 2026)

- **Volume boost and even volume** (player settings → Sound, and an audiobook's menu): 1.5×, 2× or 3×; quiet talk is lifted and loud scenes are held back. Kept apart for videos, podcasts and audiobooks.
- **Clip digest** (Watch and Words): short scenes of your videos with one new word each, upright and full screen. Swipe up for the next, tap to keep the word.
- **Reading aloud** (Reader options): speed, the phone's voices to choose from, a pause after each sentence.
- **Translation without internet** (Settings → Dictionaries): Google's small translator on the phone, for when the PC does not answer. Marked with ≈: a rough help. Not for Latin and Ancient Greek.
- **You know this from …**: on the word card, words you know in your other languages that look like it. "You know this" when the dictionaries give both the same meaning, else "Looks like".
- **Old spellings**: Thür, étoit, dixo open the entry of today's word, and are coloured like it (`core/OldSpell.java`).
- **Notes on a highlight** (hold a paragraph in the Reader): a line of your own under it, typed or spoken. With a book from the PC it goes to the PC too.
- **Small window**: say the line again, play or pause, mark the line.
- **In the car**: podcasts and audiobooks that are on the phone show in Android Auto (`Car.java`). Android Auto hides apps from outside Google's shop until "Unknown sources" is on in its developer settings; Settings → Watching and reading → In the car says how.
- **Memory hint**: for a card missed three times, a short aid by the PC's AI or by yourself. It then stands under the answer.
- **Worth mining** (Words): the common words you still lack, best first, each with the reason. The last list stays on the phone.
- **Look up from any app**: a tile for the quick settings (Settings → Dictionaries → Look up from any app).
- **Sleep timer**: the sound fades in the last minute; a shake of the phone gives ten more.

## Book files (25 Dec 2026)

- "Open a file", "Add a folder", "Open with" and Share take EPUB, MOBI, AZW, AZW3, PRC, PDF, FB2 (also .fb2.zip), DOCX, ODT, RTF, HTML, Markdown and text. All are read on the phone, without the PC.
- What a file is, is seen from the file itself (`core/BookFile.java`), not from its name. Chapters, cover, author and year come along where the file has them.
- A folder that has the same book as EPUB, MOBI and PDF gives it once, in the best of them.
- A scanned PDF has only pictures: the phone's text reader reads them in the background (Latin letters and Japanese; Greek and Cyrillic need the PC).
- Not possible: books with copy protection (most from Amazon), KFX, old Word .doc, DjVu (the PC reads those). The app says so.
- PDFs are read with PdfBox-Android (Apache License 2.0). The readers for the other kinds are Glossa's own.

## New in 2.1 (14 Dec 2026): Material 3 look

- A Material 3 top bar: one slim row with the language (‹ DE ›), the sync state and the settings button, and the page's large title under it. "23,279 known words" shows only on Today and Words.
- Navigation bar as in Material 3: a pill behind the chosen tab's icon.
- Buttons are Material 3 buttons: 40 dp pills (filled for the one main action, tonal for the others), round icon buttons with no fill, and a ripple on every tap.
- The rows of actions (Add a book, From the PC, Grammar …) are small outlined chips. Filter chips (Saved / Known, Reading / Finished) get a tick when chosen.
- Library's Watch / Read switch is a Material 3 segmented button.
- Today's three "Look up / Read a picture / Quiz me" cards became one row of chips. Saved words are a list with lines between items, not a stack of cards.
- Outlined text fields, 28 dp dialog and sheet corners, Material 3 switches. Settings say "The PC" and "Same as the PC".

## New in 2.0 (13 Dec 2026): three tabs, swipe the queue, headphone mode

- **Three tabs**: Today, Library and Words. Library holds Watch and Read, with a switch at its top (it opens on the one you had last). Settings stay behind the gear.
- **Anki reviews** (Today → Review, needs AnkiDroid): the cards with their own designs. Tap shows the answer, a swipe gives it, a tap on a word opens its card. "▶ Scene" plays the moment of the video a card is from; a small clip of it is kept, so it still plays when the video is deleted (Settings → Cards → Scenes of your cards). In the menu: Fix this card, Short sessions, Cards you forget most.
- **Today** adds the PC's Mining queue ("12 sentences in the Mining queue · Swipe") and the cards due in AnkiDroid ("40 reviews in AnkiDroid · Review") above the rest.
- **Swipe the queue**: the Mining queue as full-screen cards with the scene's picture and sound. Swipe right to keep, left to drop, ↶ takes the last one back. At the end, "Make the cards" has the PC make them with their sound and picture.
- **Syncs by itself**: when the app opens after 5 minutes away and every 15 minutes while it is open. The Sync button became a chip that says how fresh it is (✓ 4 min, PC offline). A tap still syncs at once.
- **Headphone mode**: a video that is playing when the screen goes off (or you leave the app) goes on as sound, with lock-screen controls. Headphone buttons and the notification's ‹ › step to the previous / next line. Back in the player, it goes on from there. Player settings → Headphone mode can switch it off.
- **Player gestures**: swipe sideways on the picture for the previous / next line, double tap to hear the line again, hold a word of the subtitle to put a card for it in the Card tray. Player settings → Gestures can switch them off.
- **Share a screenshot to Glossa**: Share → "Read in Glossa" on any picture. The PC reads its text and you tap the words. (Sharing a link already sent it to the PC to download.)
- **Emulator check**: every GitHub build now starts the app on an Android 14 emulator, shares a text and a link to it and photographs the screens (artifact "screens"). If it crashes, no release is made, so the phone is never offered a broken build.

## New in 1.9 (8 Dec 2026): player settings like the PC's

- Classic is the default layout. While the video plays, the controls (top bar, time bar, buttons, switches) go after 3 seconds without a touch, in every layout; a touch brings them back (Player settings → Controls go while it plays: 2 / 3 / 5 / 8 s or never).
- Player settings (the ⚙ in the player): Subtitles show (always / only while paused / i+1 lines / i+1 while paused / never), Translation shows (always / only while paused / never), Blur the line until I tap it, glosses, karaoke, black box behind the subtitles; Auto-pause (off / one unknown word / unknown words / every line) and Then (stay paused / play on after 1–5 s); Skip the gaps between lines (2–4×); Auto-mine; Layout. Each language keeps its own.

## New in 1.8 (8 Dec 2026): the rest of the PC's features and look

- Read: press and hold a paragraph to highlight a sentence (a book from the PC gets it in its quotes there too); Highlights of all books; Articles from the PC's RSS feeds open as books; Listen marks the word being said (read-along).
- Watch: MyAnimeList (Watching / Plan to watch, episodes, score, how much you understand); Saved clips (the phone's and the PC's, with their sound).
- Subtitles from the PC with Whisper, Groq or Azure, with a translation if you like.
- Player: Layout (Classic / Cinema / Line study, Menu → Layout); Glosses, Karaoke and Auto-mine (Menu → Study); Save this line as a clip; character names of the show (from the PC) say so instead of a lookup.
- Look: the PC's font (Inter), the banner's Glow / Glass / Pill buttons and its lettering (Settings → Look).

## New in 1.7 (8 Dec 2026): the PC's lists and look

- The app icon (launcher, installer, updates) is the Illuminated initial, as on the PC. The old blue icon is gone.
- Words → Statistics: your words by state, this week against last week (cards by day, minutes, known words gained), Next words and Missing words from the PC; a word opens its card.
- Watch → To watch: the PC's To watch list (add a link or a title, tick one off, download a link) and Up next, streamed from the PC. A shared link can go to To watch too.
- Home: Continue watching turns between up to four videos, with dots.
- Episode rows show the length and a progress bar.
- Theme "Follow the phone": dark when the phone is dark, light when it is light.
- Swipe sideways between Home, Watch, Read and Words (Settings → Look can turn it off).

## New in 1.6 (8 Dec 2026): closer to the PC

- **Watch from the PC**: Watch → From the PC → an episode → ▶ Watch now streams it from the PC (same Wi-Fi or Tailscale), with the
  subtitles copied next to it: coloured words, the word card, marks and positions work as with a copy. Hold a streamed video → Copy to
  the phone. ⬇ Next 3 / ⬇ All copy several episodes for offline. Episode names come from the PC.
- **Cards from a streamed video** go to the PC, which makes them whole (sound and picture), a few seconds later.
- **Word states**: the word card has 1 Seen · 2 Suggested · 3 Learning · 4 Known · ✕ Ignore, the PC's keys 1–4 and x, synced both
  ways; they colour subtitles and books. Words → Word states lists them.
- **Continue from the PC** on Home: what you were watching or listening to on the PC, one tap to go on from there.
- **Podcasts**: Watch → 🎧 Podcasts lists the PC's podcasts; episodes downloaded on the PC stream from it with their transcripts as
  subtitles, the others play from their own address; where you stop goes back to the PC.
- **Search lines**: the PC's sentence search over all your videos and books; a video line plays from that second.
- **Grammar**: the PC's grammar points come with each sync and are found in lines on the phone (word card, Words → Grammar, Wrap-up);
  Learning / Known and the points met go back to the PC's Grammar page.
- **Grammar practice** (25 Dec 2026): Words → Grammar has the PC's practice: Five minutes, Say it yourself, Rewrite, Review, By ear, Word order, Verb patterns, Easy to
  mix up, Placement check, What gives you trouble. The phone takes five days of it along (`GramPack`, `/api/pocket/grampack`), so all but the last two work with the PC off;
  the answers wait on the phone with their time.
- **Warm-up and Wrap-up** around an episode (Player menu → Study: Ask / Always / Off): the new words of the episode before it starts,
  words to mine + grammar + a quiz at its end.
- **Same look per language**: a language with its own theme or accent on the PC looks that way on the phone too.

## First start

1. **Settings → Dictionaries → Import a dictionary**: choose `wty-it-it.zip` (and `wty-it-it-ipa.zip` for pronunciation). It takes a minute or two.
2. **Settings → The PC**: paste the link from Glossa on the PC (Settings → Phone access). *Save and test*, then press **Sync** at the top.
3. **Settings → Cards → AnkiDroid fields…**: choose the note type, the deck and which field gets what (sentence, translation, definition, sound, picture...). AnkiDroid asks once to allow access.

## What is checked and what is not

The logic (dictionary import and lookup, word colours, subtitles, EPUB, sync, the PC's side) has tests that run on a computer: `sh coretest/run.sh` (add the dictionary zips as arguments to also test them). The screens, AnkiDroid and the video cutting use Android itself and were checked to compile against Android's library, but not run on a phone. If something does not work, tell me what you tapped and what you saw.

## Japanese on the phone (new, only compile-checked and unit-tested on a computer, never run on a phone)
- Import `jitendex-yomitan.zip` (or JMdict) and, for pitch, the NHK zip. Japanese text is then cut into words by the longest headword in the dictionary; inflected forms (食べた, 書かれなかった, 勉強します) are traced back to their dictionary form. The word sheet shows the reading and the pitch number.
- Less exact than the PC (UniDic): words missing from the dictionary come out as single kanji or a katakana run, and 東京都-like headwords can swallow a boundary.
- Subtitles: Settings → Jimaku key (jimaku.cc → your account) adds Japanese subtitle results to the search.
- Aozora Bunko `.txt` files (Shift-JIS) open as books; ruby marks, notes and the colophon are removed.
- Furigana: Settings → furigana: over words you don't know yet (default), over every word, or off. Inflected words get the reading of their kanji only (食べた → た over 食). The reading is also on the word sheet. Drawn with a custom text span that makes extra room above each line: never seen on a real phone, so line spacing may need adjusting.
- Weak kanji cards: import the KANJIDIC zip (Yomitan format) as a dictionary, then Settings → Japanese: cards for weak kanji. It takes the commonest of the 2500 kanji that your known words use at most twice and makes one card each through your normal card settings (AnkiDroid or tray): kanji as the word, meanings as the definition, readings, known words that use it as the sentence.
- Not on the phone: grammar spotting, kanji table, manga panels, game text, the local audio server, word-audio folder, pitch practice, Kitsunekko.
- A dictionary zip with a damaged checksum (the NHK file I tested has one) is refused: download it again.

- Stopwatch: the Reader and the Player bars show today's reading / watching time as a small clock (⏱ 12:34); tap it to pause and resume. The time still counts by itself while a video plays or you touch the screen, and goes to the PC at each sync.
- Stopwatch: hold the clock to set today's time or reset it. (The PC adds the phone's seconds at a sync, so lowering it here does not lower the PC's total.)
- Language: ‹ › beside the language name on every page step through the languages; the name still opens the list (Japanese included).
- Read page: a Continue card for the book read last; tapping it or its cover opens the book.
- Underline only (Settings, and Reader options): coloured line under words, no coloured background.
- Fonts: eleven for books (medium, black, casual, cursive, small caps, typewriter serif added).
- Wrong word cut? In the word sheet, under the sentence: ◂+ ◂− −▸ +▸ take a character more or less at either end and look the new word up.
- Player portrait layout: video on top, slim timeline and controls below, like the redesign. Parse-checked only: never run on a phone.
- Stopwatch per video / book: the clock shows the time on the video or book open now; hold it to see today's total, set either, or reset. (Kept per file name on the phone; not sent to the PC.)
- AI helpers (need the PC linked, its Claude key or Ollama): ✨ Grammar / Examples / Simpler under the sentence in the word sheet; Reader options → “What is this chapter about?”; Home → “Quiz me” (a multiple-choice quiz of words mined lately).
- Round tick boxes in the word sheet; Watch page has a Continue watching card.
- Japanese: Yomitan zips of 国語 dictionaries (新明解, 大辞林, デイリーコンサイス), Kanjium pitch accents and the Anime & Jdrama frequency list import like any other dictionary. Not tried with those exact files on a phone.

## Limits

- Sound is cut from the video as it is (no re-encoding): AAC (most MP4 / MKV) and Opus / Vorbis (.webm). Other sound formats: the card is kept for the PC.
- The phone does not make subtitles (Whisper) and has no grammar colours (needs spaCy); words are coloured by their dictionary forms.
- The PC link is plain HTTP on your own network. Do not use it over the open internet; Tailscale is fine.
