# Kuroiru for Android (unofficial)

Native client for kuroiru.co, written in Kotlin with Jetpack Compose. Android 8.0 or newer.

- Build: `./gradlew :app:assembleRelease` (needs Android SDK 36 and JDK 17+). APK: `app/build/outputs/apk/release/`
- Tests: `./gradlew :app:testDebugUnitTest`. With `KUROIRU_LIVE=1` a test also walks every screen against the real site and saves screenshots to `app/build/shots`.
- Release: raise `versionCode` and `versionName`, rewrite `RELEASE_NOTES.md`, push to `main`. `.github/workflows/release.yml` tests, builds and publishes the APK under Releases.

Notes
- Data comes from the endpoints the site publishes or uses itself. `robots.txt` and the About page document `/api/anime/{id}` and `/api/manga/{id}`; the airing schedule is read from the `/app` page, so a redesign there can break Home and Calendar.
- The site rate-limits (HTTP 429). Answers are cached (10 minutes for the schedule, 1 hour for the rest) and reused offline.
- The app shows only the `licensed` streaming links; adult titles and tags are left out.
- The list is stored on the device in `library.json`. Signing in (Kuroiru's own page in a WebView) keeps the anime list in step with the account through `/backend/account`, using the same requests as the website. The site changes the session id with every answer, so the app keeps the newest one in a private file (`Session.kt`), never in the WebView. The watchlist rows on Home follow the site's `renderWatchlist()`. Manga stay on the device: the site's response format for a manga list is not public.
- `app/debug.keystore` is a public debug key so sideloaded updates install over each other. Use a private key for a store release.
