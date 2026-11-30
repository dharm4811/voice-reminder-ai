package com.dharmadev.voicereminder.parse

import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.parse.TimeResolution.AmbiguousMeridiem
import com.dharmadev.voicereminder.parse.TimeResolution.InPast
import com.dharmadev.voicereminder.parse.TimeResolution.Missing
import com.dharmadev.voicereminder.parse.TimeResolution.Multiple
import com.dharmadev.voicereminder.parse.TimeResolution.Resolved
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Every case must pass; there is deliberately no "N% pass rate" threshold.
 * Default "now" is Monday 30 November 2026, 10:00 in Asia/Kolkata.
 */
class ReminderParserTest {

    private val parser = ReminderParser()
    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")
    private val now: ZonedDateTime = at(2026, 11, 30, 10, 0)

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, zone: ZoneId = ist): ZonedDateTime =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone)

    private fun wall(y: Int, mo: Int, d: Int, h: Int, mi: Int) = Resolved(at(y, mo, d, h, mi), TimeAnchor.WALL_CLOCK)

    private fun relative(minutes: Long) = Resolved(now.plusMinutes(minutes), TimeAnchor.FIXED_INSTANT)

    private fun check(input: String, title: String?, time: TimeResolution, at: ZonedDateTime = now) {
        val result = parser.parse(input, at)
        assertEquals("title for \"$input\"", title, result.title)
        assertEquals("time for \"$input\"", time, result.time)
    }

    // ---- examples from the product brief ------------------------------------------------------------------------

    @Test
    fun `brief examples`() {
        check("Remind me at 8 PM to take my protein shake.", "Take my protein shake", wall(2026, 11, 30, 20, 0))
        check(
            "Tomorrow at 9 AM, remind me to attend the project meeting.",
            "Attend the project meeting",
            wall(2026, 12, 1, 9, 0),
        )
        check(
            "In 30 minutes, remind me to switch off the washing machine.",
            "Switch off the washing machine",
            relative(30),
        )
        check("Remind me to call Rahul at 6:15 this evening.", "Call Rahul", wall(2026, 11, 30, 18, 15))
        check("At 7 tomorrow morning, remind me to go for a walk.", "Go for a walk", wall(2026, 12, 1, 7, 0))
        check("Tomorrow at 8 AM, remind me to take my protein shake", "Take my protein shake", wall(2026, 12, 1, 8, 0))
    }

    // ---- relative durations -------------------------------------------------------------------------------------

    @Test
    fun `relative durations are fixed instants`() {
        check("remind me to drink water in 2 hours", "Drink water", relative(120))
        check("in an hour and a half remind me to check the oven", "Check the oven", relative(90))
        check("remind me in half an hour to call mom", "Call mom", relative(30))
        check("in twenty five minutes remind me to stir the dal", "Stir the dal", relative(25))
        check("in twenty-five minutes remind me to stir", "Stir", relative(25))
        check("remind me after 45 minutes to check the rice", "Check the rice", relative(45))
        check("remind me 15 minutes from now to stretch", "Stretch", relative(15))
        check("in 1 hour and 30 minutes remind me to leave", "Leave", relative(90))
        check("in two and a half hours remind me to pick up the kids", "Pick up the kids", relative(150))
        check("in a quarter of an hour remind me to turn off the gas", "Turn off the gas", relative(15))
        check("in 10 mins remind me to move the car", "Move the car", relative(10))
        check("Reminder: remind me to work after 5 min", "Work", relative(5))
        check("Reminder remind me to work after 5 minutes", "Work", relative(5))
        check("Reminder: pick up friend at 2pm today", "Pick up friend", wall(2026, 11, 30, 14, 0))
        check("remind me to work after 5 min.", "Work", relative(5))
        check("after 5 min remind me to work", "Work", relative(5))
        check("remind me to work in 5-min", "Work", relative(5))
        check("remind me to work after five minutes", "Work", relative(5))
    }

    @Test
    fun `relative keeps seconds of now`() {
        val withSeconds = now.withSecond(42)
        val result = parser.parse("in 5 minutes remind me to check", withSeconds)
        assertEquals(Resolved(withSeconds.plusMinutes(5), TimeAnchor.FIXED_INSTANT), result.time)
    }

    // ---- clock formats ------------------------------------------------------------------------------------------

    @Test
    fun `clock formats`() {
        check("remind me at 19:30 to lock the door", "Lock the door", wall(2026, 11, 30, 19, 30))
        check("remind me at 7:30 pm to watch the news", "Watch the news", wall(2026, 11, 30, 19, 30))
        check("remind me at 7.30 p.m. to watch the news", "Watch the news", wall(2026, 11, 30, 19, 30))
        check("remind me at 6 p. m. to water plants", "Water plants", wall(2026, 11, 30, 18, 0))
        check("remind me at 6 pm.", null, wall(2026, 11, 30, 18, 0))
        check("remind me at 6pm to cook", "Cook", wall(2026, 11, 30, 18, 0))
        check("remind me at 6 a.m. tomorrow to jog", "Jog", wall(2026, 12, 1, 6, 0))
        check("remind me at seven thirty in the evening to read", "Read", wall(2026, 11, 30, 19, 30))
        check("remind me at eight oh five pm to feed the cat", "Feed the cat", wall(2026, 11, 30, 20, 5))
        check("remind me at 11 o'clock tonight to sleep", "Sleep", wall(2026, 11, 30, 23, 0))
        check("remind me at 3 o clock in the afternoon to call", "Call", wall(2026, 11, 30, 15, 0))
        check("remind me at 7 30 pm to call", "Call", wall(2026, 11, 30, 19, 30))
        check("remind me at 13:05 to eat", "Eat", wall(2026, 11, 30, 13, 5))
    }

    @Test
    fun `fractional clock phrases`() {
        check("remind me at half past six in the evening to cook dinner", "Cook dinner", wall(2026, 11, 30, 18, 30))
        check("remind me at quarter to nine tonight to take my pills", "Take my pills", wall(2026, 11, 30, 20, 45))
        check("remind me at a quarter past 4 pm to call", "Call", wall(2026, 11, 30, 16, 15))
        check(
            "remind me at 10 to 5 to leave the office",
            "Leave the office",
            AmbiguousMeridiem(at(2026, 12, 1, 4, 50), at(2026, 11, 30, 16, 50)),
        )
    }

    @Test
    fun `noon and midnight`() {
        check("set a reminder for noon to call the bank", "Call the bank", wall(2026, 11, 30, 12, 0))
        check("remind me at 12 noon to eat lunch", "Eat lunch", wall(2026, 11, 30, 12, 0))
        check("remind me at midnight to switch off the geyser", "Switch off the geyser", wall(2026, 12, 1, 0, 0))
        check("tonight at midnight remind me to lock up", "Lock up", wall(2026, 12, 1, 0, 0))
    }

    @Test
    fun `night hours after midnight belong to the next morning`() {
        check("tonight at 1 remind me to check on the baby", "Check on the baby", wall(2026, 12, 1, 1, 0))
        check("remind me at 9 at night to lock the gate", "Lock the gate", wall(2026, 11, 30, 21, 0))
    }

    // ---- dates --------------------------------------------------------------------------------------------------

    @Test
    fun `days and weekdays`() {
        check("on Friday at 5 pm remind me to submit the report", "Submit the report", wall(2026, 12, 4, 17, 0))
        check("next monday at 10 am remind me to renew insurance", "Renew insurance", wall(2026, 12, 7, 10, 0))
        check("monday at 10 am remind me to renew insurance", "Renew insurance", wall(2026, 12, 7, 10, 0))
        check("this monday at 4 pm remind me to pay", "Pay", wall(2026, 11, 30, 16, 0))
        check("remind me on friday evening at 7 to call dad", "Call dad", wall(2026, 12, 4, 19, 0))
        check("remind me in 2 days at 6 pm to water the plants", "Water the plants", wall(2026, 12, 2, 18, 0))
        check("the day after tomorrow at 11 am remind me to visit the dentist", "Visit the dentist", wall(2026, 12, 2, 11, 0))
        check("remind me at 8 tonight to take out the trash", "Take out the trash", wall(2026, 11, 30, 20, 0))
        check("remind me this afternoon at 3 to call the school", "Call the school", wall(2026, 11, 30, 15, 0))
    }

    @Test
    fun `calendar dates`() {
        check("remind me on 5 December at 9 am to pay rent", "Pay rent", wall(2026, 12, 5, 9, 0))
        check("remind me on December 25th at 8 am to call grandma", "Call grandma", wall(2026, 12, 25, 8, 0))
        check("remind me on the 3rd of January at 9 am to file taxes", "File taxes", wall(2027, 1, 3, 9, 0))
        check("remind me on 29 February at 9 am to celebrate", "Celebrate", wall(2028, 2, 29, 9, 0))
        check("remind me on 1 March 2027 at 9 am to renew", "Renew", wall(2027, 3, 1, 9, 0))
        check("remind me on 30 November at 11 am to renew", "Renew", wall(2026, 11, 30, 11, 0))
    }

    @Test
    fun `year rollover`() {
        check(
            "tomorrow at 9 am remind me to celebrate",
            "Celebrate",
            wall(2027, 1, 1, 9, 0),
            at = at(2026, 12, 31, 22, 0),
        )
    }

    @Test
    fun `daylight saving gap shifts forward`() {
        val ny = ZoneId.of("America/New_York")
        val saturdayNoon = ZonedDateTime.of(2027, 3, 13, 12, 0, 0, 0, ny)
        val result = parser.parse("tomorrow at 2:30 am remind me to check the clocks", saturdayNoon)
        // 02:30 does not exist on 14 March 2027 in New York; java.time moves it to 03:30 EDT.
        assertEquals(
            Resolved(ZonedDateTime.of(2027, 3, 14, 3, 30, 0, 0, ny), TimeAnchor.WALL_CLOCK),
            result.time,
        )
    }

    // ---- title extraction ---------------------------------------------------------------------------------------

    @Test
    fun `titles keep the user's words`() {
        check("Can you please remind me to buy milk at 6 pm", "Buy milk", wall(2026, 11, 30, 18, 0))
        check("Reminder: pay the electricity bill at 5 pm", "Pay the electricity bill", wall(2026, 11, 30, 17, 0))
        check("remind me to buy 2 apples at 5 pm", "Buy 2 apples", wall(2026, 11, 30, 17, 0))
        check("remind me to look at one thing at 5 pm", "Look at one thing", wall(2026, 11, 30, 17, 0))
        check("remind me about the team meeting at 3 pm", "The team meeting", wall(2026, 11, 30, 15, 0))
        check("Remind me to call Mom's doctor at 4:45 pm", "Call Mom's doctor", wall(2026, 11, 30, 16, 45))
        check("remind me to pay the reminder fee at 5 pm", "Pay the reminder fee", wall(2026, 11, 30, 17, 0))
        check("set an alarm for 6:45 tomorrow morning to catch the train", "Catch the train", wall(2026, 12, 1, 6, 45))
        check("Call the plumber, remind me at 5 pm", "Call the plumber", wall(2026, 11, 30, 17, 0))
        check("remind me that I need to pay the bill at 5 pm", "I need to pay the bill", wall(2026, 11, 30, 17, 0))
        check("at 5 pm buy flowers, cake and candles", "Buy flowers, cake and candles", wall(2026, 11, 30, 17, 0))
    }

    @Test
    fun `morning in a title is not a part of day`() {
        val result = parser.parse("remind me to go for a morning walk at 6 am", now)
        assertEquals("Go for a morning walk", result.title)
        assertEquals(InPast(at(2026, 11, 30, 6, 0), at(2026, 12, 1, 6, 0)), result.time)
    }

    @Test
    fun `no title when only time is spoken`() {
        check("remind me at 8 pm", null, wall(2026, 11, 30, 20, 0))
        check("", null, Missing(null))
    }

    // ---- clarification cases ------------------------------------------------------------------------------------

    @Test
    fun `missing time asks instead of scheduling`() {
        check("remind me to take my medicine", "Take my medicine", Missing(null))
        check("remind me tomorrow to call the plumber", "Call the plumber", Missing(LocalDate.of(2026, 12, 1)))
        check("remind me in 3 days to call", "Call", Missing(LocalDate.of(2026, 12, 3)))
        check("remind me tomorrow morning to stretch", "Stretch", Missing(LocalDate.of(2026, 12, 1)))
        // A bare number without "at" or AM/PM is not a time.
        check("remind me to buy 2 apples", "Buy 2 apples", Missing(null))
    }

    @Test
    fun `ambiguous hour asks for AM or PM`() {
        check(
            "remind me at 7 to go for a walk",
            "Go for a walk",
            AmbiguousMeridiem(am = at(2026, 12, 1, 7, 0), pm = at(2026, 11, 30, 19, 0)),
        )
        check(
            "remind me at 12 to eat",
            "Eat",
            AmbiguousMeridiem(am = at(2026, 12, 1, 0, 0), pm = at(2026, 11, 30, 12, 0)),
        )
        check(
            "tomorrow at 7 remind me to stretch",
            "Stretch",
            AmbiguousMeridiem(am = at(2026, 12, 1, 7, 0), pm = at(2026, 12, 1, 19, 0)),
        )
        check(
            "remind me about the team meeting at 7",
            "The team meeting",
            AmbiguousMeridiem(am = at(2026, 12, 1, 7, 0), pm = at(2026, 11, 30, 19, 0)),
        )
    }

    @Test
    fun `named day with only one future reading resolves to it`() {
        check("today at 7 remind me to stretch", "Stretch", wall(2026, 11, 30, 19, 0))
    }

    @Test
    fun `past time asks whether tomorrow was meant`() {
        check(
            "remind me at 8 am to take vitamins",
            "Take vitamins",
            InPast(at(2026, 11, 30, 8, 0), at(2026, 12, 1, 8, 0)),
        )
        check(
            "Remind me at 8 PM to take my protein shake",
            "Take my protein shake",
            InPast(at(2026, 11, 30, 20, 0), at(2026, 12, 1, 20, 0)),
            at = at(2026, 11, 30, 21, 0),
        )
        check("remind me at 07:00 to run", "Run", InPast(at(2026, 11, 30, 7, 0), at(2026, 12, 1, 7, 0)))
        check(
            "at 9 in the morning remind me to meditate",
            "Meditate",
            InPast(at(2026, 11, 30, 9, 0), at(2026, 12, 1, 9, 0)),
        )
        check(
            "this monday at 9 am remind me to pay",
            "Pay",
            InPast(at(2026, 11, 30, 9, 0), at(2026, 12, 7, 9, 0)),
        )
        check(
            "today at 7 remind me to stretch",
            "Stretch",
            InPast(at(2026, 11, 30, 19, 0), at(2026, 12, 1, 19, 0)),
            at = at(2026, 11, 30, 20, 0),
        )
        // An explicit calendar date in the past has no automatic suggestion.
        check("remind me on 30 November at 9 am to renew", "Renew", InPast(at(2026, 11, 30, 9, 0), null))
    }

    @Test
    fun `several different times ask the user to pick`() {
        check(
            "remind me at 5 pm or 6 pm to call",
            "Call",
            Multiple(listOf(at(2026, 11, 30, 17, 0), at(2026, 11, 30, 18, 0))),
        )
        check(
            "in 10 minutes or at 5 pm remind me to leave",
            "Leave",
            Multiple(listOf(now.plusMinutes(10), at(2026, 11, 30, 17, 0))),
        )
    }

    @Test
    fun `the same time said twice is not a conflict`() {
        check("at 8 pm remind me to call at 8 pm", "Call", wall(2026, 11, 30, 20, 0))
        check("tonight at 9 pm, this evening, remind me to call", "Call", wall(2026, 11, 30, 21, 0))
    }

    @Test
    fun `isComplete only for title plus resolved time`() {
        assertTrue(parser.parse("remind me at 8 pm to call", now).isComplete)
        assertFalse(parser.parse("remind me at 8 pm", now).isComplete)
        assertFalse(parser.parse("remind me at 7 to call", now).isComplete)
    }

    @Test
    fun `transcript is kept trimmed`() {
        val result = parser.parse("  remind me at 8 pm to call  ", now)
        assertEquals("remind me at 8 pm to call", result.transcript)
        assertNull(parser.parse("at 8 pm", now).title)
    }
}
