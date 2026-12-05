@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.navigation.NavController

private val sections: List<Pair<String, String>> = listOf(
    "Getting started" to """
• On first launch allow "All files access" (a file manager needs it) and notifications.
• Bottom tabs: Files, Cloud (Telegram), Share, Tools (analyzer, recycle bin, media library, vault, app lock, theme) and Settings.
• Optional: Settings → Security → App lock asks for fingerprint / PIN / pattern every time you open the app.
""",
    "Files" to """
• The home screen shows storage, quick access (Images, Videos, Audio), categories (APK, Documents and your own shortcuts via Add), favorites and recent files.
• Tap a folder to open it, long-press an item to select. Select several items to Copy, Cut, Delete, Share link, Upload to Telegram, Compress or use More (Rename, Properties, Favorite, Extract).
• Top bar: search, list/grid view, sort and show hidden files. Use + to create a folder or file, and Paste to place copied items.
• Thumbnails: photos and videos show a preview, APK files show the app icon, music shows its cover, PDF shows page 1.
• Delete moves items to the Recycle bin (Settings sets auto-clean). Restore or delete forever from the bin.
• Archives: Compress creates ZIP, 7Z or TAR.GZ. Tap an archive → Extract here (ZIP, 7Z, TAR, TAR.GZ, GZ). RAR is not supported.
""",
    "Photos, videos, music, PDF, text" to """
• Images: swipe left/right for the next image in the folder, pinch or double-tap to zoom, tap to hide the bars.
• Videos: previous / next play the other videos in the same folder; the gear menu has speed and subtitles. Playback resumes where you stopped.
• Music: opens a player with cover art; a mini bar above the tabs keeps control while you browse, and music continues in the background (stop it from the bar or the notification).
• PDF: scroll, night mode, go to page. Text/code: edit, find & replace, save.
""",
    "Telegram cloud" to """
1. Settings → Telegram → choose a mode.
   – Bot API: needs a bot token from @BotFather. Limits: 50 MB upload, 20 MB download per file.
   – TDLib: uses your own account, files up to 2 GB. Get an API ID and API hash once from my.telegram.org → API development tools, type them in, tap "Save & start login", then enter your phone number, the code and (if set) your 2-step password.
2. Choose the destination with "Choose / create" (Settings or the Cloud tab). The list shows channels and groups you own or administer; search them, or create a new channel/group right there (TDLib). With Bot API, add the bot as admin to a channel/group, post a message there, then tap Refresh.
3. In Files, select items → cloud-upload icon. Folders keep their structure. Watch progress in Cloud → Queue (pause, resume, retry, priority).
4. Cloud → Files lists everything uploaded; download one file or "Restore all" into Download/VaultX_Restore.
• Files uploaded in one mode can only be downloaded in the same mode.
""",
    "Auto backup" to """
• Settings → Auto backup: turn it on, pick the interval (daily / weekly / monthly), Wi-Fi only, charging only, and add folders (for example /storage/emulated/0/DCIM).
• Only new or changed files are uploaded. "Backup now" in Cloud → Backup starts it immediately.
""",
    "Share files (public link)" to """
1. Share tab → New link (or select files in Files and tap the share icon).
2. Turn "Public tunnel" on for a link that works from anywhere, or off for your Wi-Fi only.
3. Optional protection: password only, or username + password. Visitors see a sign-in page. Three wrong tries disable the link.
4. Choose the expiry (10 minutes to 4 hours, or custom), then pick files and folders inside Vault X. Tap a folder to open it, use the checkbox to select. The selected names are shown, selected rows are highlighted.
5. Tap Create. The card shows the local and public URL, time left, traffic, who is online, pause/resume, logs (export to a file) and delete.
• Tunnel: cloudflared is tried first; if the phone cannot resolve DNS, the app automatically uses an SSH tunnel (localhost.run, then serveo.net). Free serveo links show a browser warning page first (tap Continue).
• Keep links alive in the background: allow unrestricted battery use when the Share tab asks. On Realme / Oppo / Xiaomi also enable Auto-start and Background activity in App settings. Links reconnect automatically after a network drop (the URL may change).
• Tunnel console (Share tab): a mini terminal for testing. Choose files with "Share files…" and the button shows their names; "Go live with selection" creates a real link.
""",
    "Tools" to """
• Cache cleaner (Tools): with Root or Shizuku on, it shows the total cache of all apps, cleans them in the background and lists how much each app had and how much was freed.
• Storage analyzer: largest files and folders, duplicates, empty folders, junk. Delete moves to the bin.
• Secret vault: import files, they are encrypted (AES-256-GCM) in the app's private storage. Open or export them later. Delete the originals yourself.
• Themes: Material You, light, dark, AMOLED.
""",
    "Troubleshooting" to """
• Screens reset after returning from the background: update to the latest build; the app now restores your tab and folder.
• Share link works on Wi-Fi but not publicly: look at the status on the link card, or run SSH live in the Tunnel console and copy the log.
• TDLib says "not logged in": Settings → Telegram → TDLib → finish the login steps.
• Upload fails with a size error: Bot API limit is 50 MB. Use TDLib mode.
""",
    "About" to """
Developer: D.Paradox
Official Telegram channel: t.me/paradoxical_store
Developer Telegram: t.me/Parad0x1905006
"""
)

@Composable
fun HelpScreen(nav: NavController) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("How to use Vault X") },
            navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.Rounded.ArrowBack, "Back") } })
        LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(sections) { (title, body) ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(body.trim(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
