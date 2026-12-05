# Vault X

**Your Files. Your Cloud. Your Control.**

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

Android file manager + Telegram cloud drive (Bot API **or TDLib**) + self-hosted sharing with Cloudflare tunnel (Kotlin, Jetpack Compose, Material 3).
Package `com.dparadox.vaultx` · minSdk 26 · compile/targetSdk 34

## Screenshots
<table>
  <tr>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="180" alt="Files"><br><sub>Files</sub></td>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="180" alt="Cloud"><br><sub>Cloud</sub></td>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="180" alt="Share"><br><sub>Share</sub></td>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="180" alt="Tools"><br><sub>Tools</sub></td>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="180" alt="Tools (scrolled)"><br><sub>Tools (scrolled)</sub></td>
  </tr>
</table>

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

## v0.1.9 changes
- Several channels at once: Settings / Cloud → Upload destination → Choose / create now has check boxes. Tick one or more channels or groups (and Saved Messages with TDLib); a new channel/group created there is ticked automatically.
- Folders per channel: Settings → Auto backup lists every ticked channel with its own folders (add several, remove any). Scheduled backup sends the files of a channel's folders to that channel only; the same folder can be added to two channels and goes to both.
- Stored in the upload database (database v5, tables backup_targets and backup_folders): the channels and folders are part of Export / Import and of the pinned Telegram backup, so "Restore from pinned Telegram backup" brings them back after a reinstall. Settings of older versions (one channel + its folders) are copied in once on first start. "Reset database" keeps the channels and folders.
- Telegram DB backup (manual and automatic) is uploaded and pinned in every ticked channel; each channel keeps only its newest pin.
- Cloud tab: with more than one channel, a chip row switches the channel whose files are listed (only the list; manual uploads go to every ticked channel). Queue rows show the target channel; Backup tab shows folders per channel.
- Manual uploads (Files → upload, image viewer) are queued once per ticked channel, so every file goes to all selected channels.
- Fixes: duplicate-key crash risk in the Backup / DB lists when the same file is backed up to two channels.

## v0.1.10 changes
- Fix: text on the AMOLED / Dark theme (Settings, Cloud, lists) was dark on dark when Liquid Glass was on; the app surface now sets the right content colour.
- Cloud: "Add more channel" button under the upload destination → channels dialog with the phone folders of every channel, add / remove channels (the earlier ones stay). Uploading from Files / Library with more than one channel asks which channels get the files (all ticked by default).
- Cloud → "Show more" (next to Refresh from channel) opens a full-screen Upload history: uploaded files of every channel, scheduled-backup uploads, waiting / failed items; search and filters by kind and channel.
- Library (Images / Videos / Audio / APK / Documents / New files / file-type shortcuts): long-press selects, tap toggles, select all, Share link, Upload to Telegram and Delete (recycle bin). Long-press on a folder in the Folders tab opens it with everything selected.
- Files: while items are selected the floating bottom bar is hidden, so the action bar no longer overlaps it. Scrolling down hides the bottom bar, scrolling up shows it again.
- Settings → System file access: Root or Shizuku. With it on, Android/data and Android/obb can be listed, opened (copied to cache first), copied, renamed and deleted (permanent) from Files; Android/data and Android/obb chips appear on the Files screen.
- HTML files always open the system "Open with" pop-up (browser, HTML viewer, text editor ...).
- Bug fixes: Root/Shizuku commands can no longer hang on a full error pipe; copying/pasting into Android/data picks a free name; the bottom bar shows again when you open another folder; deleting inside Android/data asks first (it is permanent); a symlink inside a shared folder no longer breaks the web listing; upload history respects the navigation bar.

## v0.1.11 changes
- Settings → System file access → Shizuku: Shizuku forks (apps with another package name) are now detected. Vault X looks for a running Shizuku service first, then for any app that declares the Shizuku API permission or has "shizuku" in its name. "Open Shizuku" opens the fork. Added the QUERY_ALL_PACKAGES permission so the fork is visible on Android 11+.
- Library (Images / Videos / Audio / APK / Documents / New files / shortcuts): the selection bar now has the same menu as Files: Copy, Cut, Delete, Share link, Upload and More (Select all, Send via other apps, Compress, Rename, Properties, Favorite, Extract here / Extract to). Copy and Cut ask for the target folder.
- Files and Library share one selection bar component (SelectionActions.kt), so the menus always match.
- Zip browser: Delete added for the selected items inside a zip.
- Storage analyzer: deleting an item no longer rescans the whole storage; the row just disappears.
- Default sort is now Date (newest first) for every folder and file list; folders and files are mixed in Date sort. The Library Folders tab is sorted by newest file. The sort menu shows a check mark on the active mode. Viewer swipe order follows the same date order.

