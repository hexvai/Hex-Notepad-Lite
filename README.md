# Hex Notepad Lite

A lightweight, premium dark notepad for Android. Folders, recent notes,
search, and a distraction-free editor with auto-save — no accounts, no ads,
no tracking. Notes are plain `.txt` files in the app's private storage.

## Design

- Background `#101010` · Surface `#1C1C1C` · Accent `#C6FF00`
- Text `#FFFFFF` / `#999999`, subtle `#2A2A2A` borders, 20dp rounded cards
- Java + XML layouts, no UI libraries, Android API 24+

## Features

- Folders in a 2-column card grid with note counts, See all, and a + New Folder button in the header
- Home shows folders only; notes open inside their folder
- Floating lime New Note button inside folders (home shows folders only)
- Quick Link & Key copy: a URL and a key (e.g. `16373938383837:727282828`) in a note
  get separate exact-copy rows on the note card and in the editor; keys can also be
  added/edited manually and are stored beside the note, never inside its text
- Search across folders, note titles and previews
- Rename, delete and move notes (long-press or ⋯ menu)
- Editor with editable title, visible auto-save status and word count
- Copy, Paste, Share, code blocks, and a Links & code extractor
- Keyboard-friendly layout; actions stay above the keyboard

## Build

```sh
./gradlew assembleDebug      # installable debug APK
./gradlew assembleRelease    # signed if keystore.properties exists
```

Release signing: create `keystore.properties` (gitignored) with
`storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
GitHub Actions builds a debug APK artifact on every push to `main`.
