package com.tdn.timeline.validation

import com.google.gson.JsonObject

/** Checks the timeline config and reports importance levels that bars use but the config does not define. */
internal class ConfigChecks(
    private val state: ValidationState,
    private val timespans: TimespanChecks,
) {
    private val problems = state.problems
    private val fileName = state.fileName

    fun checkConfig(config: JsonObject) {
        state.fields.unknownFields(config, FormatKeys.CONFIG, fileName, "config", null, JsonFormat.LEGACY)
        timespans.checkDefaultApproximation(config)
        for (mapName in IMPORTANCE_MAPS) {
            val m = config.get(mapName)
            if (m == null || m.isJsonNull) {
                problems.error(fileName, "config.$mapName", null, "the config has no $mapName")
            } else if (!m.isJsonObject) {
                problems.error(fileName, "config.$mapName", null, "$mapName must be a JSON object")
            }
        }
    }

    fun reportMissingImportanceSettings() {
        for ((importance, uses) in state.importanceUses) {
            val missing = IMPORTANCE_MAPS.filter { mapName -> importanceKeys(mapName)?.let { importance !in it } ?: false }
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

    private fun importanceKeys(mapName: String): Set<String>? {
        val config = state.timelineConfig ?: return null
        val m = config.get(mapName)
        if (m == null || !m.isJsonObject) return null
        return m.asJsonObject.keySet()
    }

    private companion object {
        val IMPORTANCE_MAPS = listOf("importanceHeights", "importanceYOffsets", "importanceXOffsets")
    }
}
