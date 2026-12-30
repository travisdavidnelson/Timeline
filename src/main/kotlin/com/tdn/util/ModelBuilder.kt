package com.tdn.util

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.tdn.timeline.Approximation
import com.tdn.timeline.ApproximationAdapter
import com.tdn.timeline.Timespan
import com.tdn.timeline.TimespanDeserializer
import java.io.File
import java.io.InputStreamReader

/** Reads model objects from JSON, using [TimespanDeserializer] for timespans and [ApproximationAdapter] for approximations. */
class ModelBuilder<T> {

    /**
     * Reads a classpath resource, such as a history file.
     * A missing resource fails with a NullPointerException, as the stream is null.
     */
    fun deserialize(type: Class<T>, filename: String): T? {
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(filename)
        return InputStreamReader(stream).use { reader -> gson().fromJson(reader, type) }
    }

    fun deserialize(type: Class<T>, file: File): T? = fromString(type, FileUtilities.getFileContents(file))

    fun fromString(type: Class<T>, json: String): T? = gson().fromJson(json, type)

    private fun gson(): Gson = GsonBuilder()
        .registerTypeAdapter(Timespan::class.java, TimespanDeserializer())
        .registerTypeAdapter(Approximation::class.java, ApproximationAdapter())
        .create()
}
