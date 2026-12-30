package com.tdn.timeline.validation

/** Whether a problem stops the project from being generated. */
enum class Severity { ERROR, WARNING }

/**
 * One problem found in the input data.
 *
 * [file] is the file it was found in, [path] is the JSON path inside that file
 * (for example `dynastyGroups[0].dynasties[2].people[7]`), and [subject] names the
 * event, person or dynasty when there is one.
 */
data class Problem(
    val severity: Severity,
    val file: String,
    val path: String,
    val subject: String?,
    val message: String,
) {
    fun format(): String {
        val where = if (path.isEmpty()) file else "$file: $path"
        val named = if (subject != null) " ($subject)" else ""
        val label = if (severity == Severity.ERROR) "ERROR" else "WARNING"
        return "$label $where$named: $message"
    }
}

/** Collects the problems found while checking one project. */
class ProblemCollector {
    private val found = ArrayList<Problem>()

    val problems: List<Problem> get() = found
    val errors: List<Problem> get() = found.filter { it.severity == Severity.ERROR }
    val warnings: List<Problem> get() = found.filter { it.severity == Severity.WARNING }
    val hasErrors: Boolean get() = found.any { it.severity == Severity.ERROR }

    fun error(file: String, path: String, subject: String?, message: String) {
        found.add(Problem(Severity.ERROR, file, path, subject, message))
    }

    fun warning(file: String, path: String, subject: String?, message: String) {
        found.add(Problem(Severity.WARNING, file, path, subject, message))
    }
}
