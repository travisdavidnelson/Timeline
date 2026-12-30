package com.tdn.timeline

import com.tdn.timeline.util.TimeUtilities
import com.tdn.util.ModelBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {

    private fun <T> read(type: Class<T>, json: String): T = ModelBuilder<T>().fromString(type, json)!!

    @Test
    fun missingFieldsKeepTheirDefaults() {
        val timeline = read(Timeline::class.java, "{}")
        assertEquals("Travis David Nelson", timeline.author)
        assertNotNull(timeline.config)
        assertTrue(timeline.channels.isEmpty())
        assertTrue(timeline.backgroundEvents.isEmpty())
        assertNull(timeline.name)
        assertNull(timeline.id)
        assertNull(timeline.getTimespan())
        assertEquals(100, timeline.config.majorTickYears)
        assertEquals(10, timeline.config.minorTickYears)
        assertEquals(10, timeline.config.topYearOffset)
        assertEquals(40, timeline.config.bottomYearOffset)
        assertEquals(0, timeline.config.pixelsPerYear)
        assertTrue(timeline.config.importanceHeights.isEmpty())

        val person = read(Person::class.java, "{}")
        assertEquals(Person.MINOR, person.importance)
        assertTrue(person.titles.isEmpty())
        assertTrue(person.foregroundEvents.isEmpty())
        assertNull(person.fate)

        assertTrue(read(Dynasty::class.java, "{}").people.isEmpty())
        assertTrue(read(DynastyGroup::class.java, "{}").dynasties.isEmpty())
        assertTrue(read(DynastyGroup::class.java, "{}").pageBreak)
        assertFalse(read(Dynasty::class.java, "{}").pageBreak)
        assertTrue(read(History::class.java, "{}").dynastyGroups.isEmpty())
        assertFalse(read(History::class.java, "{}").stackable)
    }

    @Test
    fun readsTimelineFields() {
        val timeline = read(
            Timeline::class.java,
            """{"name": "T", "author": "A", "timespan": {"start": "10", "end": "20"},
               "config": {"xStart": 15, "pixelsPerYear": 3},
               "channels": [{"name": "C", "resources": "r1,r2"}]}""",
        )
        assertEquals("T", timeline.name)
        assertEquals("A", timeline.author)
        assertEquals(15, timeline.config.horizontalStart)
        assertEquals(3, timeline.config.pixelsPerYear)
        assertEquals(1, timeline.channels.size)
        assertEquals("C r1,r2", timeline.channels[0].toString())
        assertEquals("r1,r2", timeline.channels[0].resources)
        assertEquals("T (10 - 20)", timeline.toString())
    }

    @Test
    fun readsHistoryStructure() {
        val history = read(
            History::class.java,
            """{"stackable": true, "backgroundEvents": [{"name": "B"}],
               "dynastyGroups": [{"name": "G", "pageBreak": false, "dynasties": [
                 {"name": "D", "mark": true, "people": [{"name": "P", "importance": "major", "fate": "F",
                   "titles": [{"name": "king"}], "foregroundEvents": [{"name": "battle", "style": "war"}]}]}]}]}""",
        )
        assertTrue(history.stackable)
        assertEquals("B", history.backgroundEvents[0].name)
        val group = history.dynastyGroups[0]
        assertFalse(group.pageBreak)
        val dynasty = group.dynasties[0]
        assertTrue(dynasty.mark)
        val person = dynasty.people[0]
        assertEquals("major", person.importance)
        assertEquals("F", person.fate)
        assertEquals("king", person.titles[0].name)
        assertEquals("war", person.foregroundEvents[0].style)
        assertSame(person, dynasty.getFirstPerson())
    }

    @Test
    fun questionableLegacyFieldIsIgnored() {
        val timeline = read(Timeline::class.java, """{"politicalDynastyGroups": [{"name": "G"}]}""")
        assertTrue(timeline.backgroundEvents.isEmpty())
    }

    @Test
    fun annotationIsAppendedToTheDescription() {
        val event = read(TimelineEvent::class.java, """{"name": "E", "timespan": {"start": "5"}, "annotation": "note"}""")
        assertEquals("E (5) note", event.getAnnotation())
        event.annotationText = null
        assertEquals("E (5)", event.getAnnotation())
        assertEquals("E (5)", event.toString())
        val unnamed = TimelineEvent()
        assertEquals("null", unnamed.toString())
    }

    @Test
    fun layoutFieldsAreNotReadFromJson() {
        val event = read(TimelineEvent::class.java, """{"name": "E"}""")
        event.xStart = 1
        event.yStart = 2
        event.width = 3
        event.height = 4
        assertEquals(1, event.xStart)
        assertEquals(2, event.yStart)
        assertEquals(3, event.width)
        assertEquals(4, event.height)
        event.style = "s"
        assertEquals("s", event.style)
        event.mark = true
        event.pageBreak = true
        assertTrue(event.mark)
        assertTrue(event.pageBreak)
        event.backgroundEvents = mutableListOf(TimelineEvent())
        assertEquals(1, event.backgroundEvents.size)
    }

    @Test
    fun dynastyHeaderAndGroupAccessors() {
        val dynasty = Dynasty()
        assertNull(dynasty.getFirstPerson())
        dynasty.headerStart = TimeUtilities.getInstant(10)
        assertEquals(TimeUtilities.getInstant(10), dynasty.headerStart)
        dynasty.people = mutableListOf(Person(), Person())
        assertSame(dynasty.people[0], dynasty.getFirstPerson())
        val group = DynastyGroup()
        group.dynasties = mutableListOf(dynasty)
        assertEquals(1, group.dynasties.size)
        val history = History()
        history.stackable = true
        history.dynastyGroups = mutableListOf(group)
        assertTrue(history.stackable)
        assertEquals(1, history.dynastyGroups.size)
        val channel = Channel()
        channel.name = "n"
        channel.resources = "r"
        assertEquals("n r", channel.toString())
        val timeline = Timeline()
        timeline.id = "id"
        timeline.author = null
        timeline.channels = mutableListOf(channel)
        timeline.config = TimelineConfig()
        assertEquals("id", timeline.id)
        assertNull(timeline.author)
        assertEquals(1, timeline.channels.size)
    }

    private fun event(start: String?, end: String?): TimelineEvent = TimelineEvent().apply {
        setTimespan(Timespan().apply {
            this.start = start?.let { TimeUtilities.getInstant(it) }
            setEnd(end?.let { TimeUtilities.getInstant(it) })
        })
    }

    @Test
    fun personTimespanIsInferredFromTitlesAndEvents() {
        val person = Person()
        person.titles = mutableListOf(event("100", "150"), event("120", "180"))
        person.foregroundEvents = mutableListOf(event("90", "110"))
        val span = person.getTimespan()!!
        assertEquals(TimeUtilities.getInstant("90"), span.start)
        assertEquals(TimeUtilities.getInstant("180"), span.getEnd())
        assertSame(span, person.getTimespan())
    }

    @Test
    fun personTimespanGivenExplicitlyIsKept() {
        val person = Person()
        val given = Timespan().apply { start = TimeUtilities.getInstant("1") }
        person.setTimespan(given)
        person.titles = mutableListOf(event("100", "150"))
        assertSame(given, person.getTimespan())
    }

    @Test
    fun personWithoutTitlesOrEventsGetsAnEmptyInferredTimespan() {
        val span = Person().getTimespan()!!
        assertNull(span.start)
        assertNull(span.getEnd())
        assertEquals(0, span.durationDays)
    }

    @Test
    fun firstTitleStartComesFromTheFirstTitle() {
        val person = Person()
        assertNull(person.getFirstTitleStart())
        person.titles = mutableListOf(event("100", "150"))
        assertEquals(TimeUtilities.getInstant("100"), person.getFirstTitleStart())
        person.foregroundEvents = mutableListOf()
        person.fate = "f"
        assertEquals("f", person.fate)
        person.importance = Person.PETTY
        assertEquals("petty", person.importance)
        assertEquals("transformational", Person.TRANSFORMATIONAL)
        assertEquals("major", Person.MAJOR)
        assertEquals("semimajor", Person.SEMI_MAJOR)
    }
}
