package com.mofawork.app;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** One checklist entry. */
class Project {
    long id;
    String name = "";
    String note = "";
    /** The day the user planned it for. Carrying over never changes this. */
    LocalDate planned;
    /** The day it was ticked, or null while unfinished. */
    LocalDate doneOn;
    boolean urgent;
    /** The project step this entry was sent from, or 0. A step has at most one entry. */
    long stepId;

    boolean isDone() { return doneOn != null; }

    /** The day it is listed under. Unfinished work from the past is always listed today. */
    LocalDate day(LocalDate today) {
        LocalDate reached = isDone() ? doneOn : today;
        return planned.isAfter(reached) ? planned : reached;
    }

    /** Days late now, or days late when it was finished. */
    int daysLate(LocalDate today) {
        return (int) ChronoUnit.DAYS.between(planned, day(today));
    }
}
