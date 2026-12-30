package com.tdn.timeline.validation

import com.google.gson.JsonObject
import com.tdn.timeline.TimelineBuilder
import com.tdn.timeline.TimelineItem
import com.tdn.timeline.TimelineItemParser
import java.io.File

/** A project that passed validation, with the expanded item tree needed to draw it. */
class ValidatedProject(
    val timeline: TimelineItem,
    val cssContents: String,
    val loadedResources: Set<String> = emptySet(),
)

/** The outcome of checking one project: the problems found, and the data if there were no errors. */
class ValidationResult(
    val problems: List<Problem>,
    val project: ValidatedProject?,
    /** The timeline if the file could be read, even when it has errors. */
    val timeline: TimelineItem?,
    /** Names of the history files this project referred to, whether or not they could be read. */
    val historyResources: Set<String> = emptySet(),
) {
    val errors: List<Problem> get() = problems.filter { it.severity == Severity.ERROR }
    val warnings: List<Problem> get() = problems.filter { it.severity == Severity.WARNING }
}

/**
 * Checks one timeline file and everything it refers to, collecting every problem it can find.
 *
 * Supports both the legacy fixed-level JSON format and the recursive [TimelineItem] format.
 * Old and new files may refer to each other via `resources`, while each individual file uses
 * one format. Nothing is drawn or written here.
 *
 * The checks themselves live in focused classes: [JsonFiles] reads files, [JsonFields] checks
 * fields, [TimespanChecks] checks dates, [ConfigChecks] checks the config, [LegacyFormatChecks]
 * and [RecursiveFormatChecks] check each format, and [ResourceLoader] follows `resources`.
 */
