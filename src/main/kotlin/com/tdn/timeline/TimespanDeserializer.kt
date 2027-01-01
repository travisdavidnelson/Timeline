package com.tdn.timeline

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.tdn.timeline.util.TimeUtilities
import com.tdn.timeline.validation.hasValue
import java.lang.reflect.Type

/** Reads a [Timespan] from its JSON object. */
class TimespanDeserializer : JsonDeserializer<Timespan> {

    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Timespan {
        val jsonData = json.asJsonObject
        val result = Timespan()
        // A field written as null is treated as absent, as validation does.
        if (jsonData.hasValue("start")) {
            result.start = TimeUtilities.getInstant(jsonData.get("start").asString)
        }
        if (jsonData.hasValue("end")) {
            val endString = jsonData.get("end").asString
            if (endString.isNotEmpty()) {
                result.setEnd(TimeUtilities.getInstant(endString))
            }
        }
        if (jsonData.hasValue("duration")) {
            result.durationDays = parseDurationInDays(jsonData.get("duration").asString)
        }
        result.startApproximation = approximation(jsonData, ApproximationBoundary.START, result, context)
        result.endApproximation = approximation(jsonData, ApproximationBoundary.END, result, context)
        if (result.start == null && result.getEnd() == null && result.getDuration() > 0) {
            // A duration with no dates is wholly uncertain unless an end is explicitly specified.
            if (!jsonData.hasValue("startApproximate")) {
                result.startApproximation = Approximation.Default
            }
            if (!jsonData.hasValue("endApproximate")) {
                result.endApproximation = Approximation.Default
            }
        }
        return result
    }

    private fun approximation(
        jsonData: JsonObject,
        boundary: ApproximationBoundary,
        span: Timespan,
        context: JsonDeserializationContext,
    ): Approximation {
        val value = jsonData.get(boundary.field) ?: return Approximation.Exact
        if (value.isJsonNull) return Approximation.Exact
        if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
            val text = value.asString
            if (text.trim() != "true" && text.trim() != "false") {
                val resolved = ApproximationValues.resolve(boundary, text, span)
                return resolved.approximation ?: throw JsonParseException(resolved.problem)
            }
        }
        return context.deserialize(value, Approximation::class.java)
    }

    companion object {
        internal fun parseDurationInDays(duration: String): Long {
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
}
