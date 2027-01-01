package com.tdn.timeline

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import java.lang.reflect.Type

/**
 * Reads an [Approximation] from JSON without the context of its timespan.
 *
 * [TimespanDeserializer] reads duration and date strings itself, because a date needs the
 * start or end it refers to. This adapter reads booleans and durations.
 * Validation reports bad values before drawing. This adapter still rejects them, so a
 * value that skipped validation cannot silently become an approximation.
 */
class ApproximationAdapter : JsonDeserializer<Approximation> {
    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Approximation {
        if (!json.isJsonPrimitive) {
            throw JsonParseException("approximation must be " + ApproximationValues.ACCEPTED)
        }
        val primitive = json.asJsonPrimitive
        if (primitive.isBoolean) {
            return if (primitive.asBoolean) Approximation.Default else Approximation.Exact
        }
        if (primitive.isString) {
            val text = primitive.asString
            when (text.trim()) {
                "true" -> return Approximation.Default
                "false" -> return Approximation.Exact
            }
            val days = Approximation.parseDurationDays(text)
                ?: throw JsonParseException("approximation \"$text\" is not " + ApproximationValues.ACCEPTED)
            return Approximation.Duration(days, text.trim())
        }
        throw JsonParseException("approximation must be " + ApproximationValues.ACCEPTED)
    }
}
