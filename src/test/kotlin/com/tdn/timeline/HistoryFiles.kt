package com.tdn.timeline

import java.io.File

/** Copies the project's history files into a temporary timeline root, as they sit beside the real projects. */
internal fun copyHistoryTo(root: File) {
    val target = File(root, "history")
    target.mkdirs()
    for (source in listOf(File("src/main/resources/history"), File("src/test/resources/history"))) {
        for (file in source.listFiles()!!.filter { it.isFile }) {
            file.copyTo(File(target, file.name), overwrite = true)
        }
    }
}
