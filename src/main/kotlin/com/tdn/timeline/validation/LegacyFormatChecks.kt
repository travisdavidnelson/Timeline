package com.tdn.timeline.validation

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * Checks legacy-format files: channels of the root timeline, and history files with
 * dynasty groups, dynasties, people and their events. Messages match the original validator.
 */
internal class LegacyFormatChecks(
    private val state: ValidationState,
    private val timespans: TimespanChecks,
    private val resources: ResourceLoader,
) {
    private val problems = state.problems
    private val fields = state.fields
    private val fileName = state.fileName

    fun checkChannels(obj: JsonObject) {
        val channels = obj.get("channels")
        if (channels != null && !channels.isJsonNull) {
            if (!channels.isJsonArray) {
                problems.error(fileName, "channels", null, "channels must be a JSON array")
            } else {
                channels.asJsonArray.forEachIndexed { i, c -> checkChannel(c, i) }
            }
        }
    }

    fun checkBackgroundEvents(obj: JsonObject) {
        checkEvents(obj, "backgroundEvents", fileName, "", EventKind.BACKGROUND)
    }

    fun checkHistory(obj: JsonObject, file: String) {
        val name = obj.stringOrNull("name")
        fields.rejectRecursiveKeys(obj, file, "", name)
        fields.unknownFields(obj, FormatKeys.HISTORY, file, "", name, JsonFormat.LEGACY)
        if (obj.has("timespan")) timespans.checkTimespanObject(obj, file, "", name, SpanUse.OTHER)
        checkEvents(obj, "backgroundEvents", file, "", EventKind.BACKGROUND)
        val groups = obj.get("dynastyGroups")
        if (groups != null && !groups.isJsonNull) {
            if (!groups.isJsonArray) {
                problems.error(file, "dynastyGroups", null, "dynastyGroups must be a JSON array")
            } else {
                groups.asJsonArray.forEachIndexed { i, g -> checkGroup(g, file, "dynastyGroups[$i]") }
            }
        }
    }

    private fun checkChannel(c: JsonElement, index: Int) {
        val path = "channels[$index]"
        if (!c.isJsonObject) {
            problems.error(fileName, path, null, "a channel must be a JSON object")
            return
        }
        val obj = c.asJsonObject
        val name = obj.stringOrNull("name")
        fields.rejectRecursiveKeys(obj, fileName, path, name)
        fields.unknownFields(obj, FormatKeys.CHANNEL, fileName, path, name, JsonFormat.LEGACY)
        fields.requiredString(obj, "name", fileName, path, name)
        val resourcesValue = obj.get("resources")
        if (resourcesValue == null || resourcesValue.isJsonNull || (resourcesValue.isJsonPrimitive && resourcesValue.asString.isBlank())) {
            problems.error(fileName, "$path.resources", name, "the channel names no history resources")
            return
        }
        if (!resourcesValue.isJsonPrimitive) {
            problems.error(fileName, "$path.resources", name, "resources must be a comma-separated string")
            return
        }
        for (resource in resourcesValue.asString.split(",")) {
            val trimmed = resource.trim()
            resources.loadAndCheck(trimmed, fileName, "$path.resources", name, parentDraw = com.tdn.timeline.DrawKind.SECTION, depth = 1, activeChain = emptyList())
        }
    }

    private fun checkGroup(g: JsonElement, file: String, path: String) {
        if (!g.isJsonObject) {
            problems.error(file, path, null, "a dynasty group must be a JSON object")
            return
        }
        val obj = g.asJsonObject
        val name = obj.stringOrNull("name")
        fields.rejectRecursiveKeys(obj, file, path, name)
        fields.unknownFields(obj, FormatKeys.GROUP, file, path, name, JsonFormat.LEGACY)
        checkEvents(obj, "backgroundEvents", file, path, EventKind.BACKGROUND)
        val dynasties = obj.get("dynasties")
        if (dynasties == null || dynasties.isJsonNull || (dynasties.isJsonArray && dynasties.asJsonArray.size() == 0)) {
            problems.warning(file, path, name, "the dynasty group has no dynasties, so nothing is drawn for it")
            return
        }
        if (!dynasties.isJsonArray) {
            problems.error(file, "$path.dynasties", name, "dynasties must be a JSON array")
            return
        }
        dynasties.asJsonArray.forEachIndexed { i, d -> checkDynasty(d, file, "$path.dynasties[$i]") }
    }

    private fun checkDynasty(d: JsonElement, file: String, path: String) {
        if (!d.isJsonObject) {
            problems.error(file, path, null, "a dynasty must be a JSON object")
            return
        }
        val obj = d.asJsonObject
        val name = obj.stringOrNull("name")
        fields.rejectRecursiveKeys(obj, file, path, name)
        fields.unknownFields(obj, FormatKeys.DYNASTY, file, path, name, JsonFormat.LEGACY)
        fields.requiredString(obj, "name", file, path, name)
        checkEvents(obj, "backgroundEvents", file, path, EventKind.BACKGROUND)
        val header = obj.get("headerStart")
        if (header != null && !header.isJsonNull) timespans.checkDate(header, file, "$path.headerStart", name, "headerStart")
        val people = obj.get("people")
        if (people == null || people.isJsonNull || (people.isJsonArray && people.asJsonArray.size() == 0)) {
            problems.error(file, path, name, "the dynasty has no people")
            return
        }
        if (!people.isJsonArray) {
            problems.error(file, "$path.people", name, "people must be a JSON array")
            return
        }
        people.asJsonArray.forEachIndexed { i, p -> checkPerson(p, file, "$path.people[$i]") }
    }

    private fun checkPerson(p: JsonElement, file: String, path: String) {
        if (!p.isJsonObject) {
            problems.error(file, path, null, "a person must be a JSON object")
            return
        }
        val obj = p.asJsonObject
        val name = obj.stringOrNull("name")
        fields.rejectRecursiveKeys(obj, file, path, name)
        fields.unknownFields(obj, FormatKeys.PERSON, file, path, name, JsonFormat.LEGACY)
        fields.requiredString(obj, "name", file, path, name)
        val titles = obj.get("titles")
        val events = obj.get("foregroundEvents")
        val hasTitles = titles != null && titles.isJsonArray && titles.asJsonArray.size() > 0
        val hasEvents = events != null && events.isJsonArray && events.asJsonArray.size() > 0
        val span = obj.get("timespan")
        if (span == null || span.isJsonNull) {
            if (!hasTitles && !hasEvents) {
                problems.error(file, path, name, "the person has no timespan and no titles or events to infer one from")
            }
        } else {
            timespans.checkTimespanObject(obj, file, path, name, SpanUse.PERSON)
        }
        checkEvents(obj, "titles", file, path, EventKind.TITLE)
        checkEvents(obj, "foregroundEvents", file, path, EventKind.TITLE)
        state.recordImportance(obj, file, name)
    }

    private enum class EventKind { BACKGROUND, TITLE }

    private fun checkEvents(parent: JsonObject, field: String, file: String, parentPath: String, kind: EventKind) {
        val array = parent.get(field) ?: return
        if (array.isJsonNull) return
        val path = childPath(parentPath, field)
        if (!array.isJsonArray) {
            problems.error(file, path, null, "$field must be a JSON array")
            return
        }
        array.asJsonArray.forEachIndexed { i, e ->
            val ep = "$path[$i]"
            if (!e.isJsonObject) {
                problems.error(file, ep, null, "an event must be a JSON object")
                return@forEachIndexed
            }
            val obj = e.asJsonObject
            val name = obj.stringOrNull("name")
            fields.rejectRecursiveKeys(obj, file, ep, name)
            fields.unknownFields(obj, FormatKeys.EVENT, file, ep, name, JsonFormat.LEGACY)
            if (kind == EventKind.BACKGROUND) fields.requiredString(obj, "name", file, ep, name)
            val span = obj.get("timespan")
            if (span == null || span.isJsonNull) {
                problems.error(file, ep, name, "the event has no timespan")
            } else {
                timespans.checkTimespanObject(obj, file, ep, name, SpanUse.OTHER)
            }
        }
    }
}
