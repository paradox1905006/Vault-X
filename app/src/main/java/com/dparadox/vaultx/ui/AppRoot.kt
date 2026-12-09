package com.dparadox.vaultx.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.dparadox.vaultx.ui.screens.*
import com.dparadox.vaultx.ui.theme.*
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
    /** Set by a screen (Files while items are selected) to hide the floating bottom bar completely. */
    var forceHideNav by mutableStateOf(false)
    /** True while the floating bottom bar is on screen (screens use it to keep buttons clear of the bar). */
    var navShown by mutableStateOf(true)
    /** Bar hidden because the list was scrolled down; screens call showNav() when their content changes (new folder, ...). */
    var navScrolledAway by mutableStateOf(false)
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

/**
 * @param queue the whole list the file was picked from (library "All" / folder view). Images, videos and music then
 * continue through all of it; without it only the files of the same folder are used.
 */
fun openFile(ctx: Context, nav: NavController, f: File, queue: List<File>? = null) {
    val kind = FileOps.kind(f)
    ViewerQueue.files = if (queue != null && kind in setOf(FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO)) queue.filter { FileOps.kind(it) == kind } else emptyList()
    if (f.extension.equals("zip", true)) { nav.navigate("zip/${Nav.enc(f.path)}"); return }
    // HTML: always show the system "Open with" pop-up (browser, HTML viewer, text editor ...)
    if (f.extension.lowercase() in setOf("html", "htm", "xhtml")) { openWithChooser(ctx, f); return }
    if (FileOps.kind(f) == FileKind.AUDIO) {
        val sl = (ctx.applicationContext as VaultXApp).sl
        val list = ViewerQueue.listFor(f.path) ?: FileOps.siblings(f, FileKind.AUDIO)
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
    // imePadding: the screen shrinks above the keyboard, so text and fields are never hidden behind it
    NavHost(nav, "main", modifier = Modifier.imePadding()) {
        composable("main") { MainScaffold(nav, main) }
        composable("settings") { SettingsScreen(nav) }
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
        composable("library/{p}", arg) { LibraryScreen(Nav.dec(it.arguments?.getString("p")), nav, main) }
        composable("history") { UploadHistoryScreen(nav) }
        composable("stream") { StreamScreen(nav) }
        composable("cloudmedia") { CloudMediaScreen(nav) }
        composable("cache") { CacheCleanerScreen(nav) }
    }
}

private data class NavTab(val label: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector)

@Composable
fun MainScaffold(nav: NavController, main: MainViewModel) {
    val tabs = listOf(
        NavTab("Files", Icons.Rounded.Folder, Icons.Outlined.Folder),
        NavTab("Cloud", Icons.Rounded.Cloud, Icons.Outlined.Cloud),
        NavTab("Share", Icons.Rounded.Share, Icons.Outlined.Share),
        NavTab("Tools", Icons.Rounded.Handyman, Icons.Outlined.Handyman)
    )
    val tab = main.tab.coerceIn(0, tabs.lastIndex)

    AutoUpdateCheck()

    // Back on the home screen never closes the app straight away: buzz + ask first (no accidental close).
    // Declared before the tab screens so their own BackHandlers (folder up, clear selection) take priority.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var confirmExit by remember { mutableStateOf(false) }
    BackHandler(enabled = !confirmExit) { Feedback.exit(ctx); confirmExit = true }
    if (confirmExit) AlertDialog(
        onDismissRequest = { confirmExit = false },
        title = { Text("Exit Vault X?") },
        text = { Text("Do you really want to exit?") },
        confirmButton = { TextButton({ confirmExit = false; Feedback.exit(ctx); ctx.findActivity()?.finish() }) { Text("Yes") } },
        dismissButton = { TextButton({ confirmExit = false }) { Text("Cancel") } }
    )

    // Scrolling content down hides the floating bar, scrolling back up (or reaching the top) shows it again.
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -6f) main.navScrolledAway = true
                else if (available.y > 6f) main.navScrolledAway = false
                return Offset.Zero
            }
        }
    }
    // a different tab always starts with the bar visible
    LaunchedEffect(tab) { main.navScrolledAway = false }
    val keyboardUp = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val barVisible = !main.navScrolledAway && !main.forceHideNav && !keyboardUp
    SideEffect { main.navShown = barVisible }

    Box(Modifier.fillMaxSize()) {
        // Active screen fills behind the floating bottom bar
        Box(Modifier.fillMaxSize().nestedScroll(connection)) {
            when (tab) {
                0 -> FilesScreen(nav, main)
                1 -> CloudScreen(main, nav)
                2 -> ShareScreen(main, nav)
                else -> ToolsScreen(nav) { nav.navigate("settings") }
            }
        }

        // Floating MiniPlayer + Floating Liquid Glass Bottom Nav
        AnimatedVisibility(
            visible = barVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = VxSpace.lg, vertical = VxSpace.md),
                verticalArrangement = Arrangement.spacedBy(VxSpace.sm)
            ) {
                MiniPlayer(nav)
                VxFloatingBottomBar(
                    tabs = tabs,
                    selectedIndex = tab,
                    onSelect = { i -> if (main.tab != i) main.tab = i }
                )
            }
        }
    }
}

@Composable
private fun VxFloatingBottomBar(
    tabs: List<NavTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val barShape = RoundedCornerShape(VxRadius.Hero)
    val pillShape = RoundedCornerShape(VxRadius.Tile)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .shadow(16.dp, barShape, ambientColor = Color(0x301B2A5C), spotColor = Color(0x301B2A5C))
            .liquidGlassSurface(shape = barShape, elevated = true)
            .padding(VxSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VxSpace.xs)
    ) {
        tabs.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(if (selected) 1.9f else 1f)
                    .fillMaxHeight()
                    .animateContentSize(spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium))
                    .clip(pillShape)
                    .then(
                        if (selected) Modifier.background(Brush.linearGradient(listOf(VxColor.PrimaryGlow, VxColor.Primary)))
                        else Modifier
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = VxSpace.sm)
                ) {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = item.label,
                        tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    if (selected) {
                        Spacer(Modifier.width(VxSpace.sm))
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.ExtraBold),
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
