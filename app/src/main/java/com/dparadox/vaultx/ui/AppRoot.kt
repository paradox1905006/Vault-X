package com.dparadox.vaultx.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.files.FileKind
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.ui.components.LiquidGlassBackground
import com.dparadox.vaultx.ui.screens.*
import com.dparadox.vaultx.ui.theme.LocalLiquidGlass
import androidx.compose.ui.graphics.Color
import java.io.File

/** UI state that survives process death (Android may kill the app while it is in the background). */
class MainViewModel(private val state: SavedStateHandle) : ViewModel() {
    private val _tab = mutableIntStateOf(state.get<Int>("tab") ?: 0)
    private val _media = mutableIntStateOf(state.get<Int>("mediaTab") ?: 0)
    private val _draft = mutableStateOf<List<String>?>(state.get<ArrayList<String>>("draft"))

    var tab: Int
        get() = _tab.intValue
        set(v) { _tab.intValue = v; state["tab"] = v }
    var mediaTab: Int
        get() = _media.intValue
        set(v) { _media.intValue = v; state["mediaTab"] = v }
    var shareDraft: List<String>?
        get() = _draft.value
        set(v) { _draft.value = v; state["draft"] = v?.let { ArrayList(it) } }
}

object Nav {
    private const val F = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    fun enc(s: String): String = Base64.encodeToString(s.toByteArray(), F)
    fun dec(s: String?): String = String(Base64.decode(s.orEmpty(), F))
}

fun externalOpen(ctx: Context, f: File) {
    try {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, FileOps.mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(ctx, "No app can open this file", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(ctx, e.message ?: "Cannot open", Toast.LENGTH_SHORT).show()
    }
}

/** Always shows the system "Open with" list (every browser for .html, every player for .mkv / .mp4, ...). */
fun openWithChooser(ctx: Context, f: File) {
    try {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, FileOps.mime(f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(view, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(ctx, "No app can open this file", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(ctx, e.message ?: "Cannot open", Toast.LENGTH_SHORT).show()
    }
}

fun openFile(ctx: Context, nav: NavController, f: File) {
    if (f.extension.equals("zip", true)) { nav.navigate("zip/${Nav.enc(f.path)}"); return }
    if (FileOps.kind(f) == FileKind.AUDIO) {
        val sl = (ctx.applicationContext as VaultXApp).sl
        val list = FileOps.siblings(f, FileKind.AUDIO)
        sl.music.play(list, list.indexOfFirst { it.path == f.path }.coerceAtLeast(0))
        nav.navigate("music")
        return
    }
    val route = when (FileOps.kind(f)) {
        FileKind.IMAGE -> "image"; FileKind.VIDEO -> "player"
        FileKind.PDF -> "pdf"; FileKind.TEXT -> "editor"; else -> null
    }
    if (route != null) nav.navigate("$route/${Nav.enc(f.path)}") else externalOpen(ctx, f)
}

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val main: MainViewModel = viewModel()
    val arg = listOf(navArgument("p") { type = NavType.StringType })
    NavHost(nav, "main") {
        composable("main") { MainScaffold(nav, main) }
        composable("image/{p}", arg) { ImageScreen(Nav.dec(it.arguments?.getString("p")), nav) }
        composable("player/{p}", arg) { PlayerScreen(Nav.dec(it.arguments?.getString("p")), nav) }
        composable("pdf/{p}", arg) { PdfScreen(Nav.dec(it.arguments?.getString("p")), nav) }
        composable("editor/{p}", arg) { EditorScreen(Nav.dec(it.arguments?.getString("p")), nav) }
        composable("trash") { TrashScreen(nav) }
        composable("vault") { VaultScreen(nav) }
        composable("analyzer") { AnalyzerScreen(nav) }
        composable("console") { ConsoleScreen(nav, main) }
        composable("music") { MusicScreen(nav) }
        composable("help") { HelpScreen(nav) }
        composable("privacy") { PrivacyScreen(nav) }
        composable("ftp") { FtpScreen(nav) }
        composable("drive") { DriveScreen(nav) }
        composable("newlink") { NewLinkScreen(nav, main) }
        composable("media") { MediaScreen(nav, main) }
        composable("zip/{p}", arg) { ZipBrowserScreen(Nav.dec(it.arguments?.getString("p")), nav) }
        composable("library/{p}", arg) { LibraryScreen(Nav.dec(it.arguments?.getString("p")), nav) }
    }
}

@Composable
fun MainScaffold(nav: NavController, main: MainViewModel) {
    val items = listOf(
        "Files" to Icons.Rounded.Folder, "Cloud" to Icons.Rounded.Cloud, "Share" to Icons.Rounded.Share,
        "Tools" to Icons.Rounded.Handyman, "Settings" to Icons.Rounded.Settings
    )
    // A restored / out-of-range value must never reach the `when` below.
    val tab = main.tab.coerceIn(0, items.lastIndex)
    val liquidGlass = LocalLiquidGlass.current
    LiquidGlassBackground {
    Scaffold(
        containerColor = if (liquidGlass) Color.Transparent else MaterialTheme.colorScheme.background,
        bottomBar = {
        Column {
        MiniPlayer(nav)
        NavigationBar(
            containerColor = if (liquidGlass) MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.76f) else MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
        ) {
            items.forEachIndexed { i, (label, icon) ->
                NavigationBarItem(selected = tab == i, onClick = { if (main.tab != i) main.tab = i },
                    icon = { Icon(icon, contentDescription = null) }, label = { Text(label, maxLines = 1) }, alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                        indicatorColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant))
            }
        }
        }
    }) { pad ->
        androidx.compose.foundation.layout.Box(Modifier.padding(pad)) {
            when (tab) {
                0 -> FilesScreen(nav, main)
                1 -> CloudScreen(main, nav)
                2 -> ShareScreen(main, nav)
                3 -> ToolsScreen(nav) { main.tab = 4 }
                else -> SettingsScreen(nav)
            }
        }
    }
    }
}
