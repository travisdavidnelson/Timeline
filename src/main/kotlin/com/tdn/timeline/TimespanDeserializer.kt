package com.tdn.timeline

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.tdn.timeline.util.TimeUtilities
import java.lang.reflect.Type

/** Reads a [Timespan] from its JSON object. */
class TimespanDeserializer : JsonDeserializer<Timespan> {

    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Timespan {
        val jsonData = json.asJsonObject
        val result = Timespan()
        if (jsonData.has("start")) {
            result.start = TimeUtilities.getInstant(jsonData.get("start").asString)
        }
        if (jsonData.has("end")) {
            val endString = jsonData.get("end").asString
            if (endString.isNotEmpty()) {
                result.setEnd(TimeUtilities.getInstant(endString))
            }
        }
        if (jsonData.has("duration")) {
            result.durationDays = parseDurationInDays(jsonData.get("duration").asString)
        }
        // Presence alone marks an end as approximate, even when the value is false.
        result.startApproximate = jsonData.has("startApproximate")
        result.endApproximate = jsonData.has("endApproximate")
        if (result.start == null && result.getEnd() == null && result.getDuration() > 0) {
            result.startApproximate = true
            result.endApproximate = true
        }
        return result
    }

    private fun parseDurationInDays(duration: String): Long {
        val amount = { duration.substring(0, duration.length - 1).toLong() }
        return when {
            duration.contains("y") -> Math.round(amount() * 365.25)
            duration.contains("m") -> amount() * 30
            duration.contains("w") -> amount() * 7
            duration.contains("d") -> amount()
            else -> 0
        }
    }
}
