package com.tdn.timeline.validation

import com.google.gson.JsonObject
import com.tdn.timeline.DrawKind
import com.tdn.timeline.ItemAlign

/**
 * Checks that apply to one recursive-format item: its role (`draw`), `align`,
 * the fields each role requires, and the background events listed on it.
 */
internal class RecursiveItemRules(
    private val state: ValidationState,
    private val timespans: TimespanChecks,
) {
    private val problems = state.problems
    private val fields = state.fields

    fun checkRoleRules(
        obj: JsonObject,
        draw: DrawKind,
        parentDraw: DrawKind?,
        file: String,
        path: String,
        name: String?,
        isHistoryRoot: Boolean,
    ) {
        val hasTimespan = obj.hasValue("timespan")
        val hasFate = obj.hasValue("fate")

        if (hasFate && draw != DrawKind.BAR) {
            problems.error(file, childPath(path, "fate"), name, "fate is only allowed on a bar, not on a ${draw.jsonName}")
        }

        val header = obj.get("headerStart")
        if (header != null && !header.isJsonNull) {
            timespans.checkDate(header, file, childPath(path, "headerStart"), name, "headerStart")
        }

        when (draw) {
            DrawKind.SECTION -> {
                fields.requiredString(obj, "name", file, path, name)
                if (hasTimespan) timespans.checkTimespanObject(obj, file, path, name, SpanUse.OTHER)
            }
            DrawKind.HEADING -> {
                fields.requiredString(obj, "name", file, path, name)
                if (hasTimespan) timespans.checkTimespanObject(obj, file, path, name, SpanUse.OTHER)
            }
            DrawKind.GROUP -> {
                if (hasTimespan) timespans.checkTimespanObject(obj, file, path, name, SpanUse.OTHER)
            }
            DrawKind.BAR -> {
                fields.requiredString(obj, "name", file, path, name)
                if (hasTimespan) {
                    timespans.checkTimespanObject(obj, file, path, name, SpanUse.PERSON)
                } else if (!hasDescendantTimespan(obj)) {
                    problems.error(file, path, name, "bar has no timespan and no children with dates to infer one from")
                }
                state.recordImportance(obj, file, name)
            }
            DrawKind.OVERLAY -> {
                if (parentDraw != DrawKind.BAR && parentDraw != DrawKind.OVERLAY) {
                    problems.error(file, path, name, "overlay can only appear inside a bar or another overlay")
                }
                if (!hasTimespan) {
                    problems.error(file, path, name, "overlay has no timespan")
                } else {
                    timespans.checkTimespanObject(obj, file, path, name, SpanUse.OTHER)
                }
            }
            DrawKind.BACKGROUND -> {
                if (!isHistoryRoot) fields.requiredString(obj, "name", file, path, name)
                if (!hasTimespan) {
                    problems.error(file, path, name, "background event has no timespan")
                } else {
                    timespans.checkTimespanObject(obj, file, path, name, SpanUse.OTHER)
                }
            }
        }
    }

    /** True when a child, or a loaded resource, has a timespan object that a bar could be inferred from. */
    fun hasDescendantTimespan(obj: JsonObject, seen: Set<String> = emptySet()): Boolean {
        val children = obj.get("children")
        if (children != null && children.isJsonArray) {
            for (el in children.asJsonArray) {
                if (!el.isJsonObject) continue
                val child = el.asJsonObject
                val span = child.get("timespan")
                if (span != null && span.isJsonObject) return true
                if (hasDescendantTimespan(child, seen)) return true
            }
        }
        val res = obj.stringOrNull("resources")
        if (!res.isNullOrBlank()) {
            for (raw in res.split(",")) {
                val name = raw.trim()
                if (name.isEmpty() || name in seen) continue
                val loaded = state.parsedResources[name] ?: continue
                val span = loaded.get("timespan")
                if (span != null && span.isJsonObject) return true
                if (hasDescendantTimespan(loaded, seen + name)) return true
            }
        }
        return false
    }

    fun checkBackgrounds(
        parent: JsonObject,
        file: String,
        parentPath: String,
        parentName: String?,
    ) {
        val array = parent.get("backgroundEvents") ?: return
        if (array.isJsonNull) return
        val path = childPath(parentPath, "backgroundEvents")
        if (!array.isJsonArray) {
            problems.error(file, path, parentName, "backgroundEvents must be a JSON array")
            return
        }
        array.asJsonArray.forEachIndexed { i, el ->
            val ep = "$path[$i]"
            if (!el.isJsonObject) {
                problems.error(file, ep, null, "an event must be a JSON object")
                return@forEachIndexed
            }
            val obj = el.asJsonObject
            val name = obj.stringOrNull("name")
            if (!state.recordExpandedItem(file, ep, name)) return@forEachIndexed
            fields.rejectRootOnlyFields(obj, file, ep, name)
            fields.rejectLegacyKeys(obj, file, ep, name)
            fields.unknownFields(obj, FormatKeys.RECURSIVE_ITEM, file, ep, name, JsonFormat.RECURSIVE)
            val draw = parseAndCheckDraw(obj, file, ep, name, report = true)
            if (draw != null && draw != DrawKind.BACKGROUND) {
                problems.error(file, "$ep.draw", name, "items in backgroundEvents must have draw \"background\" or omit draw, not \"${draw.jsonName}\"")
            }
            if (obj.hasValue("fate")) {
                problems.error(file, "$ep.fate", name, "fate is only allowed on a bar, not on a background")
            }
            fields.requiredString(obj, "name", file, ep, name)
            val span = obj.get("timespan")
            if (span == null || span.isJsonNull) {
                problems.error(file, ep, name, "the event has no timespan")
            } else {
                timespans.checkTimespanObject(obj, file, ep, name, SpanUse.OTHER)
            }
        }
    }

    fun parseAndCheckDraw(obj: JsonObject, file: String, path: String, name: String?, report: Boolean): DrawKind? {
        val value = obj.get("draw") ?: return null
        if (value.isJsonNull) return null
        val where = childPath(path, "draw")
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) {
            if (report) problems.error(file, where, name, "draw must be one of section, heading, bar, overlay, background or group")
            return null
        }
        val text = value.asString
        val parsed = DrawKind.fromJson(text)
        if (parsed == null && report) {
            problems.error(file, where, name, "unknown draw \"$text\" (use section, heading, bar, overlay, background or group)")
        }
        return parsed
    }

    fun checkAlign(obj: JsonObject, file: String, path: String, name: String?) {
        val value = obj.get("align") ?: return
        if (value.isJsonNull) return
        val where = childPath(path, "align")
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) {
            problems.error(file, where, name, "align must be \"start\"")
            return
        }
        val text = value.asString
        if (ItemAlign.fromJson(text) == null) {
            problems.error(file, where, name, "unknown align \"$text\" (use \"start\")")
        }
    }
}
