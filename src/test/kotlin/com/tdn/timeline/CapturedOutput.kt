package com.tdn.timeline

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets

/** Captures standard output and standard error while [block] runs. */
class CapturedOutput(val out: String, val err: String)

fun captureOutput(block: () -> Unit): CapturedOutput {
    val originalOut = System.out
    val originalErr = System.err
    val out = ByteArrayOutputStream()
    val err = ByteArrayOutputStream()
    try {
        System.setOut(PrintStream(out, true, StandardCharsets.UTF_8.name()))
        System.setErr(PrintStream(err, true, StandardCharsets.UTF_8.name()))
        block()
    } finally {
        System.out.flush()
        System.err.flush()
        System.setOut(originalOut)
        System.setErr(originalErr)
    }
    return CapturedOutput(out.toString(StandardCharsets.UTF_8.name()), err.toString(StandardCharsets.UTF_8.name()))
}