class ProjectValidator(
    private val projectFolder: File,
    private val inputFile: File,
    private val gradientDefs: File = File("src/main/resources/gradientDefs.txt"),
    /** The folder history files are read from: history beside the project folders. */
    private val historyFolder: File = File(projectFolder.absoluteFile.parentFile, "history"),
) {
    private val state = ValidationState(inputFile.name)
    private val problems = state.problems
    private val fileName = state.fileName
    private val files = JsonFiles(problems)
    private val timespans = TimespanChecks(state)
    private val configChecks = ConfigChecks(state, timespans)
    // The loader and the format checks call each other, so the loader looks up the checks when it first loads a file.
    private val resources = ResourceLoader(state, files, historyFolder) { historyChecks }
    private val legacy: LegacyFormatChecks = LegacyFormatChecks(state, timespans, resources)
    private val recursive: RecursiveFormatChecks = RecursiveFormatChecks(state, timespans, resources)
    private val historyChecks: HistoryChecks = HistoryChecks(legacy, recursive)

    fun validate(): ValidationResult {
        if (!gradientDefs.isFile) {
            problems.error(gradientDefs.path, "", null, "the gradient definitions file is missing (it is read from the current folder)")
        }
        val id = TimelineBuilder.timelineId(inputFile)
        val cssFile = File(projectFolder, "$id.css")
        var css: String? = null
        if (!cssFile.isFile) {
            problems.error(cssFile.path, "", null, "the CSS file for this timeline is missing")
        } else {
            css = files.readFile(cssFile)?.let { text ->
                // Keep the previous output: every CSS line ends with a newline.
                buildString {
                    text.reader().buffered().useLines { lines ->
                        for (line in lines) append(line).append('\n')
                    }
                }
            }
        }

        val text = if (!inputFile.isFile) {
            problems.error(inputFile.path, "", null, "the timeline file does not exist")
            null
        } else {
            files.readFile(inputFile)
        }
        val root = text?.let { files.parse(it, fileName) }
        var timeline: TimelineItem? = null
        if (root != null) {
            if (!root.isJsonObject) {
                problems.error(fileName, "", null, "the timeline file must contain a JSON object")
            } else {
                val obj = root.asJsonObject
                if (obj.size() == 0) {
                    problems.error(fileName, "", null, "the timeline file is empty: it has no name, timespan, config or channels")
                } else {
                    captureConfig(obj)
                    checkTimeline(obj)
                }
                if (!problems.hasErrors) {
                    timeline = buildTree(obj, id)
                } else {
                    // Best-effort shallow parse so ValidationResult.timeline is still available when readable.
                    timeline = try {
                        TimelineItemParser().parseTimeline(obj, id)
                    } catch (_: RuntimeException) {
                        null
                    }
                }
            }
        }
        if (state.timelineConfig != null) configChecks.reportMissingImportanceSettings()
        val project = if (!problems.hasErrors && timeline != null && css != null) {
            ValidatedProject(timeline, css, state.parsedResources.keys.toSet())
        } else {
            null
        }
        return ValidationResult(problems.problems, project, timeline, state.parsedResources.keys + state.failedResources)
    }

    /** Checks a single history file that no timeline refers to. Importance settings belong to a timeline, so they are not checked here. */
    internal fun validateHistoryFile(resource: String): List<Problem> {
        resources.loadAndCheck(resource, "", "", null, parentDraw = null, depth = 1, activeChain = emptyList())
        return problems.problems
    }

    private fun buildTree(obj: JsonObject, id: String): TimelineItem? =
        try {
            TimelineItemParser { name -> state.parsedResources[name] }.parseTimeline(obj, id)
        } catch (e: RuntimeException) {
            problems.error(fileName, "", null, "the JSON could not be read as TimelineItem: ${JsonFiles.rootMessage(e)}")
            null
        }

    private fun checkTimeline(obj: JsonObject) {
        val name = obj.stringOrNull("name")
        val hasLegacyRoot = obj.has("channels")
        val hasNewRoot = FormatKeys.RECURSIVE.any { obj.has(it) } || obj.has("resources")

        if (hasLegacyRoot && hasNewRoot) {
            val conflicting = (FormatKeys.RECURSIVE + "resources").filter { obj.has(it) }.joinToString(", ")
            problems.error(fileName, "", name, "cannot mix legacy \"channels\" with recursive fields ($conflicting) in the same file")
        }

        val useRecursive = hasNewRoot && !hasLegacyRoot
        if (useRecursive) {
            state.fields.rejectLegacyKeys(obj, fileName, "", name)
            state.fields.unknownFields(obj, FormatKeys.RECURSIVE_ROOT, fileName, "", name, JsonFormat.RECURSIVE)
        } else {
            state.fields.rejectRecursiveKeys(obj, fileName, "", name)
            state.fields.unknownFields(obj, FormatKeys.TIMELINE, fileName, "", name, JsonFormat.LEGACY)
        }

        state.fields.requiredString(obj, "name", fileName, "", null)
        val span = obj.get("timespan")
        if (span == null) {
            problems.error(fileName, "timespan", null, "the timeline has no timespan")
        } else if (!span.isJsonObject) {
            problems.error(fileName, "timespan", null, "the timespan must be a JSON object")
        } else {
            timespans.checkTimespan(span.asJsonObject, fileName, "timespan", name, SpanUse.TIMELINE)
        }
        val config = obj.get("config")
        if (config == null || config.isJsonNull) {
            problems.error(fileName, "config", null, "the timeline has no config")
        } else if (!config.isJsonObject) {
            problems.error(fileName, "config", null, "the config must be a JSON object")
        } else if (config.asJsonObject.size() == 0) {
            problems.error(fileName, "config", null, "the config is empty")
        } else {
            configChecks.checkConfig(config.asJsonObject)
        }

        if (useRecursive) {
            recursive.checkRootContents(obj, name)
        } else {
            legacy.checkBackgroundEvents(obj)
            legacy.checkChannels(obj)
        }
    }

    private fun captureConfig(obj: JsonObject) {
        val c = obj.get("config")
        state.timelineConfig = if (c != null && c.isJsonObject) c.asJsonObject else null
    }

    companion object {
        const val MAX_DEPTH = 32
        const val MAX_ITEMS = 100_000
    }
}
