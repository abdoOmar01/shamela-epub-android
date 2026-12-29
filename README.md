<p align="center">
  <img src="docs/banner.png" alt="ورّاق (Warraq): Shamela's books as light, Kindle-friendly EPUBs">
</p>

<p align="center">
  <a href="https://github.com/abdoOmar01/warraq/actions/workflows/build.yml"><img src="https://github.com/abdoOmar01/warraq/actions/workflows/build.yml/badge.svg?branch=main" alt="Build status"></a>
  <a href="https://github.com/abdoOmar01/warraq/releases/latest"><img src="https://img.shields.io/github/v/release/abdoOmar01/warraq?label=release&color=1F6F54" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-1F6F54?logo=android&logoColor=white" alt="Android 8.0 or later">
</p>

<p align="center">
  <b><a href="https://github.com/abdoOmar01/warraq/releases/latest">⬇ Download the APK · تنزيل التطبيق</a></b>
</p>

**Warraq** finds a book on [shamela.ws](https://shamela.ws) by name, author, section or link, and turns it into a
lightweight EPUB for your phone or Kindle. The *warrāq* (ورّاق) was the traditional bookman who copied and sold books.

<div dir="rtl">

## بالعربية

**ورّاق** تطبيق أندرويد يبحث في كتب [المكتبة الشاملة](https://shamela.ws) بالاسم أو المؤلف أو القسم أو الرابط،
ثم ينزّل الكتاب ملف EPUB خفيفًا يناسب الهاتف وكيندل.

1. نزّل ملف APK من [صفحة الإصدارات](https://github.com/abdoOmar01/warraq/releases/latest).
2. افتحه، واسمح بالتثبيت من هذا المصدر إن طلب الهاتف ذلك.
3. ابحث عن كتاب، ثم اضغط ⬇ لتنزيله، وستجده في «مكتبتي».

التطبيق مستقل، ولا يتبع موقع المكتبة الشاملة.

</div>

## Screenshots

<table>
  <tr>
    <td width="25%"><img src="docs/screenshots/search.png" alt="Search results for a book name"></td>
    <td width="25%"><img src="docs/screenshots/book.png" alt="A book's sheet with its download options"></td>
    <td width="25%"><img src="docs/screenshots/library.png" alt="The library of downloaded books"></td>
    <td width="25%"><img src="docs/screenshots/dark.png" alt="A section's books in the dark theme, with a download running"></td>
  </tr>
  <tr>
    <td align="center">Search</td>
    <td align="center">Download options</td>
    <td align="center">Library</td>
    <td align="center">Dark theme</td>
  </tr>
</table>

## Features

- 🔎 **Offline search** through about 8,600 books. It ignores tashkeel and hamza forms, matches partial words, and
  doesn't need the «ال».
- 📖 **EPUBs made for reading:** light files with a cover, a full table of contents and footnotes.
- ⚙️ **Your choice of format:** printed page numbers for citation, tashkeel removed, or a separate file for each volume.
- 📥 **Downloads that keep going** with the screen off or the app closed. They queue up, and resume if interrupted.
- 📤 **Send books anywhere:** share to Kindle, Play Books or email, or save a copy to a folder.
- 🔗 **Works from the browser:** share a `shamela.ws` book link to Warraq and the download starts.
- 🌙 **Arabic interface,** right to left whatever the phone's language, in light and dark themes.

## Install

1. Download `warraq-<version>.apk` from the [latest release](https://github.com/abdoOmar01/warraq/releases/latest) on a phone with
   Android 8.0 or later.
2. Open it, and allow installing from that source if Android asks.

To update, install the newer APK over the old one; your books stay. If Android refuses because the signatures differ,
the installed copy was signed with another key, as builds made on a PC are. Save copies of your books, uninstall it, then
install the release.

## How it works

The conversion code is the JavaScript of the web app, [shamela-epub](https://github.com/abdoOmar01/shamela-epub),
copied unchanged. It is not a port, so both make the same EPUBs.

- `app/src/main/assets/web/js/` holds the web app's `public/js/core/*`, `cover.js`, `cache.js` and
  `vendor/fflate.js`. The `syncWebCore` Gradle task copies them on every build from
  `shamelaWebDir` (default `../new-shamela-epub/public`, set in `gradle.properties`), if that folder exists. So a fix made in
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

The application id is still `app.shamelaepub`, from before the app was renamed.

## Build

You need JDK 21 (the tests run on Android 16 through Robolectric, which requires it) and the Android SDK with platform 37.
Android Studio's bundled JDK works.

```bash
# Windows (Git Bash), using Android Studio's JDK:
# export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"

./gradlew testDebugUnitTest   # unit and UI tests; draws each screen to app/build/screenshots
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk (minified)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Compose is pinned to BOM 2026.09.00 because later BOMs need compileSdk 37.1. Install that SDK platform before
upgrading the BOM.

### Checking output against the web app

With the web app checked out in `../new-shamela-epub`:

```bash
adb exec-out run-as app.shamelaepub cat "files/library/9942/<name>.epub" > app.epub
node ../new-shamela-epub/scripts/check-epub.mjs app.epub
node ../new-shamela-epub/scripts/cli.mjs 9942 --out cli   # identical apart from timestamp and cover
```

## Releases

[The build workflow](.github/workflows/build.yml) tests every pull request and every push to `main`, and attaches the APK
to the run. To publish a release:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and merge that to `main`.
2. On GitHub, [draft a new release](https://github.com/abdoOmar01/warraq/releases/new), create a tag that is `v` and exactly
   the same version (`versionName` 1.2 is `v1.2`, not `v1.2.0`), and publish it. Or push the tag, and the workflow creates
   the release:

   ```bash
   git tag v1.2 && git push origin v1.2
   ```

The workflow adds the APK to the release a few minutes later. It stops if the tag and `versionName` differ or the signing
key is missing.

<details>
<summary><b>Setting up the signing key (once)</b></summary>

Android only updates an app with an APK signed by the same key, so all releases must share one. Create it (`keytool`
comes with the JDK) and choose a password:

```bash
keytool -genkeypair -keystore warraq-release.p12 -storetype PKCS12 -alias warraq \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Warraq"
base64 -w0 warraq-release.p12 > warraq-release.b64    # macOS: base64 -i warraq-release.p12 -o warraq-release.b64
```

In the repository's **Settings → Secrets and variables → Actions**, add:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | the contents of `warraq-release.b64` |
| `KEYSTORE_PASSWORD` | the password you chose |

Then delete the `.b64` file, and keep `warraq-release.p12` and its password somewhere safe outside the repository. If
they are lost, no later release can update the installed app.

To sign a local build with this key, set `WARRAQ_KEYSTORE` to the full path of the `.p12` and `WARRAQ_KEYSTORE_PASSWORD`
to its password. Otherwise, `assembleRelease` signs with your debug key.

</details>

## Disclaimer

Warraq is an independent app, not affiliated with shamela.ws.
