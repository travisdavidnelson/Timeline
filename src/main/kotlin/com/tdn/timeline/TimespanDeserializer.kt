package com.tdn.timeline

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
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
        result.startApproximation = approximation(jsonData, "startApproximate", context)
        result.endApproximation = approximation(jsonData, "endApproximate", context)
        if (result.start == null && result.getEnd() == null && result.getDuration() > 0) {
            // A duration with no dates is wholly uncertain unless an end is explicitly specified.
            if (!jsonData.has("startApproximate") || jsonData.get("startApproximate").isJsonNull) {
                result.startApproximation = Approximation.Default
            }
            if (!jsonData.has("endApproximate") || jsonData.get("endApproximate").isJsonNull) {
                result.endApproximation = Approximation.Default
            }
        }
        return result
    }

    private fun approximation(jsonData: JsonObject, field: String, context: JsonDeserializationContext): Approximation {
        val value = jsonData.get(field) ?: return Approximation.Exact
        if (value.isJsonNull) return Approximation.Exact
        return context.deserialize(value, Approximation::class.java)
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
