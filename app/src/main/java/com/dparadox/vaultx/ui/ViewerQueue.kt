package com.dparadox.vaultx.ui

import java.io.File

/**
 * The list the next viewer opens with. The Images / Videos / Audio libraries put their whole list here, so swiping
 * in the viewer goes on through every folder (like a gallery) instead of stopping at the end of one folder.
 */
object ViewerQueue {
    @Volatile var files: List<File> = emptyList()

    /** The queue if it contains [path], otherwise null (the viewer then uses the files of the same folder). */
    fun listFor(path: String): List<File>? = files.takeIf { l -> l.any { it.path == path } }
}
