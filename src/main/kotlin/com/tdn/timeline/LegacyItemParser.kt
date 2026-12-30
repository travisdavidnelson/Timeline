package com.tdn.timeline

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Converts the legacy fixed-level format (channels, histories, dynasty groups, dynasties,
 * people, titles and events) into [TimelineItem] trees tagged with [LegacyLayout], so the
 * legacy layout rules still apply when drawing.
 */
internal class LegacyItemParser(
    private val json: ItemJson,
    private val resourceLoader: (String) -> JsonObject?,
    private val loadHistory: (JsonObject) -> TimelineItem,
) {
    fun parseChannels(array: JsonArray?): List<TimelineItem> {
        if (array == null) return emptyList()
        return array.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            val resources = obj.stringOrNull("resources")
            val loaded = (resources ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { name ->
                resourceLoader(name)?.let { loadHistory(it) }
            }
            TimelineItem(
                name = obj.stringOrNull("name"),
                draw = DrawKind.SECTION,
                resources = resources,
                children = loaded,
                legacy = LegacyLayout(LegacyKind.CHANNEL),
            )
        }
    }

    fun parseHistory(obj: JsonObject): TimelineItem {
        val stackable = obj.booleanOrDefault("stackable", false)
        val groups = obj.arrayOrNull("dynastyGroups")?.mapNotNull { el ->
            if (el.isJsonObject) parseDynastyGroup(el.asJsonObject) else null
        } ?: emptyList()
        return TimelineItem(
            name = obj.stringOrNull("name"),
            timespan = json.parseTimespan(obj),
            annotation = obj.stringOrNull("annotation"),
            style = obj.stringOrNull("style"),
            draw = DrawKind.GROUP,
            children = groups,
            backgroundEvents = parseEvents(obj.arrayOrNull("backgroundEvents"), LegacyKind.BACKGROUND_EVENT),
            legacy = LegacyLayout(LegacyKind.HISTORY, stackable = stackable),
        )
    }

    private fun parseDynastyGroup(obj: JsonObject): TimelineItem {
        val pageBreak = obj.booleanOrDefault("pageBreak", true)
        val dynasties = obj.arrayOrNull("dynasties")?.mapNotNull { el ->
            if (el.isJsonObject) parseDynasty(el.asJsonObject) else null
        } ?: emptyList()
        return TimelineItem(
            name = obj.stringOrNull("name"),
            timespan = json.parseTimespan(obj),
            annotation = obj.stringOrNull("annotation"),
            style = obj.stringOrNull("style"),
            draw = DrawKind.GROUP,
            children = dynasties,
            backgroundEvents = parseEvents(obj.arrayOrNull("backgroundEvents"), LegacyKind.BACKGROUND_EVENT),
            legacy = LegacyLayout(LegacyKind.DYNASTY_GROUP, pageBreak = pageBreak),
        )
    }

    private fun parseDynasty(obj: JsonObject): TimelineItem {
        val mark = obj.booleanOrDefault("mark", false)
        val pageBreak = obj.booleanOrDefault("pageBreak", false)
        val people = obj.arrayOrNull("people")?.mapNotNull { el ->
            if (el.isJsonObject) parsePerson(el.asJsonObject) else null
        } ?: emptyList()
        return TimelineItem(
            name = obj.stringOrNull("name"),
            timespan = json.parseTimespan(obj),
            annotation = obj.stringOrNull("annotation"),
            style = obj.stringOrNull("style"),
            draw = DrawKind.HEADING,
            headerStart = json.parseInstant(obj, "headerStart"),
            children = people,
            backgroundEvents = parseEvents(obj.arrayOrNull("backgroundEvents"), LegacyKind.BACKGROUND_EVENT),
            legacy = LegacyLayout(LegacyKind.DYNASTY, pageBreak = pageBreak, mark = mark),
        )
    }

    private fun parsePerson(obj: JsonObject): TimelineItem {
        val pageBreak = obj.booleanOrDefault("pageBreak", false)
        val titles = parseEvents(obj.arrayOrNull("titles"), LegacyKind.TITLE)
        val foreground = parseEvents(obj.arrayOrNull("foregroundEvents"), LegacyKind.FOREGROUND_EVENT)
        return TimelineItem(
            name = obj.stringOrNull("name"),
            timespan = json.parseTimespan(obj),
            annotation = obj.stringOrNull("annotation"),
            style = obj.stringOrNull("style"),
            draw = DrawKind.BAR,
            importance = obj.stringOrNull("importance") ?: TimelineItem.MINOR,
            fate = obj.stringOrNull("fate"),
            children = titles + foreground,
            backgroundEvents = parseEvents(obj.arrayOrNull("backgroundEvents"), LegacyKind.BACKGROUND_EVENT),
            legacy = LegacyLayout(LegacyKind.PERSON, pageBreak = pageBreak),
        )
    }

    fun parseEvents(array: JsonArray?, kind: LegacyKind): List<TimelineItem> {
        if (array == null) return emptyList()
        return array.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            val name = obj.stringOrNull("name")
            // Legacy titles always use their name as their CSS class, ignoring any style field.
            val style = if (kind == LegacyKind.TITLE) name else obj.stringOrNull("style")
            val draw = if (kind == LegacyKind.BACKGROUND_EVENT) DrawKind.BACKGROUND else DrawKind.OVERLAY
            TimelineItem(
                name = name,
                timespan = json.parseTimespan(obj),
                annotation = obj.stringOrNull("annotation"),
                style = style,
                draw = draw,
                legacy = LegacyLayout(kind),
            )
        }
    }
}
