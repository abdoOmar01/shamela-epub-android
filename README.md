# Shamela → EPUB for Android

Android version of [new-shamela-epub](../new-shamela-epub). Paste or share a book link from
[shamela.ws](https://shamela.ws) and get the same lightweight, Kindle-friendly EPUB as the web app.

## How it works

The conversion code is the web app's own JavaScript, copied unchanged. It is not a port.

- `app/src/main/assets/web/js/` holds the web app's `public/js/core/*`, `cover.js`, `cache.js` and
  `vendor/fflate.js`. The `syncWebCore` Gradle task copies them on every build from
  `shamelaWebDir` (default `../new-shamela-epub/public`, set in `gradle.properties`). So a fix made in
  the web app, such as a new entry in `fixes.js`, reaches the app on the next build. The copies are committed,
  so the project also builds on its own.
- `assets/web/engine.js` is the only app-specific JS. It runs the same steps as `app.js`:
  `loadBook`, then `buildEpubs` with `makeCover`. It streams the resulting files to Kotlin through
  `window.AndroidBridge`.
- `engine/ConversionService` is a foreground service that owns a **headless WebView** running
  `engine.html`. Conversions keep going with the screen off or the app closed. It holds a partial wake lock
  and shows a progress notification with a Cancel button.
- `net/ShamelaProxy` is a Kotlin port of `lib/proxy.mjs`. It answers the JS core's `/api/html|pages|toc`
  calls inside the WebView (`EngineWebViewClient.shouldInterceptRequest`), using the same upstream URLs,
  headers, retries and concurrency. Android needs no CORS proxy.
- The IndexedDB cache (`cache.js`) works inside the WebView, so interrupted downloads resume and converting
  a book again with other options needs no network.
- `library/LibraryStore` keeps converted books in `files/library/<bookId>/`, with the EPUB(s), the covers
  and a `meta.json`. From the Library tab you can open, share (to Kindle, Play Books, email…), save to a folder,
  convert again or delete a book.
- Share a shamela link from a browser to the app, or open a `shamela.ws/book/…` link with it, and the
  conversion starts immediately with the saved options.
- **Search (بحث tab):** find a book by title or author without leaving the app.
  - `catalog/CatalogFetcher` builds a list of every book (about 8,600) from shamela.ws's public section pages:
    the home page, then 40 `category/N` pages, 4 requests at a time.
  - `CatalogStore` saves the list to `files/catalog.json` (about 1.2 MB) and refreshes it weekly, or when you tap
    the refresh button.
  - Searching is offline and uses the web core's Arabic normalization. Tashkeel, hamza forms on alef,
    ى/ي, ة/ه and tatweel are all ignored, and partial words match.
  - Tap a result to fill in its link on the Convert tab, or tap ⬇ to start converting straight away.
  - Typing a name instead of a link on the Convert tab, or sharing plain text to the app, opens Search with that text.
  - shamela.ws's own live title lookup (`ajax/book/`) returns nothing outside the site's browser session, so the
    app doesn't use it.

## Build

Requirements: the Android SDK (compileSdk 37) and JDK 17+. Android Studio's bundled JBR works.

```
# Windows (Git Bash), using Android Studio's JDK
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew testDebugUnitTest      # unit tests (URL parser, proxy port)
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # minified; signed with the debug key for sideloading
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Compose is pinned to BOM 2026.09.00 because later BOMs need compileSdk 37.1. Install that SDK platform before
upgrading the BOM.

## Checking output against the web app

```
adb exec-out run-as app.shamelaepub cat "files/library/9942/<name>.epub" > app.epub
node ../new-shamela-epub/scripts/check-epub.mjs app.epub
node ../new-shamela-epub/scripts/cli.mjs 9942 --out cli   # identical apart from timestamp and cover
```
