# ورّاق (Warraq)

Find a book on [shamela.ws](https://shamela.ws) by name, author, section or link, and get a lightweight,
Kindle-friendly EPUB of it. The *warrāq* was the traditional bookman who copied and sold books.

This is the Android version of [new-shamela-epub](../new-shamela-epub) and makes the same EPUBs. It is an
independent app, not affiliated with shamela.ws. The app is in Arabic only, whatever the phone's language
(`MainActivity.attachBaseContext`). The application id is still `app.shamelaepub`, so it updates older installs in place.

## Screens

- **بحث** (home): one field for a name or a link, and the site's sections. Tap a book for its sheet (download options,
  or open/share once it is downloaded), or tap ⬇ to download it at once with the saved options.
- **مكتبتي:** downloaded books. Open, share (to Kindle, Play Books, email…), save a copy to a folder, download again or delete.
- **Settings (⚙):** default download options, refreshing the book list, help with Kindle and with opening shamela links.
- A bar above the tabs shows the current download and the queue, and keeps failed ones with a retry button.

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
  `engine.html`. Downloads keep going with the screen off or the app closed. It holds a partial wake lock
  and shows a progress notification with a Cancel button.
- `engine/ConversionRepository` is the queue: the UI adds and cancels books, the service works through them one at a
  time. Every way a download can end (cancel, error, engine crash, Android's 6-hour background limit) goes through it,
  so nothing is left looking busy.
- `net/ShamelaProxy` is a Kotlin port of `lib/proxy.mjs`. It answers the JS core's `/api/html|pages|toc`
  calls inside the WebView (`EngineWebViewClient.shouldInterceptRequest`), using the same upstream URLs,
  headers, retries and concurrency. Android needs no CORS proxy.
- The IndexedDB cache (`cache.js`) works inside the WebView, so interrupted downloads resume and converting
  a book again with other options needs no network.
- `library/LibraryStore` keeps books in `files/library/<bookId>/`, with the EPUB(s), the covers and a `meta.json`.
  A book downloaded again replaces the old copy only once the new one is complete.
- Share a shamela link from a browser to the app, or open a `shamela.ws/book/…` link with it, and the
  download starts immediately with the saved options. Sharing plain text looks it up instead.
- **Search:**
  - `catalog/CatalogFetcher` builds a list of every book (about 8,600) from shamela.ws's public section pages:
    the home page, then 40 `category/N` pages, 4 requests at a time.
  - `CatalogStore` saves the list to `files/catalog.json` (about 1.2 MB) and refreshes it weekly, or when you tap
    the refresh button.
  - Searching is offline and uses the web core's Arabic normalization. Tashkeel, hamza forms on alef,
    ى/ي, ة/ه and tatweel are all ignored, partial words match, and «ال» is optional.
  - shamela.ws's own live title lookup (`ajax/book/`) returns nothing outside the site's browser session, so the
    app doesn't use it.

## Build

Requirements: the Android SDK (compileSdk 37) and JDK 17+. Android Studio's bundled JBR works.

```
# Windows (Git Bash), using Android Studio's JDK
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew testDebugUnitTest      # unit and UI tests (Robolectric); draws each screen to app/build/screenshots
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
