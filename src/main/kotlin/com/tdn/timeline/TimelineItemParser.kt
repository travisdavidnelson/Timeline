package com.tdn.timeline

import com.google.gson.JsonObject

/**
 * Builds an immutable [TimelineItem] tree from raw JSON objects, supporting both the
 * recursive format and the legacy fixed-level format.
 *
 * Referenced history files are supplied by [resourceLoader]. The validator supplies the
 * objects it already parsed, so a file used more than once is read from the same parsed JSON.
 * Parsing does not modify those objects.
 */
internal class TimelineItemParser(
    private val resourceLoader: (String) -> JsonObject? = { null },
) {
    private val json = ItemJson()
    private val legacy = LegacyItemParser(json, resourceLoader, ::parseHistory)
    private val recursive = RecursiveItemParser(json, resourceLoader, ::parseHistory)

    fun parseTimeline(obj: JsonObject, id: String? = null): TimelineItem {
        val config = obj.get("config")?.takeIf { it.isJsonObject }?.let {
            json.parseConfig(it.asJsonObject)
        } ?: TimelineConfig()
        val author = if (obj.has("author")) obj.stringOrNull("author") else TimelineItem.DEFAULT_AUTHOR
        // Root background events use the legacy event shape in both formats.
        val backgrounds = legacy.parseEvents(obj.arrayOrNull("backgroundEvents"), LegacyKind.BACKGROUND_EVENT)
        val children = if (isLegacyTimeline(obj)) {
            legacy.parseChannels(obj.arrayOrNull("channels"))
        } else {
            val fromResources = recursive.parseResources(obj.stringOrNull("resources"))
            val inline = recursive.parseChildren(obj.arrayOrNull("children"), parentDraw = null)
            fromResources + inline
        }
        return TimelineItem(
            name = obj.stringOrNull("name"),
            timespan = json.parseTimespan(obj),
            annotation = obj.stringOrNull("annotation"),
            style = obj.stringOrNull("style"),
            children = children,
            backgroundEvents = backgrounds,
            id = id,
            author = author,
            config = config,
        )
    }

    fun parseHistory(obj: JsonObject): TimelineItem =
        if (isLegacyHistory(obj)) legacy.parseHistory(obj) else recursive.parseHistoryRoot(obj)

    companion object {
        fun isLegacyTimeline(obj: JsonObject): Boolean =
            obj.has("channels") || (!obj.has("children") && !obj.has("draw") && !obj.has("align") && !obj.has("resources"))

        fun isLegacyHistory(obj: JsonObject): Boolean =
            obj.has("dynastyGroups") || obj.has("stackable") ||
                (!obj.has("children") && !obj.has("draw") && !obj.has("align") && !obj.has("resources"))
    }
}
