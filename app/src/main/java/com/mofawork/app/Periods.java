package com.mofawork.app;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/** Sorts days into the dashboard sections. Each day belongs to exactly one section. */
class Periods {
    enum Section { EARLIER, WEEK, MONTH, YEAR, LATER }

    static final DayOfWeek FIRST_DAY_OF_WEEK = DayOfWeek.SUNDAY;

    final LocalDate weekStart, weekEnd, monthStart, monthEnd, yearStart, yearEnd;

    Periods(LocalDate today) {
        weekStart = today.with(TemporalAdjusters.previousOrSame(FIRST_DAY_OF_WEEK));
        weekEnd = weekStart.plusDays(6);
        monthStart = today.withDayOfMonth(1);
        monthEnd = today.with(TemporalAdjusters.lastDayOfMonth());
        yearStart = today.withDayOfYear(1);
        yearEnd = today.with(TemporalAdjusters.lastDayOfYear());
    }

    Section sectionOf(LocalDate day) {
        if (day.isBefore(weekStart)) return Section.EARLIER;
        if (!day.isAfter(weekEnd)) return Section.WEEK;
        if (!day.isAfter(monthEnd)) return Section.MONTH;
        if (!day.isAfter(yearEnd)) return Section.YEAR;
        return Section.LATER;
    }
}
