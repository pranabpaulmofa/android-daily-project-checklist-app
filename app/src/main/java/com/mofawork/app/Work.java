package com.mofawork.app;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A long project, drawn as a flow chart. Stages follow each other; steps in one stage run side by side. */
class Work {
    enum State { DONE, NOW, NEXT }

    /** One line of a step's history. */
    static class Update {
        LocalDate day;
        String text = "";
    }

    static class Step {
        /** Stays the same for life, because checklist entries point to it. */
        long id;
        String title = "";
        String details = "";
        State state = State.NEXT;
        /** Target day, or null. */
        LocalDate due;
        /** Day it was finished; null if unfinished or not known. */
        LocalDate doneOn;
        /** The step whose finishing started this one, or 0. Lets an accidental tick be undone exactly. */
        long startedBy;
        final List<Update> updates = new ArrayList<>();

        /** Newest first; the later written comes first within a day. */
        List<Update> history() {
            List<Update> out = new ArrayList<>(updates);
            Collections.reverse(out);
            out.sort((x, y) -> y.day.compareTo(x.day));
            return out;
        }

        boolean isLate(LocalDate today) { return state != State.DONE && due != null && due.isBefore(today); }
    }

    /** More than this cannot be read side by side on a phone. */
    static final int MAX_SIDE_BY_SIDE = 3;

    long id;
    String title = "";
    String note = "";
    final List<List<Step>> stages = new ArrayList<>();

    List<Step> steps() {
        List<Step> out = new ArrayList<>();
        for (List<Step> stage : stages) out.addAll(stage);
        return out;
    }

    List<Step> steps(State state) {
        List<Step> out = steps();
        out.removeIf(s -> s.state != state);
        return out;
    }

    boolean isFinished() { return !stages.isEmpty() && steps(State.DONE).size() == steps().size(); }

    Step step(long id) {
        for (Step s : steps()) if (s.id == id) return s;
        return null;
    }

    int stageOf(Step s) {
        for (int i = 0; i < stages.size(); i++) if (stages.get(i).contains(s)) return i;
        return -1;
    }

    /** Adds a step as its own stage. */
    void insert(int stage, Step s) {
        List<Step> own = new ArrayList<>();
        own.add(s);
        stages.add(stage, own);
    }

    void remove(Step s) {
        int i = stageOf(s);
        stages.get(i).remove(s);
        if (stages.get(i).isEmpty()) stages.remove(i);
    }

    boolean hasRoom(int stage) { return stage >= 0 && stages.get(stage).size() < MAX_SIDE_BY_SIDE; }

    boolean canMove(Step s, int by) {
        int i = stageOf(s);
        return stages.get(i).size() > 1 || (i + by >= 0 && i + by < stages.size());
    }

    /** by is -1 (earlier) or 1 (later). A side-by-side step first leaves its stage. */
    void move(Step s, int by) {
        int i = stageOf(s);
        boolean shared = stages.get(i).size() > 1;
        remove(s);
        insert(shared ? (by < 0 ? i : i + 1) : i + by, s);
    }

    boolean canJoinAbove(Step s) {
        int i = stageOf(s);
        return stages.get(i).size() == 1 && hasRoom(i - 1);
    }

    void joinAbove(Step s) {
        int i = stageOf(s);
        remove(s);
        stages.get(i - 1).add(s);
    }

    void finish(Step s, LocalDate day) {
        s.state = State.DONE;
        s.doneOn = day;
        advance(s.id);
    }

    /** Undoes finish: the step is current again and whatever it had started waits again. */
    void reopen(Step s) {
        s.state = State.NOW;
        s.doneOn = null;
        for (Step other : steps(State.NOW)) {
            if (other != s && s.id != 0 && other.startedBy == s.id) {
                other.state = State.NEXT;
                other.startedBy = 0;
            }
        }
    }

    /** When nothing is in progress, the first unfinished stage becomes the current one. */
    private void advance(long finished) {
        if (!steps(State.NOW).isEmpty()) return;
        for (List<Step> stage : stages) {
            boolean found = false;
            for (Step s : stage) {
                if (s.state == State.NEXT) {
                    s.state = State.NOW;
                    s.startedBy = finished;
                    found = true;
                }
            }
            if (found) return;
        }
    }
}
