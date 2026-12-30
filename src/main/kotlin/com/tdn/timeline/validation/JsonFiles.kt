package com.tdn.timeline.validation

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import java.io.File
import java.io.IOException

/** Reads and parses JSON files, reporting read and syntax problems. */
internal class JsonFiles(private val problems: ProblemCollector) {

    fun readFile(file: File): String? =
        try {
            file.readText()
        } catch (e: IOException) {
            problems.error(file.path, "", null, "the file could not be read: ${e.message}")
            null
        }

    fun parse(text: String, file: String): JsonElement? =
        try {
            val element = JsonParser.parseString(text)
            if (element.isJsonNull) {
                problems.error(file, "", null, "the file contains only null")
                null
            } else {
                element
            }
        } catch (e: JsonSyntaxException) {
            problems.error(file, "", null, "the file is not valid JSON: ${rootMessage(e)}")
            null
        }

    companion object {
        fun rootMessage(e: Throwable): String {
            var cause: Throwable = e
            while (true) {
                val next = cause.cause ?: break
                if (next === cause) break
                cause = next
            }
            return cause.message ?: cause.javaClass.simpleName
        }
    }
}
