package com.tdn.timeline.validation

import com.google.gson.JsonObject
import com.tdn.timeline.DrawKind

/**
 * Loads history files named by `resources` and sends each one to the checks for its format.
 *
 * A file already on the current path is a cycle and is reported with that chain.
 * Nesting deeper than [ProjectValidator.MAX_DEPTH] is rejected. A file's own errors are
 * reported once, even when several items refer to it.
 */
internal class ResourceLoader(
    private val state: ValidationState,
    private val files: JsonFiles,
    private val checks: () -> HistoryChecks,
) {
    private val problems = state.problems

    fun loadAndCheck(
        resource: String,
        referringFile: String,
        path: String,
        subject: String?,
        parentDraw: DrawKind?,
        depth: Int,
        activeChain: List<String>,
    ) {
        if (resource in activeChain) {
            val start = activeChain.indexOf(resource)
            val chain = (activeChain.subList(start, activeChain.size) + resource).joinToString(" -> ")
            problems.error(referringFile, path, subject, "circular resource reference: $chain")
            return
        }
        if (depth > ProjectValidator.MAX_DEPTH) {
            problems.error(referringFile, path, subject, "nesting exceeds the maximum depth of ${ProjectValidator.MAX_DEPTH}")
            return
        }
        val obj = loadJson(resource, subject) ?: return
        val resourceFile = "history/$resource.json"
        val nextChain = activeChain + resource

        val hasLegacy = FormatKeys.LEGACY_HISTORY.any { obj.has(it) }
        val hasNew = FormatKeys.RECURSIVE.any { obj.has(it) } || obj.has("resources")

        if (hasLegacy && hasNew) {
            if (state.validatedResources.add(resource)) {
                val conflicting = (FormatKeys.RECURSIVE + "resources").filter { obj.has(it) }.joinToString(", ")
                problems.error(resourceFile, "", obj.stringOrNull("name"), "cannot mix legacy and recursive fields ($conflicting) in the same file")
            }
            return
        }

        if (hasNew) {
            val firstTime = state.validatedResources.add(resource)
            checks().recursive.checkHistoryRoot(obj, resourceFile, parentDraw, depth, nextChain, reportOwnErrors = firstTime)
        } else if (state.validatedResources.add(resource)) {
            checks().legacy.checkHistory(obj, resourceFile)
        }
    }

    private fun loadJson(resource: String, subject: String?): JsonObject? {
        state.parsedResources[resource]?.let { return it }
        if (resource in state.failedResources) return null
        val resourceName = "history/$resource.json"
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(resourceName)
        if (stream == null) {
            state.failedResources.add(resource)
            problems.error(resourceName, "", subject, "the history file is missing (named by channel resource \"$resource\")")
            return null
        }
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        val parsed = files.parse(text, resourceName)
        if (parsed == null || !parsed.isJsonObject) {
            state.failedResources.add(resource)
            if (parsed != null) problems.error(resourceName, "", null, "the history file must contain a JSON object")
            return null
        }
        val obj = parsed.asJsonObject
        state.parsedResources[resource] = obj
        return obj
    }
}

/** The checks for the two history-file formats. */
internal class HistoryChecks(
    val legacy: LegacyFormatChecks,
    val recursive: RecursiveFormatChecks,
)
