package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.data.files.PrivilegedAccess
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** What each button of [SelectionActionBar] does. Every screen that can select files passes the same set. */
internal class SelectionCallbacks(
    val onCopy: () -> Unit,
    val onCut: () -> Unit,
    val onDelete: () -> Unit,
    val onShareLink: () -> Unit,
    val onUpload: () -> Unit,
    val onCompress: () -> Unit,
    val onRename: (File) -> Unit,
    val onInfo: (File) -> Unit,
    val onFavorite: (File) -> Unit,
    val onExtractHere: (File) -> Unit,
    val onExtractTo: (File) -> Unit,
    val onSendVia: () -> Unit,
    val onSelectAll: () -> Unit,
    /** Only set while the clipboard holds items and every selected entry is a folder: pastes into all of them. */
    val onPaste: (() -> Unit)? = null
)

/**
 * The floating action bar shown while files or folders are selected: copy, cut, delete, share link, upload and a
 * "more" menu. Files and Library use this one component, so both always offer the same menu.
 */
@Composable
internal fun SelectionActionBar(sel: List<File>, cb: SelectionCallbacks, modifier: Modifier = Modifier) {
    val single = sel.singleOrNull()
    var more by remember { mutableStateOf(false) }
    Surface(modifier, shape = RoundedCornerShape(28.dp), tonalElevation = 6.dp, shadowElevation = 8.dp) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            cb.onPaste?.let { paste -> IconButton(paste) { Icon(Icons.Rounded.ContentPaste, "Paste into selected folders") } }
            IconButton(cb.onCopy) { Icon(Icons.Rounded.ContentCopy, "Copy") }
            IconButton(cb.onCut) { Icon(Icons.Rounded.ContentCut, "Cut") }
            IconButton(cb.onDelete) { Icon(Icons.Rounded.Delete, "Delete") }
            IconButton(cb.onShareLink) { Icon(Icons.Rounded.Share, "Share link") }
            IconButton(cb.onUpload) { Icon(Icons.Rounded.CloudUpload, "Upload to Telegram") }
            Box {
                IconButton({ more = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem(text = { Text("Select all") }, onClick = { more = false; cb.onSelectAll() })
                    DropdownMenuItem(text = { Text("Send via other apps…") }, onClick = { more = false; cb.onSendVia() })
                    DropdownMenuItem(text = { Text("Compress…") }, onClick = { more = false; cb.onCompress() })
                    if (single != null) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { more = false; cb.onRename(single) })
                        DropdownMenuItem(text = { Text("Properties") }, onClick = { more = false; cb.onInfo(single) })
                        DropdownMenuItem(text = { Text("Favorite / unfavorite") }, onClick = { more = false; cb.onFavorite(single) })
                        if (FileOps.isArchive(single)) DropdownMenuItem(text = { Text("Extract here") }, onClick = { more = false; cb.onExtractHere(single) })
                        if (FileOps.isArchive(single)) DropdownMenuItem(text = { Text("Extract to…") }, onClick = { more = false; cb.onExtractTo(single) })
                    }
                }
            }
        }
    }
}

/** Sends the selected files to another app (WhatsApp, Gmail, Bluetooth ...) through the system share sheet. */
internal fun sendViaOtherApps(ctx: Context, files: List<File>) {
    val fs = files.filter { it.isFile && !PrivilegedAccess.shouldUse(it) }
    if (fs.isEmpty()) {
        Toast.makeText(ctx, "Only normal files can be sent. Compress folders first.", Toast.LENGTH_LONG).show()
        return
    }
    val uris = ArrayList(fs.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", it) })
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]).setType(FileOps.mime(fs[0]))
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).setType("*/*")
    }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(Intent.createChooser(intent, "Send via").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, "No app can receive these files", Toast.LENGTH_SHORT).show() }
}

/** Tells MediaStore about new files so Library lists (which read MediaStore) show them. Waits at most 4 seconds. */
internal suspend fun scanMedia(ctx: Context, paths: List<String>) {
    if (paths.isEmpty()) return
    withTimeoutOrNull(4000) {
        suspendCancellableCoroutine<Unit> { c ->
            var left = paths.size
            MediaScannerConnection.scanFile(ctx, paths.toTypedArray(), null) { _, _ ->
                left--
                if (left <= 0 && c.isActive) c.resume(Unit)
            }
        }
    }
}

/**
 * Asked on every delete. "Delete permanently" is a tick box that starts empty each time: left empty the items go to
 * the recycle bin, ticked they are removed for good. [forcePermanent] (Android/data via Root/Shizuku) cannot use the bin.
 */
@Composable
internal fun DeleteDialog(count: Int, forcePermanent: Boolean, onDismiss: () -> Unit, onConfirm: (permanent: Boolean) -> Unit) {
    var permanent by remember { mutableStateOf(forcePermanent) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Delete 1 item?" else "Delete $count items?") },
        text = {
            Column {
                Text(if (permanent) "They will be deleted for good. They cannot be restored." else "They will be moved to the recycle bin.")
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp).clickable(enabled = !forcePermanent) { permanent = !permanent },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(permanent, { if (!forcePermanent) permanent = it }, enabled = !forcePermanent)
                    Spacer(Modifier.width(4.dp))
                    Text(if (forcePermanent) "Delete permanently (required here)" else "Delete permanently")
                }
            }
        },
        confirmButton = { TextButton({ onConfirm(permanent) }) { Text("Delete") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}
