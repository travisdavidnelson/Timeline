package com.tdn.timeline.validation

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.tdn.timeline.Approximation
import com.tdn.timeline.util.TimeUtilities
import com.tdn.timeline.util.TimelineInstant

/** Where a timespan appears, which decides which missing dates are errors. */
internal enum class SpanUse { TIMELINE, PERSON, OTHER }

/** Checks timespans, dates, durations and approximation values, for both JSON formats. */
internal class TimespanChecks(private val state: ValidationState) {
    private val problems = state.problems

    fun checkTimespanObject(parent: JsonObject, file: String, parentPath: String, subject: String?, use: SpanUse) {
        val span = parent.get("timespan")
        val path = childPath(parentPath, "timespan")
        if (!span.isJsonObject) {
            problems.error(file, path, subject, "the timespan must be a JSON object")
            return
        }
        checkTimespan(span.asJsonObject, file, path, subject, use)
    }

    fun checkTimespan(span: JsonObject, file: String, path: String, subject: String?, use: SpanUse) {
        state.fields.unknownFields(span, FormatKeys.SPAN, file, path, subject, JsonFormat.LEGACY)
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
        if (use != SpanUse.TIMELINE && start == null && end == null && !durationOk) {
            if (!span.has("start") && !span.has("duration") && use == SpanUse.PERSON) {
                // An open-ended person runs to today, as before.
            } else if (!span.has("start") && !span.has("end") && !span.has("duration")) {
                problems.warning(file, path, subject, "the timespan has no start, end or duration")
            }
        }
    }

    /** Checks a date field such as `headerStart`, reporting it when it cannot be read. */
    fun checkDate(value: JsonElement, file: String, path: String, subject: String?, field: String): TimelineInstant? {
        if (!value.isJsonPrimitive) {
            problems.error(file, path, subject, "$field must be a date string")
            return null
        }
        val text = value.asString
        val parsed = try {
            TimeUtilities.getInstant(text)
        } catch (_: RuntimeException) {
            null
        }
        if (parsed == null) {
            val hint = if (text.lowercase().contains("bc") && !text.contains("BC")) " (\"BC\" must be upper case)" else ""
            problems.error(file, path, subject, "$field \"$text\" is not a readable date$hint")
        }
        return parsed
    }

    fun checkDefaultApproximation(config: JsonObject) {
        val value = config.get("approximateDuration") ?: return
        if (value.isJsonNull) return
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) {
            problems.error(state.fileName, "config.approximateDuration", null, "approximateDuration must be a duration string such as \"25y\"")
            return
        }
        val text = value.asString
        val problem = Approximation.durationProblem(text)
        if (problem != null) {
            problems.error(state.fileName, "config.approximateDuration", null, "approximateDuration \"$text\" is not a duration such as \"25y\": $problem")
        }
    }

    private fun dateValue(span: JsonObject, field: String, file: String, path: String, subject: String?): TimelineInstant? {
        val value = span.get(field) ?: return null
        if (value.isJsonNull) return null
        if (field == "end" && value.isJsonPrimitive && value.asString.isEmpty()) return null
        return checkDate(value, file, "$path.$field", subject, field)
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
        val problem = Approximation.durationProblem(text)
        if (problem != null) {
            problems.error(file, where, subject, "$field \"$text\" is not true, false or a duration such as \"25y\": $problem")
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
}
