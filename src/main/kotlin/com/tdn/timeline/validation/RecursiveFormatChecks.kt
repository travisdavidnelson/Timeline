package com.tdn.timeline.validation

import com.google.gson.JsonObject
import com.tdn.timeline.DrawKind
import com.tdn.timeline.ItemAlign

/**
 * Checks recursive-format items: the root timeline, history-file roots, children,
 * background events, `draw`, `align` and `resources`.
 *
 * A history file can be reached from several places. Its own field errors are reported
 * only the first time, but its resources are followed on every path so cycles are found.
 */
internal class RecursiveFormatChecks(
    private val state: ValidationState,
    private val timespans: TimespanChecks,
    private val resources: ResourceLoader,
) {
    private val rules = RecursiveItemRules(state, timespans)

    private val problems = state.problems
    private val fields = state.fields

    fun checkRootContents(obj: JsonObject, name: String?) {
        rules.checkBackgrounds(obj, state.fileName, "", name)
        checkResourcesField(obj, state.fileName, "", name, parentDraw = null, depth = 1, activeChain = emptyList())
        checkChildren(obj, state.fileName, "", name, parentDraw = null, depth = 1, activeChain = emptyList())
    }

    fun checkHistoryRoot(
        obj: JsonObject,
        file: String,
        parentDraw: DrawKind?,
        depth: Int,
        activeChain: List<String>,
        reportOwnErrors: Boolean,
    ) {
        if (!state.recordExpandedItem(file, "", obj.stringOrNull("name"))) return
        val name = obj.stringOrNull("name")
        if (reportOwnErrors) {
            fields.rejectRootOnlyFields(obj, file, "", name)
            fields.rejectLegacyKeys(obj, file, "", name)
            fields.unknownFields(obj, FormatKeys.RECURSIVE_ITEM, file, "", name, JsonFormat.RECURSIVE)
        }
        val explicitDraw = rules.parseAndCheckDraw(obj, file, "", name, reportOwnErrors)
        val effectiveDraw = explicitDraw ?: DrawKind.GROUP
        // Resources are loaded first so a bar can infer its dates from them.
        checkResourcesField(obj, file, "", name, effectiveDraw, depth + 1, activeChain)
        if (reportOwnErrors) {
            rules.checkAlign(obj, file, "", name)
            rules.checkRoleRules(obj, effectiveDraw, parentDraw, file, "", name, isHistoryRoot = true)
            rules.checkBackgrounds(obj, file, "", name)
        }
        checkChildren(obj, file, "", name, effectiveDraw, depth + 1, activeChain, reportOwnErrors)
    }

    private fun checkChildren(
        parent: JsonObject,
        file: String,
        parentPath: String,
        parentName: String?,
        parentDraw: DrawKind?,
        depth: Int,
        activeChain: List<String>,
        reportOwnErrors: Boolean = true,
    ) {
        val children = parent.get("children") ?: return
        if (children.isJsonNull) return
        val path = childPath(parentPath, "children")
        if (!children.isJsonArray) {
            if (reportOwnErrors) problems.error(file, path, parentName, "children must be a JSON array")
            return
        }
        children.asJsonArray.forEachIndexed { i, el ->
            val itemPath = "$path[$i]"
            if (!el.isJsonObject) {
                if (reportOwnErrors) problems.error(file, itemPath, null, "a timeline item must be a JSON object")
                return@forEachIndexed
            }
            checkItem(el.asJsonObject, file, itemPath, parentDraw, depth, activeChain, reportOwnErrors)
        }
    }

    private fun checkItem(
        obj: JsonObject,
        file: String,
        path: String,
        parentDraw: DrawKind?,
        depth: Int,
        activeChain: List<String>,
        reportOwnErrors: Boolean,
    ) {
        val name = obj.stringOrNull("name")
        if (depth > ProjectValidator.MAX_DEPTH) {
            problems.error(file, path, name, "nesting exceeds the maximum depth of ${ProjectValidator.MAX_DEPTH}")
            return
        }
        if (!state.recordExpandedItem(file, path, name)) return

        if (reportOwnErrors) {
            fields.rejectRootOnlyFields(obj, file, path, name)
            fields.rejectLegacyKeys(obj, file, path, name)
            fields.unknownFields(obj, FormatKeys.RECURSIVE_ITEM, file, path, name, JsonFormat.RECURSIVE)
        }

        val explicitDraw = rules.parseAndCheckDraw(obj, file, path, name, reportOwnErrors)
        val hasTimespan = obj.hasValue("timespan")
        val effectiveDraw = when {
            explicitDraw != null -> explicitDraw
            parentDraw == DrawKind.BAR || parentDraw == DrawKind.OVERLAY -> DrawKind.OVERLAY
            hasTimespan -> DrawKind.BAR
            else -> DrawKind.HEADING
        }

        // Resources are loaded first so a bar can infer its dates from them.
        checkResourcesField(obj, file, path, name, effectiveDraw, depth + 1, activeChain)
        if (reportOwnErrors) {
            rules.checkAlign(obj, file, path, name)
            rules.checkRoleRules(obj, effectiveDraw, parentDraw, file, path, name, isHistoryRoot = false)
            rules.checkBackgrounds(obj, file, path, name)
        }

        checkChildren(obj, file, path, name, effectiveDraw, depth + 1, activeChain, reportOwnErrors)
    }

    private fun checkResourcesField(
        obj: JsonObject,
        file: String,
        path: String,
        name: String?,
        parentDraw: DrawKind?,
        depth: Int,
        activeChain: List<String>,
    ) {
        val resourcesValue = obj.get("resources") ?: return
        if (resourcesValue.isJsonNull) return
        val where = childPath(path, "resources")
        if (!resourcesValue.isJsonPrimitive || !resourcesValue.asJsonPrimitive.isString) {
            problems.error(file, where, name, "resources must be a comma-separated string")
            return
        }
        val text = resourcesValue.asString
        if (text.isBlank()) {
            problems.error(file, where, name, "resources names no history files")
            return
        }
        for (raw in text.split(",")) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                problems.error(file, where, name, "resources contains an empty resource name")
                continue
            }
            resources.loadAndCheck(trimmed, file, where, name, parentDraw, depth, activeChain)
        }
    }

}
