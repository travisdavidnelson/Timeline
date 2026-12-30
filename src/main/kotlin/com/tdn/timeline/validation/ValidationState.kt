package com.tdn.timeline.validation

import com.google.gson.JsonObject

/** Mutable state shared by the checks for one project. */
internal class ValidationState(val fileName: String) {
    val problems = ProblemCollector()
    val fields = JsonFields(problems)

    /** Parsed history files, keyed by resource name, in the order they were first loaded. */
    val parsedResources = LinkedHashMap<String, JsonObject>()
    val validatedResources = HashSet<String>()
    val failedResources = HashSet<String>()

    /** The root timeline's config, when it is a JSON object. */
    var timelineConfig: JsonObject? = null

    var expandedItems = 0
    var itemLimitReported = false

    /** Where each importance level is used, so missing settings can be reported once per level. */
    val importanceUses = LinkedHashMap<String, MutableList<ImportanceUse>>()

    class ImportanceUse(val file: String, val name: String?)

    /**
     * Counts one item of the expanded tree. Returns false once the tree is too large;
     * the error is reported only the first time.
     */
    fun recordExpandedItem(file: String, path: String, name: String?): Boolean {
        expandedItems++
        if (expandedItems > ProjectValidator.MAX_ITEMS) {
            if (!itemLimitReported) {
                itemLimitReported = true
                problems.error(file, path, name, "expanded timeline exceeds the maximum of ${ProjectValidator.MAX_ITEMS} items")
            }
            return false
        }
        return true
    }

    /** Records which importance level a bar uses; missing settings are reported at the end. */
    fun recordImportance(obj: JsonObject, file: String, name: String?) {
        val importance = obj.stringOrNull("importance") ?: com.tdn.timeline.TimelineItem.MINOR
        importanceUses.getOrPut(importance) { ArrayList() }.add(ImportanceUse(file, name))
    }
}
