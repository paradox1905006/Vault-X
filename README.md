# Vault X

**Your Files. Your Cloud. Your Control.**
Android file manager + Telegram cloud drive (Bot API **or TDLib**) + self-hosted sharing with Cloudflare tunnel (Kotlin, Jetpack Compose, Material 3).
Package `com.dparadox.vaultx` · minSdk 26 · compile/targetSdk 34

## Open and run (no manual setup)
1. Open this folder in **Android Studio Koala (2024.1.1) or newer**.
2. Let Gradle sync. It downloads automatically:
   - **Gradle 8.7** (from `gradle-wrapper.properties`; Studio does not need the wrapper JAR for this)
   - the Android SDK pieces Studio asks to install (accept the prompt)
   - all libraries from Google/Maven Central
   - **TDLib 1.8.61** → `com.github.fazilus:tdlib-android:1.8.61` from JitPack (same artifact as Paradox Uploader), arm64-v8a + armeabi-v7a
   - **cloudflared** (latest, ARM64) → Gradle task `fetchCloudflared` runs before every build and saves it as `app/src/main/jniLibs/arm64-v8a/libcloudflared.so`
3. Press Run. On first launch grant **All files access**.

Command line: `./gradlew assembleDebug` (wrapper included).

> Generated without a compiler in the loop. If sync/build prints an error, paste it to Claude and it gets fixed.

### Things that still need you (cannot be automated)
- **Telegram API ID + API hash** for TDLib mode: free, from https://my.telegram.org → *API development tools*. Type them once in the app (Settings → Telegram → TDLib), then log in with your phone number/code. (No API ID is needed in *Bot API* mode, only a bot token.)

### Honest notes about the auto-downloaded parts
- **TDLib:** Telegram publishes no official Maven artifact. This uses a community prebuilt AAR on Maven Central (single maintainer, new). `:+` means newest version, which can change the API; to freeze, replace `+` with an exact version in `app/build.gradle.kts`. A JitPack alternative is listed next to it. If imports `org.drinkless.tdlib.*` fail, that artifact uses a different package and `TdlibClient.kt` needs a small change.
- **Tunnel console (no Termux needed):** Share tab → *Tunnel console* is a built-in mini terminal. *Go live* starts a tunnel to any local port and shows the public URL; preset buttons (version, binary info, DNS check, network, ping) help debug. Custom commands run via `sh -c` inside the app sandbox (`$CF` = cloudflared path).
- **Tunnel fallbacks:** cloudflared often cannot resolve DNS on Android (no `/etc/resolv.conf`; apps cannot bind port 53 either, so no shim is possible). The app therefore falls back to a pure-JVM SSH tunnel (localhost.run, then serveo.net) that logs in with an app-generated key. Console button: *SSH live*. A Termux-built cloudflared does NOT fix the DNS issue.
- **cloudflared:** the official `linux-arm64` build is downloaded. On some Android builds its DNS lookup can fail (no `/etc/resolv.conf`). If tunnels never get a URL, use a Termux/NDK `GOOS=android` build via `tools/install_cloudflared.sh <binary>`; links still work on your local Wi-Fi without it. Download is skipped silently when offline.

## Signed release build
Put your keystore at the project root as `mykeystore` (or set `VAULTX_KEYSTORE` to its path), then:
```
export KEYSTORE_PASSWORD=... KEY_ALIAS=key0 KEY_PASSWORD=...
./gradlew assembleRelease
```

## Share links: login and background
- Optional **username + password** (or password only). Browsers get a login form; wget/curl/players can use HTTP Basic auth. 3 wrong tries disables the link.
- Links keep running in the background: foreground service (specialUse, no 6 h limit), CPU wake lock, Wi-Fi lock, "Stop sharing" notification action, and the SSH tunnel auto-reconnects (the public URL may change after a reconnect; the link card updates). The Share tab asks you to allow unrestricted battery use; on Realme/Oppo/Xiaomi also enable Auto-start in App settings.

## v0.2 additions
- Gallery-style image viewer (swipe), video player with folder playlist, music player with cover art + mini bar + background playback.
- File thumbnails: APK icons, audio covers, PDF first page, zip/doc tiles. Files home has quick access shortcuts.
- Cloud: pick a destination channel/group from a list (or create one, TDLib); no chat IDs to type.
- Share login page (assets/login.html) used for password and username+password links.
- UI state (tab, folder) survives the app being killed in the background. In-app "How to use" and About (D.Paradox).

