package com.mofawork.app;

import static org.junit.Assert.*;
import java.time.LocalDate;
import org.junit.Test;

public class DateRulesTest {
    static LocalDate d(String s) { return LocalDate.parse(s); }
    static Project p(String planned, String done) {
        Project p = new Project();
        p.planned = d(planned);
        p.doneOn = done == null ? null : d(done);
        return p;
    }

    @Test public void unfinishedWorkFollowsToday() {
        Project x = p("2026-12-22", null);
        assertEquals(d("2026-12-22"), x.day(d("2026-12-22")));
        assertEquals(0, x.daysLate(d("2026-12-22")));
        assertEquals(d("2026-12-25"), x.day(d("2026-12-25")));
        assertEquals(3, x.daysLate(d("2026-12-25")));
        assertEquals(d("2027-01-02"), x.day(d("2027-01-02")));
    }

    @Test public void finishedWorkStaysOnItsDay() {
        assertEquals(d("2026-12-23"), p("2026-12-22", "2026-12-23").day(d("2026-12-30")));
        assertEquals(1, p("2026-12-22", "2026-12-23").daysLate(d("2026-12-30")));
        // Ticked early: stays under the planned day.
        assertEquals(d("2026-12-28"), p("2026-12-28", "2026-12-25").day(d("2026-12-25")));
    }

    @Test public void futureWorkWaitsForItsDay() {
        assertEquals(d("2027-03-01"), p("2027-03-01", null).day(d("2026-12-25")));
        assertEquals(0, p("2027-03-01", null).daysLate(d("2026-12-25")));
    }

    @Test public void sectionsMidYear() {
        Periods x = new Periods(d("2026-06-10")); // Wednesday
        assertEquals(d("2026-06-07"), x.weekStart);
        assertEquals(Periods.Section.EARLIER, x.sectionOf(d("2026-06-06")));
        assertEquals(Periods.Section.WEEK, x.sectionOf(d("2026-06-13")));
        assertEquals(Periods.Section.MONTH, x.sectionOf(d("2026-06-14")));
        assertEquals(Periods.Section.MONTH, x.sectionOf(d("2026-06-30")));
        assertEquals(Periods.Section.YEAR, x.sectionOf(d("2026-07-01")));
        assertEquals(Periods.Section.LATER, x.sectionOf(d("2027-01-01")));
    }

    @Test public void weekCrossingNewYearStaysWeekly() {
        Periods x = new Periods(d("2026-12-30"));
        assertEquals(Periods.Section.WEEK, x.sectionOf(d("2027-01-02")));
        assertEquals(Periods.Section.LATER, x.sectionOf(d("2027-01-03")));
    }

    @Test public void sundayStartsANewWeek() {
        assertEquals(d("2026-12-27"), new Periods(d("2026-12-27")).weekStart);
        assertEquals(d("2026-12-20"), new Periods(d("2026-12-26")).weekStart);
    }

    @Test public void reminderTime() {
        java.time.ZonedDateTime now = java.time.ZonedDateTime.parse("2026-06-10T09:00+06:00[Asia/Dhaka]");
        assertEquals("2026-06-10T09:30+06:00[Asia/Dhaka]", Reminder.next(now, 9 * 60 + 30).toString());
        assertEquals("2026-06-11T09:00+06:00[Asia/Dhaka]", Reminder.next(now, 9 * 60).toString());
        assertEquals("2026-06-11T08:00+06:00[Asia/Dhaka]", Reminder.next(now, 8 * 60).toString());
    }
}
