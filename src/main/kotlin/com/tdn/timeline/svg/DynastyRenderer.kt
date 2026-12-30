package com.tdn.timeline.svg

import com.tdn.timeline.Dynasty
import com.tdn.timeline.DynastyGroup
import com.tdn.timeline.Person
import com.tdn.timeline.Timeline
import com.tdn.timeline.TimelineEvent
import java.util.Locale

/** Draws dynasty groups, their dynasties, and the people in them with titles, events and fates. */
internal class DynastyRenderer(
    private val timeline: Timeline,
    private val scale: TimelineScale,
    private val cursor: LayoutCursor,
) {
    private val config = timeline.config

    fun drawGroup(group: DynastyGroup, foreground: StringBuilder) {
        cursor.nextPersonYStart = cursor.dynastyStart
        var markYStart = cursor.nextPersonYStart + config.dynastyDiff
        for (dynasty in group.dynasties) {
            if (dynasty.mark) {
                markYStart = cursor.nextPersonYStart + config.dynastyDiff
            }
            drawDynasty(dynasty, foreground, markYStart)
            val lastPerson = lastPersonOf(dynasty)
            cursor.nextPersonYStart = lastPerson.yStart + lastPerson.height + config.lifetimeYDiff
        }
    }

    private fun drawDynasty(dynasty: Dynasty, foreground: StringBuilder, markYStart: Int) {
        println("  adding dynasty $dynasty")
        cursor.dynastyStart = if (dynasty.pageBreak) markYStart else cursor.nextPersonYStart + config.dynastyDiff
        dynasty.yStart = cursor.dynastyStart
        cursor.nextPersonYStart = cursor.dynastyStart
        var headerInstant = dynasty.headerStart
        val textYStart = cursor.nextPersonYStart
        cursor.nextPersonYStart += config.lifetimeYDiff
        for (person in dynasty.people) {
            if (person.pageBreak) {
                cursor.nextPersonYStart = textYStart + config.lifetimeYDiff
            }
            person.yStart = cursor.nextPersonYStart
            if (headerInstant == null) {
                headerInstant = person.getFirstTitleStart() ?: person.getTimespan()!!.start
            }
            drawPerson(person, person.style ?: config.defaultPersonStyle, foreground)
        }
        foreground.append(SvgMarkup.text(dynasty.name!!.uppercase(Locale.getDefault()), scale.xOf(headerInstant), textYStart, "dynasty"))
        cursor.dynastyCount++
    }

    private fun drawPerson(person: Person, styleClass: String?, output: StringBuilder) {
        println("  adding lifetime $person")
        val id = cleanForId(person.name!!)
        val reference = "http://en.wikipedia.org/wiki/$id"
        val span = person.getTimespan()!!
        val adjustment = config.approximateYearPersonAdjustment
        var x = cursor.lastPersonX
        val start = span.start
        if (start != null) {
            x = scale.xOf(TimelineScale.later(start, timeline.getTimespan()!!.start))
        }
        if (span.startApproximate) {
            x -= scale.widthOf(adjustment * 365)
        }
        var duration = span.getDuration(timeline.getTimespan())
        if (span.startApproximate) {
            duration += adjustment * 365
        }
        if (span.endApproximate) {
            duration += adjustment * 365
        }
        val width = scale.widthOf(duration.toInt())
        output.append("<g><a xlink:href=\"$reference\" target=\"_blank\">")
        val height = config.getHeight(person.importance)!!
        output.append(
            SvgMarkup.rectangle(id, x, cursor.nextPersonYStart, width, height, styleClass, TimelineScale.maskName(span.startApproximate, span.endApproximate)),
        )

        person.yStart = cursor.nextPersonYStart
        person.xStart = x
        person.width = width
        person.height = height

        val xOffset = config.getXOffset(person.importance)!!
        var textX = x + xOffset
        if (span.startApproximate) {
            textX += xOffset
        }
        val yOffset = config.getYOffset(person.importance)!!
        output.append("<title>")
        output.append(person.getAnnotation())
        output.append("</title>")
        for (title in person.titles) {
            drawTitle(person, title, title.name, output)
        }
        for (event in person.foregroundEvents) {
            drawTitle(person, event, event.style, output)
        }
        output.append(SvgMarkup.text(person.name!!.uppercase(Locale.getDefault()), textX, cursor.nextPersonYStart + yOffset, person.importance))
        output.append("</a></g>\n")
        if (person.fate != null) {
            output.append("<g><a xlink:href=\"$reference\" target=\"_blank\">")
            output.append(SvgMarkup.rectangle(id, x + width - config.fateWidth, cursor.nextPersonYStart, config.fateWidth, height, "fate", null))
            output.append("<title>")
            output.append(person.fate)
            output.append("</title>")
            output.append("</a></g>\n")
        }
        cursor.nextPersonYStart += height + config.lifetimeYDiff
        if (cursor.maxLifetimeYEnd < cursor.nextPersonYStart) {
            cursor.maxLifetimeYEnd = cursor.nextPersonYStart
        }
        cursor.lastPersonX = x + width
        cursor.peopleCount++
    }

    private fun drawTitle(person: Person, title: TimelineEvent, style: String?, output: StringBuilder) {
        val span = title.getTimespan()!!
        val adjustment = config.approximateYearTitleAdjustment
        var x = cursor.lastPersonX
        val start = span.start
        if (start != null) {
            x = scale.xOf(TimelineScale.later(start, timeline.getTimespan()!!.start))
        }
        if (span.startApproximate) {
            x -= scale.widthOf(adjustment * 365)
        }
        var duration = span.getDuration(timeline.getTimespan())
        if (span.startApproximate) {
            duration += adjustment * 365
        }
        if (span.endApproximate) {
            duration += adjustment * 365
        }
        val width = scale.widthOf(duration.toInt())
        val height = config.getHeight(person.importance)!!
        output.append("<g>")
        output.append(SvgMarkup.rectangle(null, x, cursor.nextPersonYStart, width, height, style, TimelineScale.maskName(span.startApproximate, span.endApproximate)))
        output.append("<title>")
        output.append(title.getAnnotation())
        output.append("</title>")
        output.append("</g>\n")
    }

    companion object {
        /** The person drawn lowest in the dynasty. Fails with NoSuchElementException if the dynasty has no people. */
        fun lastPersonOf(dynasty: Dynasty): Person =
            dynasty.people.maxWithOrNull(compareBy { it.yStart }) ?: throw NoSuchElementException("No value present")

        private fun cleanForId(input: String): String = input
            .replace(" ", "_")
            .replace("á", "a")
            .replace("é", "e")
            .replace("è", "e")
            .replace("É", "E")
            .replace("ñ", "n")
            .replace("ú", "u")
            .replace("&#9792;", "")
    }
}