## Features
| Area | What it does |
|---|---|
| Files | Browse internal + SD/USB, list/grid, sort, hidden files, search, multi-select, copy/cut/paste, rename, new file/folder, properties, favorites, recents, storage rings |
| Recycle bin | Delete → bin, restore, delete forever, auto-clean 7/15/30 days |
| Archives | Create ZIP / 7Z / TAR.GZ; extract ZIP / 7Z / TAR / TAR.GZ / TGZ / GZ (zip-slip safe). No RAR |
| Telegram cloud | Upload queue (pause/resume/retry/priority, folder structure kept), search, download, restore all, scheduled auto-backup with de-dup, Wi-Fi/charging rules. **Mode switch:** Bot API (50 MB up / 20 MB down) or TDLib (2 GB, your own account, empty chat ID = Saved Messages) |
| Share | Per-link Ktor server: password, expiry, folder browser, search, range downloads, 3-wrong-password kill, logs + export, pause/resume, LAN URL + public Cloudflare quick-tunnel URL |
| Viewers | Image (zoom/rotate), video/audio (Media3, speed, subtitles, resume), PDF (night mode, go to page), text/code editor (find & replace) |
| Tools | Storage analyzer, AES-256-GCM vault (Keystore), app lock (biometric/PIN), themes (Material You/light/dark/AMOLED) |

Files uploaded in one Telegram mode can only be downloaded in the same mode (file IDs differ).

## Not included yet
Dual-pane view, FTP/WebDAV servers, root mode, treemap, two-way sync, folder-as-zip on share page, SQLCipher DB, PiP/background playback.

## Layout
```
data/db        Room · data/files FileOps+TrashRepo · data/telegram TelegramApi, TdlibClient, TgBackend/TgRouter
data/Settings  DataStore (token + API hash stored Keystore-encrypted) · security/Crypto AES-GCM
work/          upload worker, backup worker + scheduler · share/ Ktor server, tunnel, manager, service
ui/            MainActivity (lock + permissions), AppRoot (nav), theme, screens/
```

## Design system (v2 redesign)

- `ui/theme/Theme.kt` – brand palette (`VxPalette`), spacing scale (`VxSpace`), status colours (`LocalVxStatus`),
  typography and shapes. Modes: System, Light, Dark, AMOLED (true black). Brand colours are always used so Vault X stays recognisable.
- `ui/components/VxComponents.kt` – reusable `VxHeader`, `VxSectionLabel`, `VxCard`, `VxListRow`, `VxIconTile`,
  `VxStatusPill`, `VxUsageBar`, `VxEmptyState`.
- Bottom navigation: Files · Cloud · Share · Tools · Settings. Media moved into Tools → Media library.
- Logo: `branding/vaultx-logo.svg` (+ adaptive & themed-monochrome launcher icon in `res/`).


## v0.3 changes
- **TDLib** now uses the same prebuilt library as Paradox Uploader (`com.github.fazilus:tdlib-android:1.8.61`). `TdlibClient` was updated for that API (plain `InputFileLocal` document, native log level, R8 keep rules, restart of login when API credentials were saved after the client started).
- **Cloud → Files**: *Resend* (copies the already uploaded file to the current destination, no second upload) and *Edit caption* (edits the Telegram caption and the stored name/folder). Works in Bot API and TDLib mode.
- **Cloud → Queue**: *Resend* on finished items (uploads the local file again) and *Edit* (caption folder) on items that are not uploading.
- **Files home**: shortcuts no longer jump to Tools. Quick access has Images, Videos, Audio; Categories has APK, Documents and a custom **Add** tile. Each opens a library screen with *Folders* and *All* tabs. Custom shortcuts can point to a folder or to file types (e.g. `pdf, epub`); long-press one to delete it.
- **ZIP files**: tapping a zip opens a menu: *View contents* (browse without extracting; open files, select items to *copy to…*, *move to…* or *rename* inside the zip), *Extract here*, *Extract to…* (choose any folder), *Properties*. View/rename/move work for `.zip` only; other archive types (7z, tar, gz) still support Extract here / Extract to…. Password-protected zips are not supported.

## v0.3.1 fixes
- Tab/navigation hardening (index clamp, no repeated writes); crash reporter: after a crash the next launch shows the stack trace with a Copy button.
- Fixed list-key crashes (Media screen, zip browser), Tunnel console log IndexOutOfBounds, false "folder into itself" on paste, restore path traversal, thumbnail cache OOM risk, double biometric prompt, battery-settings intent crash.
- Storage analyzer scans are cancellable when you switch its tabs.
- R8: own code kept and not obfuscated (readable crash logs); libraries still shrunk.
- v0.1.2: TDLib 'Wrong version' abort: incompatible saved TDLib data is wiped automatically (log in again); if it still aborts the app falls back to Bot API.