## v0.1.12 changes
- Vault X can now appear in the Android file picker under "Browse files in other apps" (like Cx File Explorer or MT Manager). It is a read-only DocumentsProvider for the internal storage (Android/data and Android/obb stay hidden). Settings → "File picker for other apps" turns it on; it is off by default and Vault X is not listed while it is off.

## v0.1.13 changes
- Files: the Paste button now disappears after a successful paste (it used to stay after Copy). A small X next to it clears the clipboard without pasting.
- Files: select one or more folders while the clipboard has items, and the selection bar shows a Paste button that pastes into every selected folder at once. For Cut, the originals are moved into the last folder and copied into the others.

## v0.1.14 changes
- Cloud screen: the lists (Files, Queue, Backup, DB) now have room under the floating bottom bar, so the last row is no longer cut off. The Backup tab is one scrollable list.
- Encrypted upload (Settings → Encrypted upload). Turning it on asks for a password and creates a random 256-bit key, locked with that password in a keystore file (`vaultx-<keyid>.vxkey`, saved to Download/VaultX_Keystore; it can also be shared). From then on every uploaded file, including backups and every part of a big file, is encrypted on the phone (AES-256-GCM, 1 MiB chunks, `VxCrypt`) and uploaded as `name.ext.vxenc`. If the switch is on but no key exists, uploads fail instead of going out unencrypted.
- New phone: import the database, then Settings → Encrypted upload → Import keystore (pick the .vxkey file, enter the password). Restore (and Open with…) then decrypts `.vxenc` files automatically and saves them under their normal names. Several keystores can be imported; each file records which key it needs.
- The database backup is not encrypted (it must be importable before the keystore). File names stay visible in the channel; file content does not.

## v0.1.15 changes
- Cloud screen: quick on/off switch for Encrypted upload inside the upload destination card. Turning it on without a keystore opens Settings, where the password and key are created.

## v0.1.16 changes
- Keyboard: every screen now shrinks above the keyboard (imePadding on the NavHost), so text is never hidden behind it. The text editor also has extra room at the end, so the last lines can be scrolled above the keyboard. The floating bottom bar hides while the keyboard is open.
- Text editor: leaving with unsaved changes (back button or arrow) asks Save / Discard / Cancel.
- In-app file picker (`InAppFilePicker`) replaces the system picker, which opened other file managers. Used by: Google Drive upload, Secret vault import, keystore import (Encrypted upload), database import. It browses the internal storage newest first, with quick folders, multi-select, and Back goes up one folder.
- Database export now asks for a target folder with the in-app folder picker and saves the file there (it used the system "Save as" screen).
- Google Drive upload now uploads the picked files directly instead of copying them to the cache first.

## v0.1.17 changes
- Version bump only (no code changes since 0.1.16).

## v0.1.18 changes
- Tools → Cache cleaner (Root or Shizuku): measures the cache of every installed app and shows the total before cleaning. "Clean all caches" runs in the background (leaving the screen is fine). Afterwards it shows the total before and after, how much was cleaned, and a list with each app's cache size and the amount freed. Root empties each app's cache and code_cache (internal and external); Shizuku uses `pm trim-caches` plus the external cache folders. Vault X gives itself usage access through the privileged shell to read per-app sizes (falls back to `dumpsys diskstats`). Cleaning waits while Telegram uploads are running, and Vault X's own cache is not touched.

## v0.1.19 changes
- Built on the v0.1.16 screens (Cloud screen keeps its section cards: Uploads, Queue, Backup, DB, each opening in its own full-screen window) with every v0.1.18 feature added: Cache cleaner, in-app file picker, keyboard fix (imePadding), text editor save/discard prompt, DB export to a chosen folder, Google Drive direct upload.
- No v0.1.16 feature or screen was removed.

## License
Vault X is free software, licensed under the **GNU General Public License v3.0 or later** (GPL-3.0-or-later). See [LICENSE](LICENSE).

Copyright (C) 2026 D.Paradox

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

## Store listing (F-Droid / fastlane)
Store text, changelogs, icon and screenshots are in `fastlane/metadata/android/en-US/`:
- `title.txt`, `short_description.txt`, `full_description.txt`
- `changelogs/<versionCode>.txt` (add a new file for every release, e.g. `21.txt`)
- `images/icon.png` (512x512) and `images/phoneScreenshots/1.png … 5.png`
