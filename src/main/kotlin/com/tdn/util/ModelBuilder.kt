package com.tdn.util

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.tdn.timeline.Approximation
import com.tdn.timeline.ApproximationAdapter
import com.tdn.timeline.TimelineItem
import com.tdn.timeline.TimelineItemParser
import com.tdn.timeline.Timespan
import com.tdn.timeline.TimespanDeserializer
import java.io.File
import java.io.InputStreamReader
import java.lang.reflect.Type

/** Reads model objects from JSON, using [TimespanDeserializer], [ApproximationAdapter] and [TimelineItemParser]. */
class ModelBuilder<T> {

    /**
     * Loads a JSON resource from the classpath.
     * Throws [NullPointerException] if [resourceName] is not found.
     */
    fun deserialize(type: Class<T>, resourceName: String): T? {
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(resourceName)
        return InputStreamReader(stream).use { reader -> gson().fromJson(reader, type) }
    }

    fun deserialize(type: Class<T>, file: File): T? =
        file.reader().use { reader -> gson().fromJson(reader, type) }

    fun fromString(type: Class<T>, json: String): T? =
        gson().fromJson(json, type)

    private fun gson(): Gson = GsonBuilder()
        .registerTypeAdapter(Timespan::class.java, TimespanDeserializer())
        .registerTypeAdapter(Approximation::class.java, ApproximationAdapter())
        .registerTypeAdapter(TimelineItem::class.java, TimelineItemAdapter())
        .create()

    private class TimelineItemAdapter : JsonDeserializer<TimelineItem> {
        override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): TimelineItem {
            if (!json.isJsonObject) return TimelineItem()
            val obj = json.asJsonObject
            val parser = TimelineItemParser()
            return if (obj.has("config") || obj.has("channels") || obj.has("author")) {
                parser.parseTimeline(obj)
            } else if (obj.has("dynastyGroups") || obj.has("stackable")) {
                parser.parseHistory(obj)
            } else {
                parser.parseTimeline(obj)
            }
        }
    }
}
