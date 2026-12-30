package com.tdn.timeline

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Parses recursive-format items. The role of an item comes from `draw`, or from its dates
 * and its parent when `draw` is omitted. History files named by `resources` are loaded
 * through [loadHistory], which may return a legacy history.
 */
internal class RecursiveItemParser(
    private val json: ItemJson,
    private val resourceLoader: (String) -> JsonObject?,
    private val loadHistory: (JsonObject) -> TimelineItem,
) {
    fun parseHistoryRoot(obj: JsonObject): TimelineItem {
        val explicitDraw = obj.stringOrNull("draw")?.let { DrawKind.fromJson(it) }
        val draw = explicitDraw ?: DrawKind.GROUP
        val fromResources = parseResources(obj.stringOrNull("resources"))
        val inline = parseChildren(obj.arrayOrNull("children"), parentDraw = draw)
        return TimelineItem(
            name = obj.stringOrNull("name"),
            timespan = json.parseTimespan(obj),
            annotation = obj.stringOrNull("annotation"),
            style = obj.stringOrNull("style"),
            draw = draw,
            importance = obj.stringOrNull("importance"),
            fate = obj.stringOrNull("fate"),
            headerStart = json.parseInstant(obj, "headerStart"),
            align = obj.stringOrNull("align")?.let { ItemAlign.fromJson(it) },
            resources = obj.stringOrNull("resources"),
            children = fromResources + inline,
            backgroundEvents = parseBackgrounds(obj.arrayOrNull("backgroundEvents")),
        )
    }

    fun parseChildren(array: JsonArray?, parentDraw: DrawKind?): List<TimelineItem> {
        if (array == null) return emptyList()
        return array.mapNotNull { el ->
            if (el.isJsonObject) parseItem(el.asJsonObject, parentDraw) else null
        }
    }

    private fun parseItem(obj: JsonObject, parentDraw: DrawKind?): TimelineItem {
        val explicitDraw = obj.stringOrNull("draw")?.let { DrawKind.fromJson(it) }
        val timespan = json.parseTimespan(obj)
        val resolvedDraw = when {
            explicitDraw != null -> explicitDraw
            parentDraw == DrawKind.BAR || parentDraw == DrawKind.OVERLAY -> DrawKind.OVERLAY
            timespan != null -> DrawKind.BAR
            else -> DrawKind.HEADING
        }
        val fromResources = parseResources(obj.stringOrNull("resources"))
        val inline = parseChildren(obj.arrayOrNull("children"), parentDraw = resolvedDraw)
        return TimelineItem(
            name = obj.stringOrNull("name"),
            timespan = timespan,
            annotation = obj.stringOrNull("annotation"),
            style = obj.stringOrNull("style"),
            draw = explicitDraw,
            importance = obj.stringOrNull("importance"),
            fate = obj.stringOrNull("fate"),
            headerStart = json.parseInstant(obj, "headerStart"),
            align = obj.stringOrNull("align")?.let { ItemAlign.fromJson(it) },
            resources = obj.stringOrNull("resources"),
            children = fromResources + inline,
            backgroundEvents = parseBackgrounds(obj.arrayOrNull("backgroundEvents")),
        )
    }

    private fun parseBackgrounds(array: JsonArray?): List<TimelineItem> {
        if (array == null) return emptyList()
        return array.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            TimelineItem(
                name = obj.stringOrNull("name"),
                timespan = json.parseTimespan(obj),
                annotation = obj.stringOrNull("annotation"),
                style = obj.stringOrNull("style"),
                draw = DrawKind.BACKGROUND,
            )
        }
    }

    fun parseResources(resources: String?): List<TimelineItem> {
        if (resources.isNullOrBlank()) return emptyList()
        val result = ArrayList<TimelineItem>()
        for (raw in resources.split(",")) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            val loaded = resourceLoader(name) ?: continue
            result.add(loadHistory(loaded))
        }
        return result
    }
}
