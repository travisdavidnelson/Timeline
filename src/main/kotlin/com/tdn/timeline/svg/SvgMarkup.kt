package com.tdn.timeline.svg

/** Writes SVG elements as text, in the exact format the timeline output uses. */
internal object SvgMarkup {

    fun line(x1: Int, y1: Int, x2: Int, y2: Int, styleClass: String): String =
        "\t\t<line x1=\"$x1\" y1=\"$y1\" x2=\"$x2\" y2=\"$y2\" class=\"$styleClass\"/>\n"

    fun horizontalLine(y: Int, x1: Int, x2: Int, styleClass: String): String = line(x1, y, x2, y, styleClass)

    fun verticalLine(x: Int, y1: Int, y2: Int, styleClass: String): String = line(x, y1, x, y2, styleClass)

    fun rectangle(
        id: String?,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        styleClass: String?,
        maskName: String?,
    ): String = buildString {
        append("<rect ")
        if (id != null) {
            append("id=\"").append(id).append("\" ")
        }
        append("x=\"").append(x)
        append("\" y=\"").append(y)
        append("\" width=\"").append(width)
        append("\" height=\"").append(height)
        append("\" class=\"").append(styleClass).append("\"")
        if (maskName != null) {
            append("  mask=\"url(#").append(maskName).append(")\"")
        }
        append("/>")
    }

    fun text(text: String?, x: Int, y: Int, className: String?): String =
        "\n<text x=\"$x\" y=\"$y\" class=\"$className\">$text</text>"
}
