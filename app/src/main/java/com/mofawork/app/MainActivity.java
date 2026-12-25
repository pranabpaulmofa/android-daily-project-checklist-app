package com.mofawork.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    private static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private static final int EXPORT = 1, RESTORE = 2, NOTIFY = 3;

    /** Replaced in tests to fix the date. */
    static Clock clock;

    private Store store;
    private LocalDate today;
    private LocalDate openDay;
    private static final int DASHBOARD = 0, DAY_VIEW = 1, WORK = 2, SEARCH = 3;
    private int screen = DASHBOARD;
    private WorkScreen work;
    private SearchScreen search;
    private Settings settings;
    private Map<Long, String> stepProjects;
    private TextView dateLine, dashboardTab, dayTab, workTab, addButton;
    private Pager pager;
    private final ScrollView[] pages = new ScrollView[4];
    private final LinearLayout[] contents = new LinearLayout[4];
    /** Pages whose content is out of date. They are rebuilt when idle, or at the latest when shown. */
    private final boolean[] stale = new boolean[4];
    private boolean preparing;
    /** The page being built. */
    private LinearLayout content;
    private List<Project> entries = new ArrayList<>();

    private final BroadcastReceiver dateChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!now().equals(today)) refresh();
        }
    };

    static LocalDate now() {
        return clock != null ? LocalDate.now(clock) : LocalDate.now(ZoneId.systemDefault());
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        work = new WorkScreen(this, store);
        search = new SearchScreen(this, store);
        settings = new Settings(this);
        today = now();
        openDay = today;
        if (saved != null) {
            screen = saved.getInt("screen");
            work.openId = saved.getLong("openWork");
            search.query = saved.getString("query", "");
            openDay = LocalDate.parse(saved.getString("openDay"));
        }
        setContentView(buildFrame());
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("screen", screen);
        out.putLong("openWork", work.openId);
        out.putString("query", search.query);
        out.putString("openDay", openDay.toString());
    }

    @Override protected void onStart() {
        super.onStart();
        // TIME_TICK arrives each minute while open, so carry-over happens at midnight on screen too.
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(dateChanged, f);
        Reminder.schedule(this);
        refresh();
    }

    @Override protected void onStop() {
        unregisterReceiver(dateChanged);
        super.onStop();
    }

    @Override public void onBackPressed() {
        if (screen == WORK && work.openId != 0) {
            work.openId = 0;
            refresh();
            scrollToTop();
        } else if (screen == SEARCH) {
            screen = DASHBOARD;
            refresh();
            scrollToTop();
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onDestroy() {
        store.close();
        super.onDestroy();
    }

    // ---- Screen ----

    private View buildFrame() {
        LinearLayout root = column();
        root.setFitsSystemWindows(true);

        LinearLayout head = column();
        head.setPadding(dp(20), dp(8), dp(20), dp(8));
        LinearLayout titleRow = row();
        titleRow.addView(text(getString(R.string.app_name), 24, R.color.text, true),
                new LinearLayout.LayoutParams(0, WRAP, 1));
        titleRow.addView(headLink("Search", () -> {
            search.query = "";
            screen = SEARCH;
            refresh();
            scrollToTop();
        }), new LinearLayout.LayoutParams(WRAP, dp(48)));
        titleRow.addView(headLink("More", this::showMore), new LinearLayout.LayoutParams(WRAP, dp(48)));
        head.addView(titleRow);
        dateLine = text("", 15, R.color.muted, false);
        head.addView(dateLine);
        root.addView(head);

        LinearLayout tabs = row();
        tabs.setPadding(dp(16), dp(4), dp(16), dp(8));
        dashboardTab = tab("Dashboard", DASHBOARD);
        dayTab = tab("Day", DAY_VIEW);
        workTab = tab("Projects", WORK);
        tabs.addView(dashboardTab, new LinearLayout.LayoutParams(0, dp(48), 1));
        for (TextView t : new TextView[] {dayTab, workTab}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), t == workTab ? 1 : 0.8f);
            lp.setMarginStart(dp(8));
            tabs.addView(t, lp);
        }
        root.addView(tabs);

        pager = new Pager(this, SEARCH, new Pager.Listener() {
            @Override public void prepare(int page) { if (stale[page]) build(page); }
            @Override public void selected(int page) { leaveFor(page); }
            @Override public void settled() { prepareNeighbours(); }
        });
        for (int i = 0; i < pages.length; i++) {
            contents[i] = column();
            contents[i].setPadding(dp(16), 0, dp(16), dp(16));
            pages[i] = new ScrollView(this);
            pages[i].addView(contents[i]);
            pages[i].setVisibility(View.INVISIBLE);
            pager.addView(pages[i], new ViewGroup.LayoutParams(FILL, FILL));
        }
        root.addView(pager, new LinearLayout.LayoutParams(FILL, 0, 1));

        addButton = text("Add to checklist", 16, R.color.on_accent, true);
        addButton.setGravity(Gravity.CENTER);
        addButton.setBackground(rounded(R.color.accent, 0));
        addButton.setOnClickListener(v -> {
            if (screen == WORK) work.add();
            else edit(null);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, dp(52));
        lp.setMargins(dp(16), dp(8), dp(16), dp(12));
        root.addView(addButton, lp);
        return root;
    }

    private TextView headLink(String label, Runnable run) {
        TextView t = link(label, 15, R.color.accent, v -> run.run());
        t.setPadding(dp(18), 0, 0, 0);
        return t;
    }

    private TextView tab(String label, int shows) {
        TextView t = text(label, 15, R.color.text, true);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> {
            // Tapping the open Projects tab again goes back to its list.
            if (shows == WORK && screen == WORK) {
                work.openId = 0;
                refresh();
                scrollToTop();
                return;
            }
            leaveFor(shows);
            pager.show(shows);
        });
        return t;
    }

    /** Makes another page the current one, without rebuilding anything that is up to date. */
    private void leaveFor(int page) {
        if (screen == DAY_VIEW && page != DAY_VIEW && !openDay.equals(today)) {
            // The Day tab always opens on today.
            openDay = today;
            stale[DAY_VIEW] = true;
        }
        screen = page;
        if (stale[page]) build(page);
        updateFrame();
    }

    /** The parts around the pages: tabs, button, keyboard. */
    private void updateFrame() {
        styleTab(dashboardTab, screen == DASHBOARD);
        styleTab(dayTab, screen == DAY_VIEW);
        styleTab(workTab, screen == WORK);
        addButton.setText(screen == WORK ? work.addLabel() : "Add to checklist");
        addButton.setVisibility(screen == SEARCH ? View.GONE : View.VISIBLE);
        if (screen != SEARCH && contents[SEARCH].getChildCount() > 0) {
            contents[SEARCH].removeAllViews();
            stale[SEARCH] = true;
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(pager.getWindowToken(), 0);
        }
    }

    /** Builds the pages next to this one while nothing else is going on, so a slide never has to wait. */
    private void prepareNeighbours() {
        if (preparing || screen == SEARCH) return;
        preparing = true;
        Looper.myQueue().addIdleHandler(() -> {
            if (!isDestroyed() && !pager.isMoving()) {
                for (int i = DASHBOARD; i <= WORK; i++) {
                    if (stale[i] && Math.abs(i - screen) <= 1) {
                        build(i);
                        return true; // One page at a time, so touches get a turn in between.
                    }
                }
            }
            preparing = false;
            return false;
        });
    }

    private void build(int page) {
        stale[page] = false;
        content = contents[page];
        content.removeAllViews();
        if (page == DASHBOARD) showDashboard(entries);
        else if (page == DAY_VIEW) showDay(entries);
        else if (page == WORK) work.show(content);
        else search.show(content);
    }

    private void styleTab(TextView t, boolean selected) {
        t.setSelected(selected);
        t.setTextColor(getColor(selected ? R.color.on_accent : R.color.muted));
        t.setBackground(selected ? rounded(R.color.accent, 0) : rounded(R.color.card, R.color.line));
    }

    LocalDate today() { return today; }

    String shortDate(LocalDate d) { return d.format(d.getYear() == today.getYear() ? DAY : DAY_YEAR); }

    void scrollToTop() { pages[screen].scrollTo(0, 0); }

    void scrollTo(int y) { pages[screen].smoothScrollTo(0, y); }

    void refresh() {
        LocalDate previous = today;
        today = now();
        if (openDay.equals(previous)) openDay = today;
        dateLine.setText(today.format(FULL));
        entries = store.all();
        stepProjects = store.stepProjects();
        Arrays.fill(stale, true);
        build(screen);
        updateFrame();
        pager.show(screen);
    }

    private void showDashboard(List<Project> all) {
        if (settings.backupDue(today) && !(all.isEmpty() && store.works().isEmpty())) backupCard();
        Periods p = new Periods(today);
        section("Weekly (priority)", p.weekStart.format(DAY) + " to " + p.weekEnd.format(DAY),
                all, p, Periods.Section.WEEK, p.weekStart, p.weekEnd, "Nothing planned this week.");
        section("Monthly", "Rest of " + today.format(MONTH),
                all, p, Periods.Section.MONTH, p.monthStart, p.monthEnd, "Nothing else planned this month.");
        section("Yearly", "Rest of " + today.getYear(),
                all, p, Periods.Section.YEAR, p.yearStart, p.yearEnd, "Nothing else planned this year.");
        for (Project x : all) {
            if (p.sectionOf(x.day(today)) == Periods.Section.LATER) {
                section("Next year onward", "After " + p.yearEnd.format(DAY_YEAR),
                        all, p, Periods.Section.LATER, null, null, "");
                break;
            }
        }
    }

    private void section(String title, String range, List<Project> all, Periods periods,
            Periods.Section which, LocalDate from, LocalDate to, String empty) {
        boolean priority = which == Periods.Section.WEEK;
        LinearLayout card = card(priority);
        LinearLayout head = row();
        head.addView(text(title, priority ? 20 : 18, priority ? R.color.accent : R.color.text, true),
                new LinearLayout.LayoutParams(0, WRAP, 1));

        TreeMap<LocalDate, List<Project>> days = new TreeMap<>();
        int done = 0, total = 0;
        for (Project x : all) {
            LocalDate d = x.day(today);
            if (from != null && !d.isBefore(from) && !d.isAfter(to)) {
                total++;
                if (x.isDone()) done++;
            }
            if (periods.sectionOf(d) == which) days.computeIfAbsent(d, k -> new ArrayList<>()).add(x);
        }
        if (total > 0) head.addView(text(done + " of " + total + " done", 14, R.color.muted, false));
        card.addView(head);
        card.addView(text(range, 14, R.color.muted, false));

        if (days.isEmpty()) {
            card.addView(emptyLine(empty));
        } else {
            // Today and the coming days first, days already gone last.
            for (Map.Entry<LocalDate, List<Project>> e : days.tailMap(today).entrySet()) dayGroup(card, e);
            for (Map.Entry<LocalDate, List<Project>> e : days.headMap(today).entrySet()) dayGroup(card, e);
        }
        content.addView(card, cardParams());
    }

    private void dayGroup(LinearLayout card, Map.Entry<LocalDate, List<Project>> e) {
        TextView label = text(dayName(e.getKey()), 14, R.color.accent, true);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setMinHeight(dp(40));
        label.setPadding(0, dp(10), 0, 0);
        label.setOnClickListener(v -> {
            openDay = e.getKey();
            screen = DAY_VIEW;
            refresh();
            scrollToTop();
        });
        card.addView(label);
        rows(card, e.getValue());
    }

    private void showDay(List<Project> all) {
        LinearLayout nav = row();
        nav.addView(navButton("‹", "Previous day", v -> goTo(openDay.minusDays(1))), new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView pick = text(openDay.format(DAY_YEAR), 17, R.color.text, true);
        pick.setGravity(Gravity.CENTER);
        pick.setContentDescription(openDay.format(FULL) + ", choose another day");
        pick.setOnClickListener(v -> pickDate(openDay, null, this::goTo));
        nav.addView(pick, new LinearLayout.LayoutParams(0, dp(52), 1));
        nav.addView(navButton("›", "Next day", v -> goTo(openDay.plusDays(1))), new LinearLayout.LayoutParams(dp(52), dp(52)));
        content.addView(nav);

        List<Project> here = new ArrayList<>();
        for (Project x : all) if (x.day(today).equals(openDay)) here.add(x);
        LinearLayout card = card(false);
        card.addView(text(dayName(openDay), 18, R.color.text, true));
        if (here.isEmpty()) {
            card.addView(emptyLine(openDay.isBefore(today)
                    ? "Nothing was finished on this day. Unfinished entries moved on to today."
                    : "Nothing planned for this day."));
        } else {
            rows(card, here);
        }
        content.addView(card, cardParams());
    }

    private TextView navButton(String label, String description, View.OnClickListener go) {
        TextView t = text(label, 28, R.color.accent, true);
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(description);
        t.setOnClickListener(go);
        return t;
    }

    private void goTo(LocalDate day) {
        openDay = day;
        refresh();
    }

    private void rows(LinearLayout card, List<Project> list) {
        List<Project> sorted = new ArrayList<>(list);
        // Unfinished before finished, and urgent first among the unfinished.
        sorted.sort(Comparator.comparingInt(x -> x.isDone() ? 2 : x.urgent ? 0 : 1));
        for (Project x : sorted) card.addView(projectRow(x));
    }

    /** The project an entry was sent from, or an empty text. */
    String projectOf(Project x) { return stepProjects.getOrDefault(x.stepId, ""); }

    void openProject(long workId, long stepId) {
        screen = WORK;
        work.openStep(workId, stepId);
    }

    View projectRow(Project x) {
        LinearLayout r = row();
        r.setGravity(Gravity.TOP);
        CheckBox box = new CheckBox(this);
        box.setChecked(x.isDone());
        box.setContentDescription(x.name + (x.isDone() ? ", done" : ", not done"));
        box.setOnClickListener(v -> {
            Work moved = store.setDone(x, box.isChecked() ? now() : null);
            if (moved != null) {
                String state = moved.isFinished() ? "all steps done"
                        : "now " + WorkScreen.names(moved.steps(Work.State.NOW));
                Toast.makeText(this, moved.title + ": " + state, Toast.LENGTH_LONG).show();
            }
            refresh();
        });
        r.addView(box, new LinearLayout.LayoutParams(dp(44), dp(48)));

        LinearLayout words = column();
        words.setMinimumHeight(dp(48));
        words.setPadding(dp(4), dp(12), 0, dp(8));
        if (x.urgent && !x.isDone()) words.addView(text("Urgent", 13, R.color.late, true));
        TextView name = text(x.name, 16, x.isDone() ? R.color.muted : R.color.text, false);
        if (x.isDone()) name.setPaintFlags(name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        words.addView(name);
        if (!x.note.isEmpty()) words.addView(text(x.note, 14, R.color.muted, false));
        if (!projectOf(x).isEmpty()) words.addView(text("Project: " + projectOf(x), 14, R.color.accent, false));
        int late = x.daysLate(today);
        if (late > 0) {
            String days = late + (late == 1 ? " day late" : " days late");
            words.addView(text((x.isDone() ? "Finished " : "") + days + ", planned " + x.planned.format(DAY),
                    14, x.isDone() ? R.color.muted : R.color.late, !x.isDone()));
        }
        words.setOnClickListener(v -> edit(x));
        r.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1));
        return r;
    }

    // ---- Add and edit ----

    private void edit(Project existing) {
        Project p = existing != null ? existing : new Project();
        LocalDate start = existing != null ? existing.day(today)
                : screen == DAY_VIEW && openDay.isAfter(today) ? openDay : today;
        LocalDate[] chosen = {start};

        LinearLayout form = column();
        form.setPadding(dp(24), dp(12), dp(24), 0);
        EditText name = field("Work to do", p.name, false);
        EditText note = field("Note (optional)", p.note, true);
        form.addView(name);
        form.addView(note);

        // A finished project keeps the day it was finished, so its date is not offered.
        if (!p.isDone()) {
            Button date = new Button(this, null, android.R.attr.borderlessButtonStyle);
            date.setAllCaps(false);
            date.setTextSize(16);
            date.setTextColor(getColor(R.color.accent));
            date.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            date.setPadding(dp(4), 0, dp(4), 0);
            date.setText("Day: " + dayName(start));
            date.setOnClickListener(v -> pickDate(chosen[0], today, d -> {
                chosen[0] = d;
                date.setText("Day: " + dayName(d));
            }));
            form.addView(date, new LinearLayout.LayoutParams(FILL, dp(52)));
        }
        CheckBox urgent = new CheckBox(this);
        urgent.setText("Urgent");
        urgent.setTextSize(16);
        urgent.setChecked(p.urgent);
        form.addView(urgent, new LinearLayout.LayoutParams(FILL, dp(48)));
        AlertDialog[] shown = {null};
        if (!projectOf(p).isEmpty()) {
            form.addView(link("Open project: " + projectOf(p), 16, R.color.accent, v -> {
                shown[0].dismiss();
                openProject(store.workOfStep(p.stepId).id, 0);
            }), new LinearLayout.LayoutParams(FILL, dp(48)));
        }
        ScrollView holder = new ScrollView(this);
        holder.addView(form);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add to checklist" : "Edit entry")
                .setView(holder)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null);
        if (existing != null) b.setNeutralButton("Delete", (d, w) -> confirmDelete(existing));
        AlertDialog dialog = b.create();
        shown[0] = dialog;
        if (existing == null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = name.getText().toString().trim();
            if (title.isEmpty()) {
                name.setError("Enter what needs to be done");
                return;
            }
            p.name = title;
            p.urgent = urgent.isChecked();
            p.note = note.getText().toString().trim();
            // Correcting only the text must not wipe out how late a project is.
            if (p.planned == null || !chosen[0].equals(start)) p.planned = chosen[0];
            store.save(p);
            dialog.dismiss();
            refresh();
        });
    }

    private void confirmDelete(Project p) {
        confirm("Delete this entry?", p.name, () -> {
            store.delete(p);
            refresh();
        });
    }

    void confirm(String question, String about, Runnable delete) {
        new AlertDialog.Builder(this)
                .setTitle(question)
                .setMessage(about)
                .setPositiveButton("Delete", (d, w) -> delete.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    void pickDate(LocalDate start, LocalDate earliest, Consumer<LocalDate> chosen) {
        DatePickerDialog d = new DatePickerDialog(this,
                (v, y, m, day) -> chosen.accept(LocalDate.of(y, m + 1, day)),
                start.getYear(), start.getMonthValue() - 1, start.getDayOfMonth());
        d.getDatePicker().setFirstDayOfWeek(Periods.FIRST_DAY_OF_WEEK.getValue() % 7 + 1);
        if (earliest != null) {
            d.getDatePicker().setMinDate(earliest.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        }
        d.show();
    }

    // ---- Morning reminder ----

    private String clockTime(int minute) {
        return LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern(
                DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.ENGLISH));
    }

    private void pickReminder() {
        int minute = settings.reminder();
        int start = minute < 0 ? 8 * 60 : minute;
        TimePickerDialog d = new TimePickerDialog(this, (v, h, m) -> setReminder(h * 60 + m),
                start / 60, start % 60, DateFormat.is24HourFormat(this));
        if (minute >= 0) d.setButton(TimePickerDialog.BUTTON_NEUTRAL, "Turn off", (x, w) -> setReminder(-1));
        d.show();
    }

    void setReminder(int minute) {
        settings.setReminder(minute);
        Reminder.schedule(this);
        if (minute < 0) {
            Toast.makeText(this, "Morning reminder is off", Toast.LENGTH_LONG).show();
        } else if (Reminder.allowed(this)) {
            Toast.makeText(this, "Reminder every day around " + clockTime(minute), Toast.LENGTH_LONG).show();
        } else if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
        } else {
            reminderBlocked();
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != NOTIFY) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) setReminder(settings.reminder());
        else reminderBlocked();
    }

    private void reminderBlocked() {
        settings.setReminder(-1);
        Reminder.schedule(this);
        message("Reminder is off", "Notifications are blocked for this app. Allow them in your phone's "
                + "settings under Apps, MOFA Work, Notifications. Then set the reminder again.");
    }

    // ---- Backup ----

    private void showMore() {
        int minute = settings.reminder();
        String reminder = "Morning reminder: " + (minute < 0 ? "off"
                : clockTime(minute) + (Reminder.allowed(this) ? "" : " (blocked in phone settings)"));
        new AlertDialog.Builder(this)
                .setTitle("More")
                .setItems(new String[] {reminder, "Export everything to a file", "Restore from a file"}, (d, which) -> {
                    if (which == 0) pickReminder();
                    else if (which == 1) startExport();
                    else startRestore();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void backupCard() {
        LinearLayout card = card(false);
        LocalDate last = settings.lastBackup();
        card.addView(text("Time to back up", 18, R.color.text, true));
        card.addView(text(last == null ? "You have not made a backup in the last " + Settings.BACKUP_DAYS + " days."
                : "Your last backup was on " + shortDate(last) + ".", 15, R.color.muted, false));
        LinearLayout buttons = row();
        buttons.addView(link("Export now", 16, R.color.accent, v -> startExport()), new LinearLayout.LayoutParams(0, dp(48), 1));
        buttons.addView(link("Remind me tomorrow", 16, R.color.accent, v -> {
            settings.snoozeBackup(today.plusDays(1));
            refresh();
        }), new LinearLayout.LayoutParams(WRAP, dp(48)));
        card.addView(buttons);
        content.addView(card, cardParams());
    }

    private void startExport() {
        openPicker(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "mofa-work-backup-" + now() + ".json"), EXPORT);
    }

    private void startRestore() {
        // Any type: many file apps do not recognise .json and would grey the backup out.
        openPicker(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), RESTORE);
    }

    private void openPicker(Intent i, int request) {
        try {
            startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), request);
        } catch (ActivityNotFoundException e) {
            message("No file app found", "This phone has no app for choosing files.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (request == EXPORT) export(data.getData());
        else if (request == RESTORE) restore(data.getData());
    }

    private void export(Uri file) {
        List<Project> all = store.all();
        List<Work> works = store.works();
        // "wt" empties the file first, in case an older, longer backup is being overwritten.
        try (OutputStream out = getContentResolver().openOutputStream(file, "wt")) {
            if (out == null) throw new FileNotFoundException();
            out.write(Backup.write(all, works));
        } catch (IOException | RuntimeException e) {
            message("Backup not saved", "The file could not be written. Try another folder.");
            return;
        }
        settings.backedUp(today);
        refresh();
        Toast.makeText(this, "Backup saved: " + contents(all, works), Toast.LENGTH_LONG).show();
    }

    private void restore(Uri file) {
        Backup.Data found;
        try (InputStream in = getContentResolver().openInputStream(file)) {
            if (in == null) throw new FileNotFoundException();
            found = Backup.read(in);
        } catch (IOException | RuntimeException e) {
            message("Cannot restore", "This file is not a readable MOFA Work backup. Nothing has changed.");
            return;
        }
        String effect = "It will replace " + contents(store.all(), found.works == null ? null : store.works())
                + " now in the app.";
        if (found.works == null) effect += " This is an older backup that has only the checklist, so your Projects tab will not change.";
        new AlertDialog.Builder(this)
                .setTitle("Restore this backup?")
                .setMessage("The backup has " + contents(found.projects, found.works) + ".\n\n" + effect)
                .setPositiveButton("Restore", (d, w) -> {
                    store.replaceAll(found.projects, found.works);
                    work.openId = 0;
                    refresh();
                    Toast.makeText(this, "Restored " + contents(found.projects, found.works), Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String contents(List<Project> projects, List<Work> works) {
        int n = projects.size();
        String s = n + (n == 1 ? " checklist entry" : " checklist entries");
        if (works == null) return s;
        return s + " and " + works.size() + (works.size() == 1 ? " project" : " projects");
    }

    private void message(String title, String body) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("OK", null).show();
    }

    // ---- Small view helpers ----

    String dayName(LocalDate d) {
        String date = shortDate(d);
        if (d.equals(today)) return "Today, " + date;
        if (d.equals(today.plusDays(1))) return "Tomorrow, " + date;
        return date;
    }

    EditText field(String hint, String value, boolean multiline) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSelection(value.length());
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        return e;
    }

    TextView emptyLine(String s) {
        TextView t = text(s, 15, R.color.muted, false);
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    LinearLayout card(boolean priority) {
        LinearLayout c = column();
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(rounded(R.color.card, priority ? R.color.accent : R.color.line));
        return c;
    }

    LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, WRAP);
        lp.setMargins(0, dp(6), 0, dp(6));
        return lp;
    }

    GradientDrawable rounded(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(getColor(fill));
        g.setCornerRadius(dp(12));
        if (stroke != 0) g.setStroke(dp(1), getColor(stroke));
        return g;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    TextView link(String label, int sp, int color, View.OnClickListener go) {
        TextView t = text(label, sp, color, true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setOnClickListener(go);
        return t;
    }

    void showKeyboard(EditText field) {
        field.requestFocus();
        field.post(() -> getSystemService(InputMethodManager.class).showSoftInput(field, 0));
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(getColor(color));
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