## v0.1.3 changes
- First launch shows a privacy policy + terms screen with "I agree" (also under Settings → Help & about).
- Photo viewer: bottom bar Share / Rotate / Delete / Info / More. Video player: seek bar with times, previous / play-pause / next, screen rotate, fit-fill-zoom, touch lock, speed + subtitles menu, double-tap ±10 s. Tapping an empty spot hides or shows the bars.
- Files → Categories: new "New files" shortcut (everything added or changed in the last 7 days).
- Auto backup: folders are picked inside the app (add several, remove any); custom intervals such as 10m, 6h, 8d (minimum 5m; under 15m uses chained work, Android may delay it in battery saver).
- Cloud → Files lists everything in the destination channel/group (TDLib mode; Bot API cannot read history) and can filter by folder. Queue: pause / resume / cancel per item, pause all, cancel all. Scheduled backups now go through the queue. Backup tab lists what was uploaded.
- Progress with speed and time left in the notification and at the top of Cloud.
- Music: media card in the notification panel (previous, play/pause, next, close, seek).
- Cloud → DB: uploaded vs not uploaded, export / import JSON, upload to Telegram (auto-pinned, replaces the previous pin), optional auto upload with custom interval.
- R8 (minify + resource shrinking) is on for release builds, with keep rules in proguard-rules.pro.
- Database version 2 (adds a column to the upload queue; existing data is migrated).

## v0.1.4 changes
- Settings → Telegram upload delay: pause between two uploads (off, 3s, 10s, 40s, 5m, 1h or custom like 40s, 5m, 1h). If Telegram still answers with a flood wait, the queue waits exactly that long and retries the file.
- Cloud → Files: "Restore all", "Restore folder" (with the folder chip selected) and "Restore results"; four files download at the same time, with a progress card and Cancel. The ⋮ menu has Open with… (downloads, then shows every browser / player), Send again and Edit caption.
- Tools → FTP server: a built-in FTP server (port, username, password or random password, show hidden files, read-only). Other apps and computers connect with an FTP client; passive mode supported. Not encrypted: use on a trusted network.
- Tools → Google Drive: sign in through the system browser (loopback redirect, no Google Play services), then browse, search, open with, download (files and folders), upload, edit text files, rename, create folders and move to trash. You need your own OAuth client of type "Desktop app" (steps are shown in the app). The manifest now has a vaultx://drive link so the sign-in page can send you back to the app, and MainActivity is singleTask.

## v0.1.5 changes
- Share tab: hero card with live numbers (links, online, traffic) and buttons New link, Tunnel console, FTP server and a how-it-works shortcut; nicer empty state.
- Tunnel console: now shows status (tunnel program, active links, public URL) and the log. The share-files option is gone from it; the old controls are behind "Diagnostic tools".
- Cloud tab: Google Drive and FTP server buttons under the upload destination (they are also in Tools).

## v0.1.6 changes (share links)
- The embedded server no longer closes a connection after 45 s without traffic (Ktor CIO default); slow downloads used to be cut and showed "paused".
- cloudflared is supervised: if it exits after it was working, it is restarted with back-off and the new address is shown (and logged as TUNNEL_RESTARTED). Link status shows "tunnel reconnecting…" while cloudflared retries.
- Link status now says which tunnel is used: "active · Cloudflare" or "active · SSH tunnel (slower)".
- Settings → Share / Cloudflare: tunnel protocol http2 (default), quic or auto.

## v0.1.7 changes
- Images / Videos / Audio libraries: opening an item uses the whole library list as the swipe queue, so swiping continues into the next folder's items (gallery style). Browsing inside Files still uses the files of that folder.
- Google Drive: several Google accounts (account menu in the top bar: switch, add another, sign out), storage used / free (shared with Gmail and Photos), Trash view with Restore, Delete forever and Empty trash. Accounts from earlier versions are kept.

## v0.1.8 changes
- Big files: a file larger than one Telegram message can carry (50 MB Bot API, ~2 GB TDLib / own Bot API server) is uploaded in parts (name.part001of012). The number of finished parts is stored (database v3), so a stopped upload continues with the next part. Settings → Big files sets the part size (auto, 100mb, 500mb, 1gb, custom).
- Restore: runs as a foreground service (works with the app closed), 4 files at a time, joins the parts of big files, skips files that are already restored. Progress, speed, time left and Cancel in the notification panel and at the top of Cloud. Backups and uploads already showed the same in notification + Cloud.
- Backup safety: Cloud → DB → "Restore from pinned Telegram backup" brings the upload list back after a reinstall; files deleted through the FTP server go to the Vault X recycle bin.
- Custom domain: Settings → Custom domain (Cloudflare). Needs a Cloudflare tunnel token, a wildcard DNS record (CNAME * → <tunnel id>.cfargotunnel.com) and an API token with Account · Cloudflare Tunnel · Edit. Each link then gets https://random.yourdomain.com (ingress is pushed through the API, one cloudflared process serves all links). New link → Link type: My domain / Free temporary / Local only.
