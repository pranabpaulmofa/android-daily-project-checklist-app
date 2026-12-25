package com.mofawork.app;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.mofawork.app.Work.State;
import com.mofawork.app.Work.Step;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Consumer;

/** The "Projects" tab: the list of projects, and the flow chart of the open one. */
class WorkScreen {
    private static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final MainActivity a;
    private final Store store;
    /** The project whose chart is open, or 0 for the list. */
    long openId;

    WorkScreen(MainActivity activity, Store store) {
        a = activity;
        this.store = store;
    }

    String addLabel() { return openId == 0 ? "Add project" : "Add step"; }

    void add() {
        if (openId == 0) {
            editWork(new Work());
        } else {
            Work w = store.work(openId);
            editStep(w, new Step(), w.stages.size(), false);
        }
    }

    /** Opens a chart and, if stepId is not 0, that step. */
    void openStep(long workId, long stepId) {
        open(workId);
        Work w = store.work(workId);
        Step s = w == null || stepId == 0 ? null : w.step(stepId);
        if (s != null) stepMenu(w, s);
    }

    void show(LinearLayout content) {
        Work open = openId == 0 ? null : store.work(openId);
        if (open == null) {
            openId = 0;
            showList(content);
        } else {
            showChart(content, open);
        }
    }

    // ---- List ----

    private void showList(LinearLayout content) {
        List<Work> all = store.works();
        if (all.isEmpty()) {
            LinearLayout card = a.card(false);
            card.addView(a.text("No projects yet", 18, R.color.text, true));
            card.addView(a.emptyLine("Add a project, then add its steps: what was done, "
                    + "where it stands now and what comes next."));
            content.addView(card, a.cardParams());
        }
        for (Work w : all) if (!w.isFinished()) content.addView(listCard(w), a.cardParams());
        for (Work w : all) if (w.isFinished()) content.addView(listCard(w), a.cardParams());
    }

    private View listCard(Work w) {
        LinearLayout card = a.card(false);
        card.addView(a.text(w.title, 18, R.color.text, true));
        status(card, w);
        card.setOnClickListener(v -> open(w.id));
        return card;
    }

    private void open(long id) {
        openId = id;
        a.refresh();
        a.scrollToTop();
    }

