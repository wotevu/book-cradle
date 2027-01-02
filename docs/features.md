# Features

Everything the app can do.

## Library
- Works without a server too: the files of the phone, reading, marks and the settings need no sign-in. Signing in later, or out again, leaves the books of the phone as they are; downloaded books can still be read after signing out
- Sign in to a Grimmory server; the password is not kept, the sign-in is encrypted with the phone's key store. The address can be typed as it is known at home, such as `nas.local:6060`; the app finds out whether the connection can be encrypted, and says so if it may not be
- Says clearly when a server is too old for something, only allows single sign-on, or is no Grimmory server
- Reads EPUB, MOBI, AZW3, PRC, FB2, HTML, Markdown and TXT, also packed in a ZIP file. Books with a shop's copy protection (DRM) do not open
- A book with several formats is read from its EPUB, also when that is not the main file; without one from its AZW3, MOBI or FB2. Those are downloaded when they are opened, and the place in them is shared with Grimmory's web reader
- Home: the book you are reading, the next books of your series, recent books, your shelves, and what is new on the server
- Library: covers with 2 to 8 books in a row, large covers, or a list. Its heading is a menu: the books of Grimmory, or the files of the phone; below it, one library of the server or all of them
- One swipe after the other goes from Home through the whole Library: all books, series, authors, shelves, genres, tags, ratings and what is downloaded
- Back goes up through folders and pages; from Home or the Library it leaves the app when pressed twice
- When the server cannot be reached, the books from last time stay and the app looks for it by itself; it says when the server is back
- A tap on a book reads it, a double tap opens its page, holding it opens its menu
- What the app opens with: where you left off, the last book, Home or the Library
- A page for every book: its series in order, what it is about, your reading, notes, reviews and files; a page for every series
- All books, or by shelf, series, author, tag, genre or rating; the folders of a library can be browsed
- One button above the books for the order (title, author, date added, library or last read, both ways), the filter (unread, reading, finished, only what is on this phone) and the layout; search
- Advanced search inside the search field: every filter the server has (read status, genre, tags, library, shelf, author, series, publisher, format, language, pages and more), with counts; include or leave out values, any or all of them. The filters and their values come from the server, so new ones appear by themselves
- The same filters work without the server for downloaded books and for the files of the phone: there they look into the books of a folder and of the folders below it
- Pin books on top, forget a reading place, random book, shortcut on the home screen, send a book file to another app
- Choose several books: download, shelves, read status, lock details, fetch details
- Add books through the server's inbox (BookDrop)
- Phone files: the folders of the phone and of an SD card, as a list, a grid or large covers, with a switch for names, details, progress and folders first; sort by name, size or time, search; the last folder is remembered. Needs the permission "All files access", which nothing else in the app does
- Book files on the phone open like books of the server: recent books, progress, reading times, bookmarks, highlights and notes, all kept on the phone. Other kinds (PDF, CBZ, ...) are listed and can be handed to another app
- A plain text gets chapters where it has headings, and lines that were cut at a fixed width are joined again. Its encoding is found out, old Chinese, Japanese, Korean and Russian ones too
- "Open with" for all these files in file managers, browsers and mail apps. A file that cannot be read where it lies is copied into the app first
- A book whose file was deleted elsewhere leaves the list by itself; one on an SD card that is only pulled out stays, with its place
- For one file or several: send to the server's inbox, delete; also share, and book information as the file gives it
- Nine themes for the whole app, six dark and three light, each with a small preview; one for the day and one for the night, by hand or with the phone's dark mode; ten accent colors or one of your own; the page of a book keeps colors of its own
- Settings hold only what no menu has; everything about the page of a book is in the menu of the book
- After a crash the app says so at the next start and has a report ready. It stays on the phone until you send it, and leaves out your server, your name and your files
- Fingerprint or PIN at start, electronic paper (black on white, nothing moves), pure black for AMOLED screens, backup and restore

## Books on the phone
Books are read straight from the server, chapter by chapter. Copies on the phone come on top of that:

