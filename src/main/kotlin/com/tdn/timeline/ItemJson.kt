package com.tdn.timeline

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.tdn.timeline.util.TimeUtilities
import com.tdn.timeline.util.TimelineInstant

/** Shared JSON reading for the legacy and recursive item parsers. */
internal class ItemJson {
    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(Timespan::class.java, TimespanDeserializer())
        .registerTypeAdapter(Approximation::class.java, ApproximationAdapter())
        .create()

    fun parseConfig(obj: JsonObject): TimelineConfig = gson.fromJson(obj, TimelineConfig::class.java)

    fun parseTimespan(obj: JsonObject): Timespan? {
        val el = obj.get("timespan") ?: return null
        if (!el.isJsonObject) return null
        return gson.fromJson(el, Timespan::class.java)
    }

    fun parseInstant(obj: JsonObject, field: String): TimelineInstant? {
        val text = obj.stringOrNull(field) ?: return null
        return TimeUtilities.getInstant(text)
    }
}

internal fun JsonObject.stringOrNull(field: String): String? {
    val v = get(field) ?: return null
    return if (v.isJsonPrimitive && !v.isJsonNull) v.asString else null
}

internal fun JsonObject.arrayOrNull(field: String): JsonArray? {
    val v = get(field) ?: return null
    return if (v.isJsonArray) v.asJsonArray else null
}

internal fun JsonObject.booleanOrDefault(field: String, default: Boolean): Boolean {
    val v = get(field) ?: return default
    if (!v.isJsonPrimitive || v.isJsonNull) return default
    val p = v.asJsonPrimitive
    if (p.isBoolean) return p.asBoolean
    if (p.isString) return p.asString.equals("true", ignoreCase = true)
    return default
}
