package me.tewodros.vibecalendaralarm.alarm

import me.tewodros.vibecalendaralarm.data.Occurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPlannerTest {

    private val now = 1_700_000_000_000L

    private fun occurrence(
        eventId: Long = 1,
        begin: Long = now + 60 * MINUTE_MS,
        reminders: List<Int> = emptyList(),
        allDay: Boolean = false,
    ) = Occurrence(
        eventId = eventId,
        title = "Event $eventId",
        begin = begin,
        end = begin + 30 * MINUTE_MS,
        allDay = allDay,
        calendarId = 1,
        calendarName = "Cal",
        color = 0,
        location = null,
        reminderMinutes = reminders,
    )

    private val both = ReminderRules(useCalendarReminders = true, extraReminderMinutes = 1)

    @Test
    fun `extra reminder is merged with calendar reminders without duplicates`() {
        val triggers = ReminderPlanner.triggers(listOf(occurrence(reminders = listOf(10, 1))), both)
        assertEquals(listOf(1, 10), triggers.map { it.minutesBefore })
    }

    @Test
    fun `calendar reminders can be ignored`() {
        val rules = ReminderRules(useCalendarReminders = false, extraReminderMinutes = 5)
        val triggers = ReminderPlanner.triggers(listOf(occurrence(reminders = listOf(10))), rules)
        assertEquals(listOf(5), triggers.map { it.minutesBefore })
    }

    @Test
    fun `all-day events get no extra reminder`() {
        val triggers = ReminderPlanner.triggers(listOf(occurrence(allDay = true, reminders = listOf(900))), both)
        assertEquals(listOf(900), triggers.map { it.minutesBefore })
    }

    @Test
    fun `each occurrence of a recurring event gets its own triggers`() {
        val daily = (0..2).map { occurrence(eventId = 7, begin = now + it * 24 * 60 * MINUTE_MS + MINUTE_MS * 30) }
        val triggers = ReminderPlanner.triggers(daily, both)
        assertEquals(3, triggers.map { it.key }.toSet().size)
    }

    @Test
    fun `next time is the earliest future trigger`() {
        val triggers = ReminderPlanner.triggers(
            listOf(occurrence(begin = now + 60 * MINUTE_MS), occurrence(eventId = 2, begin = now + 20 * MINUTE_MS)),
            both,
        )
        val plan = ReminderPlanner.plan(triggers, emptySet(), now)
        assertEquals(now + 19 * MINUTE_MS, plan.nextTime)
        assertTrue(plan.due.isEmpty())
    }

    @Test
    fun `trigger at its time is due once and not again after being handled`() {
        val triggers = ReminderPlanner.triggers(listOf(occurrence(begin = now + MINUTE_MS)), both)
        val first = ReminderPlanner.plan(triggers, emptySet(), now)
        assertEquals(1, first.due.size)
        val second = ReminderPlanner.plan(triggers, first.due.map { it.key }.toSet(), now)
        assertTrue(second.due.isEmpty())
        assertNull(second.nextTime)
    }

    @Test
    fun `missed reminder still rings while the event has not started`() {
        // Phone was off when the 60-minute reminder was due; the event is 10 minutes away.
        val triggers = ReminderPlanner.triggers(
            listOf(occurrence(begin = now + 10 * MINUTE_MS, reminders = listOf(60))),
            ReminderRules(useCalendarReminders = true, extraReminderMinutes = null),
        )
        val plan = ReminderPlanner.plan(triggers, emptySet(), now)
        assertEquals(1, plan.due.size)
    }

    @Test
    fun `long-missed reminder of an event in progress is skipped silently`() {
        val triggers = ReminderPlanner.triggers(listOf(occurrence(begin = now - 20 * MINUTE_MS)), both)
        val plan = ReminderPlanner.plan(triggers, emptySet(), now)
        assertTrue(plan.due.isEmpty())
        assertEquals(1, plan.stale.size)
    }

    @Test
    fun `recently missed reminder of a started event still rings`() {
        val triggers = ReminderPlanner.triggers(listOf(occurrence(begin = now - 2 * MINUTE_MS)), both)
        val plan = ReminderPlanner.plan(triggers, emptySet(), now)
        assertEquals(1, plan.due.size)
    }
}
