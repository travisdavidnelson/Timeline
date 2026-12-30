package com.tdn.util

import java.io.BufferedReader
import java.io.File
import java.io.FileNotFoundException
import java.io.FileReader
import java.io.IOException

/** Reads text files. */
object FileUtilities {

    /**
     * Reads a file line by line, ending every line with a newline.
     * A missing file is reported on standard error and raises [FileNotFoundException].
     * A read error is printed and the content read so far is returned.
     */
    @JvmStatic
    fun getFileContents(filename: String): String = getFileContents(File(filename))

    @JvmStatic
    fun getFileContents(file: File): String {
        val result = StringBuilder()
        if (!file.exists()) {
            System.err.println("File $file does not exist.")
            throw FileNotFoundException(file.absolutePath)
        }
        try {
            BufferedReader(FileReader(file)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    result.append(line).append("\n")
                    line = reader.readLine()
                }
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }
        return result.toString()
    }
}
