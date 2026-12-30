package com.tdn.timeline.validation

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import com.tdn.timeline.History
import com.tdn.timeline.TimelineBuilder
import com.tdn.timeline.Timeline
import com.tdn.timeline.util.TimeUtilities
import com.tdn.util.ModelBuilder
import java.io.File
import java.io.IOException

/** A project that passed validation, with the data needed to draw it. */
class ValidatedProject(
    val timeline: Timeline,
    val cssContents: String,
    /** History files by resource name, as loaded during validation. */
    val histories: Map<String, History>,
)

/** The outcome of checking one project: the problems found, and the data if there were no errors. */
class ValidationResult(
    val problems: List<Problem>,
    val project: ValidatedProject?,
    /** The timeline if the file could be read, even when it has errors. */
    val timeline: Timeline?,
) {
    val errors: List<Problem> get() = problems.filter { it.severity == Severity.ERROR }
    val warnings: List<Problem> get() = problems.filter { it.severity == Severity.WARNING }
}

/**
 * Checks one timeline file and everything it refers to, collecting every problem it can find.
 *
 * Checks work on the raw JSON, so unknown fields and unreadable values are seen before
 * Gson drops or converts them. Nothing is drawn or written here.
 */
class ProjectValidator(
    private val projectFolder: File,
    private val inputFile: File,
    private val gradientDefs: File = File("src/main/resources/gradientDefs.txt"),
) {
    private val problems = ProblemCollector()
    private val fileName = inputFile.name
    private val histories = LinkedHashMap<String, History>()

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
            css = readFile(cssFile)?.let { text ->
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
            readFile(inputFile)
        }
        val root = text?.let { parse(it, fileName) }
        var timeline: Timeline? = null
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
                timeline = deserialize(text, Timeline::class.java, fileName)
            }
        }
        if (timelineConfig != null) reportMissingImportanceSettings()
        val project = if (!problems.hasErrors && timeline != null && css != null) {
            timeline.id = id
            ValidatedProject(timeline, css, histories)
        } else {
            null
        }
        return ValidationResult(problems.problems, project, timeline)
    }

    private fun readFile(file: File): String? =
        try {
            file.readText()
        } catch (e: IOException) {
            problems.error(file.path, "", null, "the file could not be read: ${e.message}")
            null
        }

    private fun parse(text: String, file: String): JsonElement? =
        try {
            val element = JsonParser.parseString(text)
            if (element.isJsonNull) {
                problems.error(file, "", null, "the file contains only null")
                null
            } else {
                element
            }
        } catch (e: JsonSyntaxException) {
            problems.error(file, "", null, "the file is not valid JSON: ${rootMessage(e)}")
            null
        }

    private fun <T> deserialize(text: String, type: Class<T>, file: String): T? =
        try {
            ModelBuilder<T>().fromString(type, text)
        } catch (e: RuntimeException) {
            problems.error(file, "", null, "the JSON could not be read as ${type.simpleName}: ${rootMessage(e)}")
            null
        }

    private fun rootMessage(e: Throwable): String {
        var cause: Throwable = e
        while (true) { val next = cause.cause ?: break; if (next === cause) break; cause = next }
        return cause.message ?: cause.javaClass.simpleName
    }

    // ---- timeline file ----

    private fun checkTimeline(obj: JsonObject) {
        unknownFields(obj, TIMELINE_FIELDS, fileName, "", obj.stringOrNull("name"))
        requiredString(obj, "name", fileName, "", null)
        val span = obj.get("timespan")
        if (span == null) {
            problems.error(fileName, "timespan", null, "the timeline has no timespan")
        } else if (!span.isJsonObject) {
            problems.error(fileName, "timespan", null, "the timespan must be a JSON object")
        } else {
            val s = span.asJsonObject
            checkTimespan(s, fileName, "timespan", obj.stringOrNull("name"), SpanUse.TIMELINE)
        }
        val config = obj.get("config")
        if (config == null || config.isJsonNull) {
            problems.error(fileName, "config", null, "the timeline has no config")
        } else if (!config.isJsonObject) {
            problems.error(fileName, "config", null, "the config must be a JSON object")
        } else if (config.asJsonObject.size() == 0) {
            problems.error(fileName, "config", null, "the config is empty")
        } else {
            checkConfig(config.asJsonObject)
        }
        checkEvents(obj, "backgroundEvents", fileName, "", EventKind.BACKGROUND)
        val channels = obj.get("channels")
        if (channels != null && !channels.isJsonNull) {
            if (!channels.isJsonArray) {
                problems.error(fileName, "channels", null, "channels must be a JSON array")
            } else {
                channels.asJsonArray.forEachIndexed { i, c -> checkChannel(c, i) }
            }
        }
    }

    private fun checkConfig(config: JsonObject) {
        unknownFields(config, CONFIG_FIELDS, fileName, "config", null)
        checkDefaultApproximation(config)
        for (mapName in listOf("importanceHeights", "importanceYOffsets", "importanceXOffsets")) {
            val m = config.get(mapName)
            if (m == null || m.isJsonNull) {
                problems.error(fileName, "config.$mapName", null, "the config has no $mapName")
            } else if (!m.isJsonObject) {
                problems.error(fileName, "config.$mapName", null, "$mapName must be a JSON object")
            }
        }
    }

    private fun importanceKeys(mapName: String): Set<String>? {
        val config = timelineConfig ?: return null
        val m = config.get(mapName)
        if (m == null || !m.isJsonObject) return null
        return m.asJsonObject.keySet()
    }

    private var timelineConfig: JsonObject? = null

    private fun checkChannel(c: JsonElement, index: Int) {
        val path = "channels[$index]"
        if (!c.isJsonObject) {
            problems.error(fileName, path, null, "a channel must be a JSON object")
            return
        }
        val obj = c.asJsonObject
        val name = obj.stringOrNull("name")
        unknownFields(obj, CHANNEL_FIELDS, fileName, path, name)
        requiredString(obj, "name", fileName, path, name)
        val resources = obj.get("resources")
        if (resources == null || resources.isJsonNull || (resources.isJsonPrimitive && resources.asString.isBlank())) {
            problems.error(fileName, "$path.resources", name, "the channel names no history resources")
            return
        }
        if (!resources.isJsonPrimitive) {
            problems.error(fileName, "$path.resources", name, "resources must be a comma-separated string")
            return
        }
        for (resource in resources.asString.split(",")) {
            val trimmed = resource.trim()
            loadHistory(trimmed, "$path.resources", name)
        }
    }

    private fun loadHistory(resource: String, path: String, channel: String?) {
        if (resource in histories || resource in failedResources) return
        val resourceName = "history/$resource.json"
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(resourceName)
        if (stream == null) {
            failedResources.add(resource)
            problems.error(resourceName, "", channel, "the history file is missing (named by channel resource \"$resource\")")
            return
        }
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        val parsed = parse(text, resourceName)
        if (parsed == null || !parsed.isJsonObject) {
            failedResources.add(resource)
            if (parsed != null) problems.error(resourceName, "", null, "the history file must contain a JSON object")
            return
        }
        checkHistory(parsed.asJsonObject, resourceName)
        val history = deserialize(text, History::class.java, resourceName)
        if (history != null) histories[resource] = history else failedResources.add(resource)
    }

    private val failedResources = HashSet<String>()

    // ---- history files ----

    private fun checkHistory(obj: JsonObject, file: String) {
        unknownFields(obj, HISTORY_FIELDS, file, "", obj.stringOrNull("name"))
        if (obj.has("timespan")) checkTimespanObject(obj, file, "", obj.stringOrNull("name"), SpanUse.OTHER)
        checkEvents(obj, "backgroundEvents", file, "", EventKind.BACKGROUND)
        val groups = obj.get("dynastyGroups")
        if (groups != null && !groups.isJsonNull) {
            if (!groups.isJsonArray) {
                problems.error(file, "dynastyGroups", null, "dynastyGroups must be a JSON array")
            } else {
                groups.asJsonArray.forEachIndexed { i, g -> checkGroup(g, file, "dynastyGroups[$i]") }
            }
        }
    }

    private fun checkGroup(g: JsonElement, file: String, path: String) {
        if (!g.isJsonObject) {
            problems.error(file, path, null, "a dynasty group must be a JSON object")
            return
        }
        val obj = g.asJsonObject
        val name = obj.stringOrNull("name")
        unknownFields(obj, GROUP_FIELDS, file, path, name)
        checkEvents(obj, "backgroundEvents", file, path, EventKind.BACKGROUND)
        val dynasties = obj.get("dynasties")
        if (dynasties == null || dynasties.isJsonNull || (dynasties.isJsonArray && dynasties.asJsonArray.size() == 0)) {
            problems.warning(file, path, name, "the dynasty group has no dynasties, so nothing is drawn for it")
            return
        }
        if (!dynasties.isJsonArray) {
            problems.error(file, "$path.dynasties", name, "dynasties must be a JSON array")
            return
        }
        dynasties.asJsonArray.forEachIndexed { i, d -> checkDynasty(d, file, "$path.dynasties[$i]") }
    }

    private fun checkDynasty(d: JsonElement, file: String, path: String) {
        if (!d.isJsonObject) {
            problems.error(file, path, null, "a dynasty must be a JSON object")
            return
        }
        val obj = d.asJsonObject
        val name = obj.stringOrNull("name")
        unknownFields(obj, DYNASTY_FIELDS, file, path, name)
        requiredString(obj, "name", file, path, name)
        checkEvents(obj, "backgroundEvents", file, path, EventKind.BACKGROUND)
        val header = obj.get("headerStart")
        if (header != null && !header.isJsonNull) checkDate(header, file, "$path.headerStart", name, "headerStart")
        val people = obj.get("people")
        if (people == null || people.isJsonNull || (people.isJsonArray && people.asJsonArray.size() == 0)) {
            problems.error(file, path, name, "the dynasty has no people")
            return
        }
        if (!people.isJsonArray) {
            problems.error(file, "$path.people", name, "people must be a JSON array")
            return
        }
        people.asJsonArray.forEachIndexed { i, p -> checkPerson(p, file, "$path.people[$i]") }
    }

    private fun checkPerson(p: JsonElement, file: String, path: String) {
        if (!p.isJsonObject) {
            problems.error(file, path, null, "a person must be a JSON object")
            return
        }
        val obj = p.asJsonObject
        val name = obj.stringOrNull("name")
        unknownFields(obj, PERSON_FIELDS, file, path, name)
        requiredString(obj, "name", file, path, name)
        val titles = obj.get("titles")
        val events = obj.get("foregroundEvents")
        val hasTitles = titles != null && titles.isJsonArray && titles.asJsonArray.size() > 0
        val hasEvents = events != null && events.isJsonArray && events.asJsonArray.size() > 0
        val span = obj.get("timespan")
        if (span == null || span.isJsonNull) {
            if (!hasTitles && !hasEvents) {
                problems.error(file, path, name, "the person has no timespan and no titles or events to infer one from")
            }
        } else {
            checkTimespanObject(obj, file, path, name, SpanUse.PERSON)
        }
        checkEvents(obj, "titles", file, path, EventKind.TITLE)
        checkEvents(obj, "foregroundEvents", file, path, EventKind.TITLE)
        checkImportance(obj, file, path, name)
    }

    /** Records which importance levels people use; missing settings are reported once per level at the end. */
    private fun checkImportance(obj: JsonObject, file: String, path: String, name: String?) {
        val importance = obj.stringOrNull("importance") ?: "minor"
        importanceUses.getOrPut(importance) { ArrayList() }.add(ImportanceUse(file, name))
    }

    private fun reportMissingImportanceSettings() {
        for ((importance, uses) in importanceUses) {
            val missing = listOf("importanceHeights", "importanceYOffsets", "importanceXOffsets")
                .filter { mapName -> importanceKeys(mapName)?.let { importance !in it } ?: false }
            if (missing.isEmpty()) continue
            val settings = when (missing.size) {
                1 -> "config." + missing[0]
                2 -> "config." + missing[0] + " and config." + missing[1]
                else -> missing.dropLast(1).joinToString(", ") { "config." + it } + " and config." + missing.last()
            }
            val verb = if (missing.size == 1) "has" else "have"
            val people = if (uses.size == 1) "1 person uses" else uses.size.toString() + " people use"
            val examples = uses.take(3).joinToString(", ") { (it.name ?: "unnamed") + " (" + it.file + ")" }
            val more = if (uses.size > 3) ", ..." else ""
            problems.error(
                fileName, "config", null,
                "importance \"" + importance + "\" is not configured: " + settings + " " + verb + " no entry for it; " +
                    people + " it, for example " + examples + more,
            )
        }
    }

    private class ImportanceUse(val file: String, val name: String?)

    private val importanceUses = LinkedHashMap<String, MutableList<ImportanceUse>>()

    private enum class EventKind { BACKGROUND, TITLE }

    private fun checkEvents(parent: JsonObject, field: String, file: String, parentPath: String, kind: EventKind) {
        val array = parent.get(field) ?: return
        if (array.isJsonNull) return
        val path = if (parentPath.isEmpty()) field else "$parentPath.$field"
        if (!array.isJsonArray) {
            problems.error(file, path, null, "$field must be a JSON array")
            return
        }
        array.asJsonArray.forEachIndexed { i, e ->
            val ep = "$path[$i]"
            if (!e.isJsonObject) {
                problems.error(file, ep, null, "an event must be a JSON object")
                return@forEachIndexed
            }
            val obj = e.asJsonObject
            val name = obj.stringOrNull("name")
            unknownFields(obj, EVENT_FIELDS, file, ep, name)
            if (kind == EventKind.BACKGROUND) requiredString(obj, "name", file, ep, name)
            val span = obj.get("timespan")
            if (span == null || span.isJsonNull) {
                problems.error(file, ep, name, "the event has no timespan")
            } else {
                checkTimespanObject(obj, file, ep, name, SpanUse.OTHER)
            }
        }
    }

    // ---- timespans ----

    private enum class SpanUse { TIMELINE, PERSON, OTHER }

    private fun checkTimespanObject(parent: JsonObject, file: String, parentPath: String, subject: String?, use: SpanUse) {
        val span = parent.get("timespan")
        val path = if (parentPath.isEmpty()) "timespan" else "$parentPath.timespan"
        if (!span.isJsonObject) {
            problems.error(file, path, subject, "the timespan must be a JSON object")
            return
        }
        checkTimespan(span.asJsonObject, file, path, subject, use)
    }

    private fun checkTimespan(span: JsonObject, file: String, path: String, subject: String?, use: SpanUse) {
        unknownFields(span, SPAN_FIELDS, file, path, subject)
        val start = dateValue(span, "start", file, path, subject)
        val end = dateValue(span, "end", file, path, subject)
        var durationOk = false
        val duration = span.get("duration")
        if (duration != null && !duration.isJsonNull) {
            durationOk = checkDuration(duration, file, "$path.duration", subject)
        }
        checkApproximation(span, "startApproximate", file, path, subject)
        checkApproximation(span, "endApproximate", file, path, subject)
        if (use == SpanUse.TIMELINE) {
            if (start == null) problems.error(file, "$path.start", subject, "the timeline timespan has no readable start")
            if (end == null && !durationOk) problems.error(file, "$path.end", subject, "the timeline timespan has no readable end")
        }
        if (start != null && end != null && end.instant.isBefore(start.instant)) {
            problems.warning(file, path, subject, "the end (${span.stringOrNull("end")}) is before the start (${span.stringOrNull("start")})")
        }
        if (use != SpanUse.TIMELINE && start == null && end == null && !durationOk && span.size() >= 0) {
            if (!span.has("start") && !span.has("duration") && use == SpanUse.PERSON) {
                // An open-ended person runs to today, as before.
            } else if (!span.has("start") && !span.has("end") && !span.has("duration")) {
                problems.warning(file, path, subject, "the timespan has no start, end or duration")
            }
        }
    }

    private fun dateValue(span: JsonObject, field: String, file: String, path: String, subject: String?): com.tdn.timeline.util.TimelineInstant? {
        val value = span.get(field) ?: return null
        if (value.isJsonNull) return null
        if (field == "end" && value.isJsonPrimitive && value.asString.isEmpty()) return null
        return checkDate(value, file, "$path.$field", subject, field)
    }

    private fun checkDate(value: JsonElement, file: String, path: String, subject: String?, field: String): com.tdn.timeline.util.TimelineInstant? {
        if (!value.isJsonPrimitive) {
            problems.error(file, path, subject, "$field must be a date string")
            return null
        }
        val text = value.asString
        val parsed = try {
            TimeUtilities.getInstant(text)
        } catch (e: RuntimeException) {
            null
        }
        if (parsed == null) {
            val hint = if (text.lowercase().contains("bc") && !text.contains("BC")) " (\"BC\" must be upper case)" else ""
            problems.error(file, path, subject, "$field \"$text\" is not a readable date$hint")
        }
        return parsed
    }

    private fun checkApproximation(span: JsonObject, field: String, file: String, path: String, subject: String?) {
        val value = span.get(field) ?: return
        if (value.isJsonNull) return
        val where = "$path.$field"
        if (!value.isJsonPrimitive) {
            problems.error(file, where, subject, "$field must be true, false or a duration string such as \"25y\"")
            return
        }
        val primitive = value.asJsonPrimitive
        if (primitive.isBoolean) return
        if (primitive.isNumber) {
            problems.error(file, where, subject, "$field must be true, false or a duration string such as \"25y\", not a number")
            return
        }
        val text = primitive.asString
        if (text.trim() == "true" || text.trim() == "false") return
        val problem = com.tdn.timeline.Approximation.durationProblem(text)
        if (problem != null) {
            problems.error(file, where, subject, "$field \"$text\" is not true, false or a duration such as \"25y\": $problem")
        }
    }

    private fun checkDefaultApproximation(config: JsonObject) {
        val value = config.get("approximateDuration") ?: return
        if (value.isJsonNull) return
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) {
            problems.error(fileName, "config.approximateDuration", null, "approximateDuration must be a duration string such as \"25y\"")
            return
        }
        val text = value.asString
        val problem = com.tdn.timeline.Approximation.durationProblem(text)
        if (problem != null) {
            problems.error(fileName, "config.approximateDuration", null, "approximateDuration \"$text\" is not a duration such as \"25y\": $problem")
        }
    }

    private fun checkDuration(value: JsonElement, file: String, path: String, subject: String?): Boolean {
        if (!value.isJsonPrimitive) {
            problems.error(file, path, subject, "duration must be a string such as \"5y\"")
            return false
        }
        val text = value.asString
        val unit = text.lastOrNull()
        if (unit == null || unit !in "ymwd") {
            problems.error(file, path, subject, "duration \"$text\" has no unit (use y, m, w or d)")
            return false
        }
        val amount = text.dropLast(1)
        if (amount.toLongOrNull() == null) {
            problems.error(file, path, subject, "duration \"$text\" is not a number followed by a unit")
            return false
        }
        return true
    }

    // ---- common ----

    private fun requiredString(obj: JsonObject, field: String, file: String, path: String, subject: String?) {
        val value = obj.get(field)
        val where = if (path.isEmpty()) field else "$path.$field"
        if (value == null || value.isJsonNull || (value.isJsonPrimitive && value.asString.isBlank())) {
            problems.error(file, where, subject, "$field is missing")
        }
    }

    private fun unknownFields(obj: JsonObject, known: Set<String>, file: String, path: String, subject: String?) {
        for ((key, value) in obj.entrySet()) {
            if (key in known) continue
            val where = if (path.isEmpty()) key else "$path.$key"
            if (holdsContent(value)) {
                problems.error(file, where, subject, "unknown field \"$key\" holds people, dynasties or events, which are ignored")
            } else {
                problems.warning(file, where, subject, "unknown field \"$key\" is ignored")
            }
        }
    }

    private fun holdsContent(value: JsonElement): Boolean {
        if (value.isJsonArray) return value.asJsonArray.any { holdsContent(it) } || value.asJsonArray.size() > 0 && value.asJsonArray.all { it.isJsonObject }
        if (!value.isJsonObject) return false
        val obj = value.asJsonObject
        if (CONTENT_KEYS.any { obj.has(it) }) return true
        return obj.entrySet().any { holdsContent(it.value) }
    }

    companion object {
        private val LAYOUT_FIELDS = setOf("yStart", "xStart", "width", "height")
        private val EVENT_FIELDS = setOf("name", "annotation", "style", "mark", "pageBreak", "timespan", "backgroundEvents") + LAYOUT_FIELDS
        private val PERSON_FIELDS = EVENT_FIELDS + setOf("importance", "fate", "titles", "foregroundEvents")
        private val DYNASTY_FIELDS = EVENT_FIELDS + setOf("people", "headerStart")
        private val GROUP_FIELDS = EVENT_FIELDS + setOf("dynasties")
        private val HISTORY_FIELDS = EVENT_FIELDS + setOf("stackable", "dynastyGroups")
        private val TIMELINE_FIELDS = EVENT_FIELDS + setOf("id", "author", "config", "channels")
        private val CHANNEL_FIELDS = setOf("name", "resources")
        private val SPAN_FIELDS = setOf("start", "end", "duration", "startApproximate", "endApproximate")
        private val CONFIG_FIELDS = setOf(
            "defaultPersonStyle", "pixelsPerYear", "heightInPixels", "xStart", "yTimelineStart",
            "majorTickHalfLength", "minorTickHalfLength", "tickHalfLength", "dynastyStart",
            "dynastyBackgroundTitleOffset", "dynastyDiff", "lifetimeYDiff", "fontSize", "fateWidth",
            "channelXOffset", "channelYOffset", "approximateYearBackgroundAdjustment",
            "approximateYearPersonAdjustment", "approximateYearTitleAdjustment", "approximateDuration",
            "importanceHeights", "importanceYOffsets", "importanceXOffsets",
            "majorTickYears", "minorTickYears", "topYearOffset", "bottomYearOffset",
        ) + EVENT_FIELDS
        private val CONTENT_KEYS = setOf("people", "dynasties", "dynastyGroups", "backgroundEvents", "titles", "foregroundEvents", "channels")
    }

    private fun captureConfig(obj: JsonObject) {
        val c = obj.get("config")
        timelineConfig = if (c != null && c.isJsonObject) c.asJsonObject else null
    }
}

private fun JsonElement.stringOrNull(field: String): String? {
    if (!isJsonObject) return null
    val v = asJsonObject.get(field) ?: return null
    return if (v.isJsonPrimitive) v.asString else null
}
