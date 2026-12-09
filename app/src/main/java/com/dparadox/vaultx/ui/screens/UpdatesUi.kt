package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dparadox.vaultx.ServiceLocator
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.ReleaseInfo
import com.dparadox.vaultx.data.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal fun appVersionName(ctx: Context): String =
    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()

private fun openInBrowser(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Opens the APK of [r] in the browser (the browser downloads it), or the release page when it has no APK. */
internal fun downloadRelease(ctx: Context, r: ReleaseInfo) = openInBrowser(ctx, r.apkUrl ?: r.pageUrl)

private fun sizeText(b: Long) = if (b <= 0) "" else " · %.1f MB".format(b / 1048576.0)

/** Settings → App updates: repository link, automatic check switch, manual check and the list of newer versions. */
@Composable
internal fun ColumnScope.UpdatesControls(sl: ServiceLocator) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = remember { appVersionName(ctx) }
    val auto by sl.settings.updateAuto.collectAsState(true)
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var newer by remember { mutableStateOf<List<ReleaseInfo>?>(null) }

    Text("Installed version: $current", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Check for updates automatically", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(auto, { scope.launch { sl.settings.setUpdateAuto(it) } })
    }
    Button(
        {
            busy = true; error = null; newer = null
            scope.launch {
                UpdateChecker.fetch(sl.http)
                    .onSuccess { newer = UpdateChecker.newer(it, current); sl.settings.setUpdateLastCheck(System.currentTimeMillis()) }
                    .onFailure { error = it.message ?: "Could not reach GitHub" }
                busy = false
            }
        },
        Modifier.fillMaxWidth(), enabled = !busy
    ) {
        if (busy) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
        Text(if (busy) "Checking…" else "Check for updates")
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    newer?.let { list ->
        if (list.isEmpty()) Text("You have the latest version ($current).", style = MaterialTheme.typography.bodyMedium)
        else {
            Text("${list.size} newer version${if (list.size == 1) "" else "s"} on GitHub", style = MaterialTheme.typography.titleSmall)
            Button({ downloadRelease(ctx, list.first()) }, Modifier.fillMaxWidth()) {
                Text("Download latest (${list.first().tag})${sizeText(list.first().apkSize)}")
            }
            list.forEach { r ->
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${r.tag}  ·  ${r.date}${sizeText(r.apkSize)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton({ downloadRelease(ctx, r) }) { Text("Download") }
                    }
                    if (r.notes.isNotBlank()) Text(r.notes.take(240), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
    OutlinedButton({ openInBrowser(ctx, UpdateChecker.REPO_URL) }, Modifier.fillMaxWidth()) { Text("Open GitHub repository") }
    Text(UpdateChecker.REPO_URL.removePrefix("https://"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
    OutlinedButton({ openInBrowser(ctx, UpdateChecker.RELEASES_URL) }, Modifier.fillMaxWidth()) { Text("All releases") }
}

/**
 * Checks GitHub once when the app opens (at most every 12 hours, only when switched on in Settings) and asks
 * whether to download when a newer version exists. "Later" is remembered for that version.
 */
@Composable
internal fun AutoUpdateCheck() {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    var found by remember { mutableStateOf<List<ReleaseInfo>>(emptyList()) }
    LaunchedEffect(Unit) {
        val s = sl.settings
        if (!s.updateAuto.first()) return@LaunchedEffect
        if (System.currentTimeMillis() - s.updateLastCheck.first() < 12 * 3600_000L) return@LaunchedEffect
        UpdateChecker.fetch(sl.http).onSuccess { all ->
            s.setUpdateLastCheck(System.currentTimeMillis())
            val newer = UpdateChecker.newer(all, appVersionName(ctx))
            if (newer.isNotEmpty() && newer.first().tag != s.updateDismissed.first()) found = newer
        }
    }
    if (found.isNotEmpty()) {
        val latest = found.first()
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { found = emptyList() },
            title = { Text("Update available: ${latest.tag}") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text("You have ${appVersionName(ctx)}. ${found.size} newer version${if (found.size == 1) "" else "s"} found on GitHub:")
                    Spacer(Modifier.height(8.dp))
                    found.forEach { Text("• ${it.tag}  (${it.date})", style = MaterialTheme.typography.bodyMedium) }
                    if (latest.notes.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(latest.notes.take(500), style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton({ downloadRelease(ctx, latest); found = emptyList() }) { Text("Download") } },
            dismissButton = { TextButton({ scope.launch { sl.settings.setUpdateDismissed(latest.tag) }; found = emptyList() }) { Text("Later") } }
        )
    }
}