- Download a book, or several at once, to read it anywhere. Downloads go on when the app is closed, with a notification that can cancel them, and are tried again when the server was away
- A cache of the books you read: a few seconds after you open one, a copy is fetched in the background. The last 5 books and at most 500 MB are kept; both can be changed, limited to Wi-Fi, or switched off
- A mark on the cover of a downloaded book, and a ring that fills while it comes
- A page with every stored book and its size: remove it, keep a cached one as a download, or the other way round
- A stored book opens without the server. If its file was replaced there, a new copy is fetched
- Reading places and reading times wait on the phone while the server is away, and are sent later

"Send file" puts a separate file in the cache until the next start.

Books among the phone files stay where they are; only the app's list of them, their covers, places and marks are kept in the app.

## Reading
- Reading modes: one endless text from chapter to chapter, or chapter by chapter with a pull at the end, or pages from left to right or right to left; the pages follow the finger, with a curl that is held by its corner, four more animations or none, and a rustle of paper that follows the speed; 6 kinds of autoscroll, among them speed reading (RSVP)
- Font (three included, or your own files), size, weight, colors, spacing, margins, justified text, hyphenation
- Your settings count, not the book's own formatting. What should look as it does in the book is up to you: bold and italic, centered lines, fonts, font sizes, colors, indents, paragraph spacing. One tap shows the page as the publisher made it
- Layouts: Standard, Compact, Airy, Printed book, Web novel, Large print, and your own; each sets font, size, spacing, indents and margins at once
- 15 page themes, dark and light, tried on a sample page, and any picture as a theme of its own, with transparency and blur; themes with export and import; day and night by the clock
- Taps by zone or 9-square grid, long tap, swipes, volume and headset keys, shake: each can do one of 33 things. While the text scrolls, a tap anywhere opens the menu
- The reader's menu: up to 16 buttons with their names, chosen by holding one of them; a slider for the place with the chapter before and after beside it; the way back to places you jumped from
- Bottom line: battery, clock, chapter, pages, percent, time left in chapter and book
- Chapters, bookmarks and pictures in a side panel; books without a real list of contents get names from the first words of each chapter; search in the whole book with regular expressions
- Hold a word to see its meanings in a small box beside it, together with the buttons for highlights and notes; and a menu for choosing between the dictionaries that know the word. "Look up" shows everything, with examples and similar words, says the word aloud and searches it on Google
- Three English dictionaries to choose from, in the introduction or in the settings: Wiktionary (628,000 words), WordNet (128,000) and Webster's of 1913 (101,000). They are downloaded once and work without internet. Files in the StarDict format can be added; another app or a web page can be used instead
- Highlights in 5 colors and 4 styles, notes, translation, share; all kept on the server, or on the phone for books that are only there
- Words are split at the end of a line in eight languages
- Footnotes open where you are, also when the finger lands a little beside the mark; two pages next to each other, always or only in landscape; a reading ruler in two styles; both are switched on in the reader's menu
- The reading place is kept on the server, and on the phone while the server cannot be reached

## Notes and reading times
- Highlights, notes and bookmarks of a book on one page, by kind and color, with search and export
- Every reading session is told to the server with its time and progress; what happens while the server is away waits on the phone and is sent later
- The page of a book shows its sessions, on this phone and elsewhere, the time read, and how long the rest will take at your speed
- Read status and finished dates, as in Grimmory
- Reminders to take a break, or at a set time

## Read aloud
- Any voice on the phone; volume, pitch and speed over the page; the spoken words are marked; two fingers up or down change the speed while they move; its gestures are shown once, before the first time; a long swipe sideways ends it
- Goes on with the screen off, with controls on the lock screen and the headset
- A lock beside the button of the panel makes the page ignore every touch until it is tapped again
- Pause after commas, sentences, paragraphs or pages, for as long as you like; a sleep timer

## Replacements
- Names on the page, for one book or for all
- Only what is spoken, for one book or for all; the page stays as it is
- Plain text or regular expressions, search, import, export

## Metadata, as in Grimmory
- See and edit every field; lock fields one by one or all at once
- Edit several books together: add to, replace or empty authors, series, genres, tags, moods, publisher, date and language. The last such edit can be undone, also later: every book gets its own old details back
- Search other sites through the server, compare old and new, take over what you tick
- Let the server fill in details by itself, for one or several books; it asks before
- Covers: search, from a file, from a link, from the book, made from the title, lock
- Read status, rating, shelves

What is meant to come is in [Planned](roadmap.md).
