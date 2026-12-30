package com.tdn.timeline

import com.tdn.timeline.validation.Problem
import com.tdn.timeline.validation.ProjectValidator
import com.tdn.timeline.validation.Severity
import java.io.File

/**
 * Validates timelines and history files without generating anything.
 * Every history file that no timeline in the root refers to is checked afterwards and reported separately.
 */
internal class TimelineChecker(private val root: File) {
    private val historyFolder = File(root, TimelineCommand.HISTORY_FOLDER)

    fun check(projects: List<String>, allProjects: List<String>): Int {
        println("Checking projects $projects")
        val used = LinkedHashSet<String>()
        val summaries = ArrayList<String>()
        var failed = 0
        var errorCount = 0
        var warningCount = 0

        for (project in projects) {
            val projectFolder = File(root, project)
            val problems = ArrayList<Problem>()
            val dataFiles = TimelineCommand.dataFiles(projectFolder)
            if (!projectFolder.isDirectory) {
                problems.add(Problem(Severity.ERROR, project, "", null, "unknown project $project: $projectFolder is not a folder"))
            } else if (dataFiles.isEmpty()) {
                problems.add(Problem(Severity.ERROR, project, "", null, "project $project: no .json timeline file in $projectFolder"))
            } else {
                for (dataFile in dataFiles) {
                    try {
                        val result = validator(projectFolder, dataFile).validate()
                        used.addAll(result.historyResources)
                        problems.addAll(result.problems)
                    } catch (e: Exception) {
                        problems.add(Problem(Severity.ERROR, dataFile.name, "", null, "the timeline could not be checked: " + describe(e)))
                    }
                }
            }
            printProblems(problems)
            val errors = problems.count { it.severity == Severity.ERROR }
            val warnings = problems.size - errors
            errorCount += errors
            warningCount += warnings
            if (errors > 0) failed++
            val status = if (errors > 0) "FAILED" else "OK"
            val summary = "$project: $status, " + TimelineCommand.count(dataFiles.size, "timeline") + ", " +
                TimelineCommand.count(errors, "error") + ", " + TimelineCommand.count(warnings, "warning")
            println(summary)
            summaries.add(summary)
        }

        // A history file used by a timeline that was not selected is still in use.
        for (project in allProjects.filter { it !in projects }) {
            val projectFolder = File(root, project)
            for (dataFile in TimelineCommand.dataFiles(projectFolder)) {
                try {
                    used.addAll(validator(projectFolder, dataFile).validate().historyResources)
                } catch (_: Exception) {
                    // The selected projects are what this run reports; the other project reports its own errors when checked.
                }
            }
        }

        println()
        println("Unused history files:")
        val unused = TimelineCommand.dataFiles(historyFolder)
            .map { it.name.removeSuffix(".json") }
            .filter { it !in used }
        var unusedFailed = 0
        if (unused.isEmpty()) println("  none")
        for (name in unused) {
            val problems = try {
                validator(historyFolder, File(historyFolder, "$name.json")).validateHistoryFile(name)
            } catch (e: Exception) {
                listOf(Problem(Severity.ERROR, "history/$name.json", "", null, "the history file could not be checked: " + describe(e)))
            }
            printProblems(problems)
            val errors = problems.count { it.severity == Severity.ERROR }
            if (errors > 0) unusedFailed++
            errorCount += errors
            warningCount += problems.size - errors
            val status = if (errors > 0) "FAILED" else "OK"
            println("  history/$name.json: $status, " + TimelineCommand.count(errors, "error") + ", " +
                TimelineCommand.count(problems.size - errors, "warning"))
        }

        println()
        println("Summary:")
        for (line in summaries) println("  $line")
        println(TimelineCommand.count(projects.size - failed, "project") + " OK, " +
            TimelineCommand.count(failed, "project") + " failed, " +
            TimelineCommand.count(unused.size, "unused history file") + " ($unusedFailed failed), " +
            TimelineCommand.count(errorCount, "error") + ", " + TimelineCommand.count(warningCount, "warning"))
        println("Check only: no files were written.")
        return if (failed > 0 || unusedFailed > 0) TimelineCommand.EXIT_FAILED else TimelineCommand.EXIT_OK
    }

    private fun validator(folder: File, input: File) = ProjectValidator(folder, input, historyFolder = historyFolder)

    private fun printProblems(problems: List<Problem>) {
        for (problem in problems) {
            if (problem.severity == Severity.ERROR) System.err.println(problem.format()) else println(problem.format())
        }
    }

    private fun describe(e: Exception): String = e.message ?: e.javaClass.simpleName
}
