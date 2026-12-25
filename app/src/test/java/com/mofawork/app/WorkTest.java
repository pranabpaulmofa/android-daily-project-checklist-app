package com.mofawork.app;

import static org.junit.Assert.*;
import com.mofawork.app.Work.State;
import com.mofawork.app.Work.Step;
import java.time.LocalDate;
import org.junit.Test;

public class WorkTest {
    private final Work w = new Work();

    private Step add(String title, State state) {
        Step s = new Step();
        s.title = title;
        s.state = state;
        w.insert(w.stages.size(), s);
        return s;
    }
    /** For example "a b+c d". */
    private String order() {
        StringBuilder b = new StringBuilder();
        for (java.util.List<Step> g : w.stages) {
            if (b.length() > 0) b.append(' ');
            for (int i = 0; i < g.size(); i++) b.append(i == 0 ? "" : "+").append(g.get(i).title);
        }
        return b.toString();
    }

    @Test public void movingAndJoining() {
        Step a = add("a", State.NEXT), b = add("b", State.NEXT), c = add("c", State.NEXT), d = add("d", State.NEXT);
        assertFalse(w.canMove(a, -1));
        assertFalse(w.canMove(d, 1));
        assertFalse(w.canJoinAbove(a));
        w.joinAbove(c);
        assertEquals("a b+c d", order());
        w.move(d, -1);
        assertEquals("a d b+c", order());
        w.move(b, -1);
        assertEquals("a d b c", order());
        w.joinAbove(c);
        w.move(b, 1);
        assertEquals("a d c b", order());
        w.move(a, 1);
        assertEquals("d a c b", order());
        w.joinAbove(a);
        w.joinAbove(c);
        assertEquals("d+a+c b", order());
        assertFalse("three side by side is the limit", w.canJoinAbove(b));
        w.remove(b);
        assertEquals("d+a+c", order());
        assertTrue(w.canMove(d, 1));
        w.move(d, 1);
        assertEquals("a+c d", order());
    }

    @Test public void finishingMovesOnOnlyWhenNothingIsInProgress() {
        Step a = add("a", State.NOW), b = add("b", State.NOW), c = add("c", State.NEXT), d = add("d", State.NEXT);
        LocalDate day = LocalDate.parse("2026-06-10");
        w.finish(a, day);
        assertEquals(State.NEXT, c.state);
        w.finish(b, day);
        assertEquals(State.NOW, c.state);
        assertEquals(State.NEXT, d.state);
        w.finish(c, day);
        w.finish(d, day);
        assertTrue(w.isFinished());
        assertFalse(new Work().isFinished());
    }

    @Test public void lateness() {
        Step a = add("a", State.NOW);
        LocalDate day = LocalDate.parse("2026-06-10");
        assertFalse(a.isLate(day));
        a.due = day;
        assertFalse(a.isLate(day));
        assertTrue(a.isLate(day.plusDays(1)));
        a.state = State.DONE;
        assertFalse(a.isLate(day.plusDays(1)));
    }
}