    /** Progress, where it stands, what is next. */
    private void status(LinearLayout card, Work w) {
        int total = w.steps().size(), done = w.steps(State.DONE).size();
        if (total == 0) {
            card.addView(a.text("No steps yet", 14, R.color.muted, false));
            return;
        }
        LinearLayout bar = a.row();
        bar.setBackgroundColor(a.getColor(R.color.line));
        View filled = new View(a);
        filled.setBackgroundColor(a.getColor(R.color.accent));
        bar.addView(filled, new LinearLayout.LayoutParams(0, FILL, done));
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, FILL, total - done));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, a.dp(4));
        lp.setMargins(0, a.dp(8), 0, a.dp(6));
        card.addView(bar, lp);
        card.addView(a.text(done + " of " + total + (total == 1 ? " step done" : " steps done"), 14, R.color.muted, false));

        if (w.isFinished()) {
            card.addView(a.text("Completed", 16, R.color.accent, true));
            return;
        }
        List<Step> now = w.steps(State.NOW), next = w.steps(State.NEXT);
        card.addView(a.text(now.isEmpty() ? "Now: no current step" : "Now: " + names(now), 16, R.color.accent, true));
        // Only the nearest stage still to come, not the whole future.
        for (List<Step> stage : w.stages) {
            next = new java.util.ArrayList<>(stage);
            next.removeIf(s -> s.state != State.NEXT);
            if (!next.isEmpty()) break;
        }
        if (!next.isEmpty()) card.addView(a.text("Next: " + names(next), 15, R.color.text, false));
        int late = 0;
        for (Step s : w.steps()) if (s.isLate(a.today())) late++;
        if (late > 0) card.addView(a.text(late + (late == 1 ? " step is late" : " steps are late"), 14, R.color.late, true));
    }

    static String names(List<Step> steps) {
        StringBuilder b = new StringBuilder();
        for (Step s : steps) b.append(b.length() == 0 ? "" : " + ").append(s.title);
        return b.toString();
    }

    // ---- Flow chart ----

    private void showChart(LinearLayout content, Work w) {
        LinearLayout bar = a.row();
        bar.addView(link("‹ All projects", v -> open(0)), new LinearLayout.LayoutParams(0, a.dp(48), 1));
        TextView edit = link("Edit project", v -> editWork(w));
        bar.addView(edit, new LinearLayout.LayoutParams(WRAP, a.dp(48)));
        content.addView(bar);

        LinearLayout card = a.card(true);
        card.addView(a.text(w.title, 20, R.color.text, true));
        if (!w.note.isEmpty()) card.addView(a.text(w.note, 15, R.color.muted, false));
        status(card, w);
        content.addView(card, a.cardParams());

        if (w.stages.isEmpty()) {
            content.addView(a.emptyLine("Add the first step. You can start with what was already done and mark it as Done."));
            return;
        }
        LinearLayout chart = a.column();
        chart.setPadding(0, a.dp(10), 0, 0);
        View current = null;
        for (int i = 0; i < w.stages.size(); i++) {
            List<Step> stage = w.stages.get(i);
            if (i > 0) {
                chart.addView(new ArrowView(a, w.stages.get(i - 1).size(), stage.size()),
                        new LinearLayout.LayoutParams(FILL, a.dp(32)));
            }
            LinearLayout line = a.row();
            for (Step s : stage) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, FILL, 1);
                lp.setMargins(a.dp(3), 0, a.dp(3), 0);
                line.addView(box(w, s), lp);
                if (current == null && s.state == State.NOW) current = line;
            }
            chart.addView(line, new LinearLayout.LayoutParams(FILL, WRAP));
        }
        if (current != null && w.stages.size() > 4) {
            View target = current;
            card.addView(link("Go to current step", v -> a.scrollTo(chart.getTop() + target.getTop() - a.dp(40))),
                    new LinearLayout.LayoutParams(FILL, a.dp(44)));
        }
        content.addView(chart);
    }

    private View box(Work w, Step s) {
        boolean now = s.state == State.NOW;
        int main = now ? R.color.on_accent : s.state == State.DONE ? R.color.muted : R.color.text;
        int soft = now ? R.color.on_accent : R.color.muted;
        LinearLayout b = a.column();
        b.setMinimumHeight(a.dp(64));
        b.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
        GradientDrawable shape = a.rounded(now ? R.color.accent : R.color.card, 0);
        if (s.state == State.DONE) shape.setStroke(a.dp(1), a.getColor(R.color.accent));
        if (s.state == State.NEXT) shape.setStroke(a.dp(1), a.getColor(R.color.muted), a.dp(5), a.dp(4));
        b.setBackground(shape);

        b.addView(a.text(s.state == State.DONE ? "✓ Done" : label(s.state), 13, now ? R.color.on_accent : R.color.accent, true));
        b.addView(a.text(s.title, 16, main, true));
        if (!s.details.isEmpty()) {
            TextView d = a.text(s.details, 14, soft, false);
            d.setMaxLines(3);
            d.setEllipsize(TextUtils.TruncateAt.END);
            b.addView(d);
        }
        if (!s.updates.isEmpty()) {
            TextView u = a.text(updateLine(s.history().get(0)), 14, main, false);
            u.setMaxLines(2);
            u.setEllipsize(TextUtils.TruncateAt.END);
            b.addView(u);
        }
        String when = when(s);
        if (!when.isEmpty()) {
            b.addView(a.text(when, 13, s.isLate(a.today()) && !now ? R.color.late : soft, s.isLate(a.today())));
        }
        b.setOnClickListener(v -> stepMenu(w, s));
        return b;
    }

    static String label(State s) { return s == State.DONE ? "Done" : s == State.NOW ? "Now" : "Next"; }

    private String updateLine(Work.Update u) { return a.shortDate(u.day) + ": " + u.text; }

    private String when(Step s) {
        if (s.state == State.DONE) return s.doneOn == null ? "" : a.shortDate(s.doneOn);
        if (s.due == null) return "";
        String target = "Target " + a.shortDate(s.due);
        if (!s.isLate(a.today())) return target;
        long days = ChronoUnit.DAYS.between(s.due, a.today());
        return target + ", " + days + (days == 1 ? " day late" : " days late");
    }

    // ---- Actions on one step ----

    private void stepMenu(Work w, Step s) {
        int stage = w.stageOf(s);
        LinearLayout list = a.column();
        list.setPadding(a.dp(24), a.dp(8), a.dp(24), 0);
        String when = when(s);
        list.addView(a.text(label(s.state) + (when.isEmpty() ? "" : ", " + when), 15, R.color.accent, true));
        if (!s.details.isEmpty()) {
            TextView d = a.text(s.details, 16, R.color.text, false);
            d.setTextIsSelectable(true);
            d.setPadding(0, a.dp(8), 0, a.dp(8));
            list.addView(d);
        }
        Project entry = store.entryOfStep(s.id);
        if (entry != null && !entry.isDone()) {
            list.addView(a.text("On checklist: " + a.dayName(entry.day(a.today())), 15, R.color.muted, false));
        }
        ScrollView holder = new ScrollView(a);
        holder.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(s.title).setView(holder)
                .setNegativeButton("Close", null).create();

        List<Work.Update> history = s.history();
        for (Work.Update u : history.subList(0, Math.min(3, history.size()))) updateRow(list, dialog, w, s, u);
        if (history.size() > 3) {
            action(list, dialog, "Show all " + history.size() + " updates", () -> allUpdates(w, s));
        }
        action(list, dialog, "Add an update", () -> editUpdate(w, s, null));
        if (s.state != State.DONE) {
            action(list, dialog, "Mark as done", () -> {
                w.finish(s, a.today());
                save(w);
                List<Step> now = w.steps(State.NOW);
                Toast.makeText(a, w.isFinished() ? "All steps done" : "Now: " + names(now), Toast.LENGTH_LONG).show();
            });
            action(list, dialog, entry == null ? "Send to checklist" : "Change checklist day", () -> sendToChecklist(s, entry));
        }
        action(list, dialog, "Edit step", () -> editStep(w, s, stage, false));
        action(list, dialog, "Add a step after this", () -> editStep(w, new Step(), stage + 1, false));
        if (w.hasRoom(stage)) {
            action(list, dialog, "Add a step at the same time", () -> editStep(w, new Step(), stage, true));
        }
        action(list, dialog, "Move or delete", () -> arrange(w, s));
        dialog.show();
    }

    private void arrange(Work w, Step s) {
        LinearLayout list = a.column();
        list.setPadding(a.dp(24), a.dp(8), a.dp(24), 0);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(s.title).setView(list)
                .setNegativeButton("Close", null).create();
        if (w.canJoinAbove(s)) {
            action(list, dialog, "Place beside the step above", () -> { w.joinAbove(s); save(w); });
        }
        if (w.canMove(s, -1)) action(list, dialog, "Move up", () -> { w.move(s, -1); save(w); });
        if (w.canMove(s, 1)) action(list, dialog, "Move down", () -> { w.move(s, 1); save(w); });
        action(list, dialog, "Delete step", () -> a.confirm("Delete this step?", s.title, () -> { w.remove(s); save(w); }));
        dialog.show();
    }

    private void sendToChecklist(Step s, Project existing) {
        LocalDate start = existing != null ? existing.day(a.today())
                : s.due != null && s.due.isAfter(a.today()) ? s.due : a.today();
        a.pickDate(start, a.today(), day -> {
            Project p = existing != null ? existing : new Project();
            if (existing == null) {
                p.name = s.title;
                p.stepId = s.id;
            }
            p.planned = day;
            store.save(p);
            a.refresh();
            Toast.makeText(a, "On checklist: " + a.dayName(day), Toast.LENGTH_LONG).show();
        });
    }

    // ---- Updates ----

    private void updateRow(LinearLayout list, AlertDialog dialog, Work w, Step s, Work.Update u) {
        TextView t = a.link(updateLine(u), 15, R.color.text, v -> {
            dialog.dismiss();
            editUpdate(w, s, u);
        });
        t.setTypeface(null, android.graphics.Typeface.NORMAL);
        t.setMinHeight(a.dp(48));
        list.addView(t, new LinearLayout.LayoutParams(FILL, WRAP));
    }

    private void allUpdates(Work w, Step s) {
        LinearLayout list = a.column();
        list.setPadding(a.dp(24), a.dp(8), a.dp(24), 0);
        ScrollView holder = new ScrollView(a);
        holder.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Updates: " + s.title).setView(holder)
                .setNegativeButton("Close", null).create();
        for (Work.Update u : s.history()) updateRow(list, dialog, w, s, u);
        dialog.show();
    }

    private void editUpdate(Work w, Step s, Work.Update existing) {
        LocalDate[] day = {existing == null ? a.today() : existing.day};
        LinearLayout form = form();
        EditText text = a.field("What happened", existing == null ? "" : existing.text, true);
        form.addView(text);
        TextView date = link("Date: " + a.dayName(day[0]), null);
        date.setOnClickListener(v -> pickDate(day[0], true, false, d -> {
            day[0] = d;
            date.setText("Date: " + a.dayName(d));
        }));
        form.addView(date, new LinearLayout.LayoutParams(FILL, a.dp(52)));
        Runnable delete = existing == null ? null : () -> a.confirm("Delete this update?", existing.text, () -> {
            s.updates.remove(existing);
            save(w);
        });
        formDialog(existing == null ? "Add an update" : "Edit update", form, text, "Enter what happened", delete, () -> {
            Work.Update u = existing == null ? new Work.Update() : existing;
            u.day = day[0];
            u.text = text.getText().toString().trim();
            if (existing == null) s.updates.add(u);
            save(w);
        });
    }

    private void action(LinearLayout list, AlertDialog dialog, String label, Runnable run) {
        list.addView(link(label, v -> {
            dialog.dismiss();
            run.run();
        }), new LinearLayout.LayoutParams(FILL, a.dp(48)));
    }

    private void save(Work w) {
        store.save(w);
        a.refresh();
    }

    private void editStep(Work w, Step s, int stage, boolean beside) {
        boolean isNew = w.stageOf(s) < 0;
        State[] state = {isNew ? likelyState(w, stage, beside) : s.state};
        LocalDate[] due = {s.due};
        LocalDate[] doneOn = {s.state == State.DONE ? s.doneOn : a.today()};

        LinearLayout form = form();
        EditText title = a.field("Step, e.g. Draft sent to legal wing", s.title, false);
        EditText details = a.field("Details (optional)", s.details, true);
        form.addView(title);
        form.addView(details);

        TextView date = link("", null);
        Runnable showDate = () -> date.setText(state[0] == State.DONE
                ? "Done on: " + (doneOn[0] == null ? "not known" : a.dayName(doneOn[0]))
                : "Target date: " + (due[0] == null ? "none" : a.dayName(due[0])));
        RadioGroup choices = new RadioGroup(a);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        for (State option : State.values()) {
            RadioButton r = new RadioButton(a);
            r.setId(View.generateViewId());
            r.setText(label(option));
            r.setTextSize(16);
            choices.addView(r, new RadioGroup.LayoutParams(0, a.dp(52), 1));
            if (option == state[0]) choices.check(r.getId());
            r.setOnClickListener(v -> {
                state[0] = option;
                showDate.run();
            });
        }
        form.addView(choices);
        showDate.run();
        date.setOnClickListener(v -> {
            LocalDate[] target = state[0] == State.DONE ? doneOn : due;
            pickDate(target[0], state[0] == State.DONE, true, d -> {
                target[0] = d;
                showDate.run();
            });
        });
        form.addView(date, new LinearLayout.LayoutParams(FILL, a.dp(52)));

        formDialog(isNew ? "Add step" : "Edit step", form, title, "Enter what the step is", null, () -> {
            s.title = title.getText().toString().trim();
            s.details = details.getText().toString().trim();
            s.due = due[0];
            if (isNew && beside) w.stages.get(stage).add(s);
            else if (isNew) w.insert(stage, s);
            if (!isNew && state[0] == State.DONE && s.state != State.DONE) {
                w.finish(s, doneOn[0]);
            } else {
                if (s.state != state[0]) s.startedBy = 0;
                s.state = state[0];
                s.doneOn = state[0] == State.DONE ? doneOn[0] : null;
            }
            save(w);
        });
    }

    /** A sensible starting choice; the user can change it in the form. */
    private static State likelyState(Work w, int stage, boolean beside) {
        if (beside) return w.stages.get(stage).get(0).state;
        if (stage < w.stages.size()) {
            for (Step s : w.stages.get(stage)) if (s.state != State.NEXT) return State.DONE;
            return State.NEXT;
        }
        return w.steps(State.DONE).size() == w.steps().size() ? State.NOW : State.NEXT;
    }

    private void editWork(Work w) {
        LinearLayout form = form();
        EditText title = a.field("Project name", w.title, false);
        EditText note = a.field("Background (optional)", w.note, true);
        form.addView(title);
        form.addView(note);
        Runnable delete = w.id == 0 ? null : () -> a.confirm("Delete this project and all its steps?", w.title, () -> {
            store.delete(w);
            open(0);
        });
        formDialog(w.id == 0 ? "Add project" : "Edit project", form, title, "Enter a project name", delete, () -> {
            w.title = title.getText().toString().trim();
            w.note = note.getText().toString().trim();
            boolean isNew = w.id == 0;
            store.save(w);
            if (isNew) open(w.id);
            else a.refresh();
        });
    }

    // ---- Helpers ----

    private LinearLayout form() {
        LinearLayout form = a.column();
        form.setPadding(a.dp(24), a.dp(12), a.dp(24), 0);
        return form;
    }

    private void formDialog(String heading, View form, EditText required, String missing, Runnable delete, Runnable save) {
        ScrollView holder = new ScrollView(a);
        holder.addView(form);
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(heading).setView(holder)
                .setPositiveButton("Save", null).setNegativeButton("Cancel", null);
        if (delete != null) b.setNeutralButton("Delete", (d, which) -> delete.run());
        AlertDialog dialog = b.create();
        // A stray tap beside the form must not throw away long text.
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (required.getText().toString().trim().isEmpty()) {
                required.setError(missing);
                return;
            }
            dialog.dismiss();
            save.run();
        });
    }

    private TextView link(String label, View.OnClickListener go) {
        return a.link(label, 16, R.color.accent, go);
    }

    private void pickDate(LocalDate start, boolean past, boolean optional, Consumer<LocalDate> chosen) {
        LocalDate from = start == null ? a.today() : start;
        DatePickerDialog d = new DatePickerDialog(a, (v, y, m, day) -> chosen.accept(LocalDate.of(y, m + 1, day)),
                from.getYear(), from.getMonthValue() - 1, from.getDayOfMonth());
        d.getDatePicker().setFirstDayOfWeek(Periods.FIRST_DAY_OF_WEEK.getValue() % 7 + 1);
        if (past) {
            d.getDatePicker().setMaxDate(a.today().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        }
        if (optional) {
            d.setButton(DatePickerDialog.BUTTON_NEUTRAL, past ? "Not known" : "No date", (x, w) -> chosen.accept(null));
        }
        d.show();
    }
}
