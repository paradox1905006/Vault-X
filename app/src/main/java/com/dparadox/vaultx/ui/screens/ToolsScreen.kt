package com.dparadox.vaultx.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.ui.components.*
import com.dparadox.vaultx.ui.theme.VxSpace
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
/** Tools tab: groups existing utilities (analyzer, vault, app lock, theme, media, recycle bin, console, help). */
@Composable
fun ToolsScreen(nav: NavController, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { (ctx.applicationContext as VaultXApp).sl.settings }
    val scope = rememberCoroutineScope()
    val lock by s.appLock.collectAsState(false)
    val theme by s.theme.collectAsState("system")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VxHeader("Tools", "Analyze, protect and personalize")
        Column(Modifier.padding(horizontal = VxSpace.screen)) {
            VxSectionLabel("Storage")
            VxCard(padding = VxSpace.xs) {
                VxListRow(Icons.Rounded.DonutLarge, "Storage analyzer", "Find what's taking up space", onClick = { nav.navigate("analyzer") })
                VxListRow(Icons.Rounded.DeleteOutline, "Recycle bin", "Restore or permanently delete", onClick = { nav.navigate("trash") })
                VxListRow(Icons.Rounded.PermMedia, "Media library", "Videos, music and photos", onClick = { nav.navigate("media") })
            }
            VxSectionLabel("Cloud & network")
            VxCard(padding = VxSpace.xs) {
                VxListRow(Icons.Rounded.CloudQueue, "Google Drive", "Browse, edit, download and upload", onClick = { nav.navigate("drive") })
                VxListRow(Icons.Rounded.Dns, "FTP server", "Let other apps and computers reach your files", onClick = { nav.navigate("ftp") })
            }
            VxSectionLabel("Security")
            VxCard(padding = VxSpace.xs) {
                VxListRow(Icons.Rounded.Lock, "Encrypted vault", "AES-encrypted private files", onClick = { nav.navigate("vault") })
                VxListRow(Icons.Rounded.Fingerprint, "App lock", if (lock) "On · biometric or device PIN" else "Off",
                    onClick = { scope.launch { s.setAppLock(!lock) } },
                    trailing = { Switch(lock, { v -> scope.launch { s.setAppLock(v) } }) })
            }
            VxSectionLabel("Appearance")
            VxCard {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(VxSpace.sm))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val opts = listOf("system" to "System", "light" to "Light", "dark" to "Dark", "amoled" to "AMOLED")
                    opts.forEachIndexed { i, (k, l) ->
                        SegmentedButton(theme == k, { scope.launch { s.setTheme(k) } }, SegmentedButtonDefaults.itemShape(i, opts.size)) { Text(l, maxLines = 1) }
                    }
                }
            }
            VxSectionLabel("More")
            VxCard(padding = VxSpace.xs) {
                VxListRow(Icons.Rounded.Terminal, "Share console", "Live server logs", onClick = { nav.navigate("console") })
                VxListRow(Icons.AutoMirrored.Rounded.HelpOutline, "Help & guides", "Set up Telegram and sharing", onClick = { nav.navigate("help") })
                VxListRow(Icons.Rounded.Tune, "All settings", null, onClick = onOpenSettings)
            }
            Spacer(Modifier.height(VxSpace.xxxl))
        }
    }
}
