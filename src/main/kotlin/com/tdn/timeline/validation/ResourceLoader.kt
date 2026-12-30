package com.tdn.timeline.validation

import com.google.gson.JsonObject
import com.tdn.timeline.DrawKind
import java.io.File
import java.io.IOException

/**
 * Loads history files named by resources from [historyFolder], the history folder of the timeline root,
 * and sends each one to the checks for its format. Files are read on every run, so edits need no rebuild.
 * There is no fallback to copies bundled in the jar.
 *
 * A file already on the current path is a cycle and is reported with that chain.
 * Nesting deeper than [ProjectValidator.MAX_DEPTH] is rejected. A file's own errors are
 * reported once, even when several items refer to it.
 */
internal class ResourceLoader(
    private val state: ValidationState,
    private val files: JsonFiles,
    private val historyFolder: File,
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

        fun fail(message: String): JsonObject? {
            state.failedResources.add(resource)
            problems.error(resourceName, "", subject, message)
            return null
        }

        if (resource == "." || resource == ".." || resource.any { it == '/' || it == '\\' || it == ':' || it.isISOControl() }) {
            return fail("resource \"$resource\" is not allowed: a resource must name a file directly inside the history folder")
        }
        val file = File(historyFolder, "$resource.json")
        val location = file.absoluteFile.toPath().normalize()
        val text = try {
            val inside = file.canonicalFile.parentFile == historyFolder.canonicalFile
            when {
                !inside -> {
                    fail("resource \"$resource\" is not allowed: $location points outside the history folder")
                    return null
                }
                !file.isFile -> {
                    fail("the history file is missing (named by channel resource \"$resource\"); looked for $location")
                    return null
                }
                else -> file.readBytes().toString(Charsets.UTF_8)
            }
        } catch (e: IOException) {
            return fail("the history file could not be read from $location: ${e.message}")
        }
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
