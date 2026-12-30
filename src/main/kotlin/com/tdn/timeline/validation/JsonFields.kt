package com.tdn.timeline.validation

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/** JSON path of [field] inside [parentPath], or just [field] at the root of a file. */
internal fun childPath(parentPath: String, field: String): String =
    if (parentPath.isEmpty()) field else "$parentPath.$field"

/** The string value of [field], or null if it is absent, null or not a primitive. */
internal fun JsonObject.stringOrNull(field: String): String? {
    val value = get(field) ?: return null
    return if (value.isJsonPrimitive && !value.isJsonNull) value.asString else null
}

/** True when [field] is present and not JSON null. */
internal fun JsonObject.hasValue(field: String): Boolean {
    val value = get(field) ?: return false
    return !value.isJsonNull
}

/**
 * Shared checks on JSON objects: required strings, unknown fields, and fields that
 * belong to the other format or only to the root timeline.
 */
internal class JsonFields(private val problems: ProblemCollector) {

    fun requiredString(obj: JsonObject, field: String, file: String, path: String, subject: String?) {
        val value = obj.get(field)
        if (value == null || value.isJsonNull || (value.isJsonPrimitive && value.asString.isBlank())) {
            problems.error(file, childPath(path, field), subject, "$field is missing")
        }
    }

    /**
     * Reports fields outside [known]. [format] says which format the object belongs to, so a
     * field of the other format is left to the mixed-format check instead of being reported twice.
     */
    fun unknownFields(obj: JsonObject, known: Set<String>, file: String, path: String, subject: String?, format: JsonFormat) {
        for ((key, value) in obj.entrySet()) {
            if (key in known) continue
            if (format == JsonFormat.LEGACY && key in FormatKeys.RECURSIVE) continue
            if (format == JsonFormat.RECURSIVE && key in FormatKeys.LEGACY_ONLY) continue
            if (format == JsonFormat.RECURSIVE && (key == "config" || key == "author")) continue
            val where = childPath(path, key)
            if (holdsContent(value)) {
                problems.error(file, where, subject, "unknown field \"$key\" holds people, dynasties or events, which are ignored")
            } else {
                problems.warning(file, where, subject, "unknown field \"$key\" is ignored")
            }
        }
    }

    /** Reports legacy-only fields found in an object of a recursive-format file. */
    fun rejectLegacyKeys(obj: JsonObject, file: String, path: String, subject: String?) {
        for (key in FormatKeys.LEGACY_ONLY) {
            if (obj.has(key)) {
                problems.error(file, childPath(path, key), subject, "cannot mix legacy field \"$key\" in a recursive-format file")
            }
        }
    }

    /** Reports recursive-only fields found in an object of a legacy-format file. */
    fun rejectRecursiveKeys(obj: JsonObject, file: String, path: String, subject: String?) {
        for (key in FormatKeys.RECURSIVE) {
            if (obj.has(key)) {
                problems.error(file, childPath(path, key), subject, "cannot mix recursive field \"$key\" in a legacy-format file")
            }
        }
    }

    /** Reports `config` or `author` on an item that is not the root timeline. */
    fun rejectRootOnlyFields(obj: JsonObject, file: String, path: String, subject: String?) {
        for (key in listOf("config", "author")) {
            if (obj.hasValue(key)) {
                problems.error(file, childPath(path, key), subject, "$key is only allowed on the root timeline")
            }
        }
    }

    private fun holdsContent(value: JsonElement): Boolean {
        if (value.isJsonArray) {
            return value.asJsonArray.any { holdsContent(it) } ||
                (value.asJsonArray.size() > 0 && value.asJsonArray.all { it.isJsonObject })
        }
        if (!value.isJsonObject) return false
        val obj = value.asJsonObject
        if (FormatKeys.CONTENT.any { obj.has(it) }) return true
        return obj.entrySet().any { holdsContent(it.value) }
    }
}

/** Which JSON format an object belongs to. */
internal enum class JsonFormat { LEGACY, RECURSIVE }

/** Field names that identify each format. */
internal object FormatKeys {
    val RECURSIVE = setOf("children", "draw", "align")
    val LEGACY_HISTORY = setOf("dynastyGroups", "stackable")
    val LEGACY_ONLY = setOf(
        "channels", "dynastyGroups", "stackable", "dynasties",
        "people", "titles", "foregroundEvents", "mark", "pageBreak",
    )
    val CONTENT = setOf("people", "dynasties", "dynastyGroups", "backgroundEvents", "titles", "foregroundEvents", "channels", "children")

    private val LAYOUT = setOf("yStart", "xStart", "width", "height")
    val EVENT = setOf("name", "annotation", "style", "mark", "pageBreak", "timespan", "backgroundEvents") + LAYOUT
    val PERSON = EVENT + setOf("importance", "fate", "titles", "foregroundEvents")
    val DYNASTY = EVENT + setOf("people", "headerStart")
    val GROUP = EVENT + setOf("dynasties")
    val HISTORY = EVENT + setOf("stackable", "dynastyGroups")
    val TIMELINE = EVENT + setOf("id", "author", "config", "channels")
    val CHANNEL = setOf("name", "resources")
    val SPAN = setOf("start", "end", "duration", "startApproximate", "endApproximate")
    val RECURSIVE_ITEM = setOf(
        "name", "timespan", "annotation", "style", "draw", "importance",
        "fate", "headerStart", "align", "resources", "children", "backgroundEvents",
    )
    val RECURSIVE_ROOT = RECURSIVE_ITEM + setOf("id", "author", "config")
    val CONFIG = setOf(
        "defaultPersonStyle", "pixelsPerYear", "heightInPixels", "xStart", "yTimelineStart",
        "majorTickHalfLength", "minorTickHalfLength", "tickHalfLength", "dynastyStart",
        "dynastyBackgroundTitleOffset", "dynastyDiff", "lifetimeYDiff", "fontSize", "fateWidth",
        "channelXOffset", "channelYOffset", "approximateYearBackgroundAdjustment",
        "approximateYearPersonAdjustment", "approximateYearTitleAdjustment", "approximateDuration",
        "importanceHeights", "importanceYOffsets", "importanceXOffsets",
        "majorTickYears", "minorTickYears", "topYearOffset", "bottomYearOffset",
    ) + EVENT
}
