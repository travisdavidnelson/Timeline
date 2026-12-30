package com.tdn.timeline

import java.io.File

/**
 * Command-line entry point: `timeline.sh <project root> [project ...]`.
 *
 * Without project names, every folder in the project root is generated.
 */
object TimelineCommand {

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            System.err.println("Usage: java -jar ./target/timeline-0.0.1-SNAPSHOT.jar /path/to/root/ TimelineFolder*")
            return
        }
        val rootPath = args[0]
        val root = File(rootPath)
        if (!root.exists()) {
            System.err.println("Root path does not exist $rootPath")
            return
        }
        if (!root.isDirectory) {
            System.err.println("Root path is not a directory $rootPath")
            return
        }
        val projects = if (args.size > 1) {
            args.copyOfRange(1, args.size)
        } else {
            root.list { dir, name -> File(dir, name).isDirectory }!!
        }
        println("Found projects ${projects.asList()}")
        for (project in projects) {
            println("Found project folder $project")
            val projectFolder = File(root, project)
            val dataFiles = projectFolder.listFiles { _, name -> name.endsWith(".json") }!!
            println("Found dataFiles ${dataFiles.map { it.absolutePath }}")
            for (dataFile in dataFiles) {
                val timeline = TimelineBuilder(projectFolder, dataFile).generateTimeline()
                println(timeline)
            }
        }
    }
}
