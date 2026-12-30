package com.tdn.timeline

import java.io.File
import kotlin.system.exitProcess

/**
 * Command-line entry point: timeline.sh [--check] <project root> [project ...].
 *
 * Without project names, every folder in the project root is generated, except the
 * shared history folder. Exit codes: 0 when every project succeeded, 1 when any
 * project failed, 2 for wrong usage or a bad root path.
 * With --check first, the projects are only validated and no files are written.
 */
object TimelineCommand {

    const val EXIT_OK = 0
    const val EXIT_FAILED = 1
    const val EXIT_USAGE = 2

    const val HISTORY_FOLDER = "history"
    private const val CHECK_OPTION = "--check"

    @JvmStatic
    fun main(args: Array<String>) {
        exitProcess(run(args))
    }

    /** Runs the command and returns the exit code, without ending the JVM. */
    fun run(args: Array<String>): Int {
        val checkOnly = args.isNotEmpty() && args[0] == CHECK_OPTION
        val remaining = if (checkOnly) args.copyOfRange(1, args.size) else args
        if (remaining.isEmpty() || remaining.any { it.startsWith("--") }) {
            System.err.println("Usage: bin/timeline.sh [--check] /path/to/root/ [project ...]")
            System.err.println("  Runs: java -jar ./target/timeline-0.0.1-SNAPSHOT.jar [--check] /path/to/root/ [project ...]")
            System.err.println("  --check validates the timelines and history files without writing any files.")
            return EXIT_USAGE
        }
        val rootPath = remaining[0]
        val root = File(rootPath)
        if (!root.exists()) {
            System.err.println("Root path does not exist $rootPath")
            return EXIT_USAGE
        }
        if (!root.isDirectory) {
            System.err.println("Root path is not a directory $rootPath")
            return EXIT_USAGE
        }
        val allProjects = (root.listFiles() ?: emptyArray())
            .filter { it.isDirectory && it.name != HISTORY_FOLDER }
            .map { it.name }
            .sorted()
        val projects = if (remaining.size > 1) remaining.copyOfRange(1, remaining.size).toList() else allProjects
        if (checkOnly) return TimelineChecker(root).check(projects, allProjects)
        println("Found projects $projects")

        var succeeded = 0
        var failed = 0
        var errorCount = 0
        var warningCount = 0
        val summaries = ArrayList<String>()
        for (project in projects) {
            println("Found project folder $project")
            val projectFolder = File(root, project)
            if (!projectFolder.isDirectory) {
                System.err.println("ERROR unknown project $project: $projectFolder is not a folder")
                failed++
                summaries.add("$project: FAILED, unknown project")
                continue
            }
            val dataFiles = dataFiles(projectFolder)
            println("Found dataFiles " + dataFiles.map { it.absolutePath })
            if (dataFiles.isEmpty()) {
                System.err.println("ERROR project $project: no .json timeline file in $projectFolder")
                failed++
                summaries.add("$project: FAILED, no timeline file")
                continue
            }
            for (dataFile in dataFiles) {
                val result = TimelineBuilder(projectFolder, dataFile, File(root, HISTORY_FOLDER)).generateTimeline()
                errorCount += result.errors.size + if (result.failure != null) 1 else 0
                warningCount += result.warnings.size
                if (result.succeeded) succeeded++ else failed++
                val status = if (result.succeeded) "OK" else "FAILED"
                summaries.add("$project/" + dataFile.name + ": $status, " + count(result.errors.size, "error") + ", " + count(result.warnings.size, "warning"))
            }
        }
        println()
        println("Summary:")
        for (line in summaries) println("  $line")
        println("$succeeded succeeded, $failed failed, " + count(errorCount, "error") + ", " + count(warningCount, "warning"))
        return if (failed > 0) EXIT_FAILED else EXIT_OK
    }

    internal fun dataFiles(folder: File): List<File> =
        (folder.listFiles { _, name -> name.endsWith(".json") } ?: emptyArray()).sortedBy { it.name }

    internal fun count(n: Int, word: String): String = n.toString() + " " + word + if (n == 1) "" else "s"
}
