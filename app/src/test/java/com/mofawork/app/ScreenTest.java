package com.mofawork.app;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.time.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h851dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenTest {
    private ActivityController<MainActivity> c;

    private static void date(String s) {
        MainActivity.clock = Clock.fixed(LocalDate.parse(s).atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    }
    private void open(String day) {
        date(day);
        c = Robolectric.buildActivity(MainActivity.class).setup();
    }
    private void seed(String name, String note, String planned, String done) {
        try (Store s = new Store(RuntimeEnvironment.getApplication())) {
            Project p = new Project();
            p.name = name; p.note = note; p.planned = LocalDate.parse(planned);
            p.doneOn = done == null ? null : LocalDate.parse(done);
            s.save(p);
        }
    }
    private View root() { return c.get().getWindow().getDecorView(); }
    private static View find(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null; // the pages beside the current one
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(text)) return v;
        if (v.getContentDescription() != null && v.getContentDescription().toString().contains(text)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }
    private static EditText input(View v, String hint) {
        if (v instanceof EditText && hint.contentEquals(((EditText) v).getHint())) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            EditText f = input(((ViewGroup) v).getChildAt(i), hint);
            if (f != null) return f;
        }
        return null;
    }
    private void shot(View v, String file) throws Exception {
        ShadowLooper.idleMainLooper();
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        new File("build/shots").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/shots/" + file)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
    private AlertDialog dialog() { return (AlertDialog) ShadowDialog.getLatestDialog(); }

    @After public void close() { if (c != null) c.pause().stop().destroy(); MainActivity.clock = null; }

    @Test public void addTickUntickAndCarryOver() {
        open("2026-12-22");
        find(root(), "Add to checklist").performClick();
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertTrue("empty name is refused", dialog().isShowing());
        input(dialog().getWindow().getDecorView(), "Work to do").setText("Visa file");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertFalse(dialog().isShowing());
        assertNotNull(find(root(), "0 of 1 done"));

        // Left open past midnight.
        date("2026-12-24");
        RuntimeEnvironment.getApplication().sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_TIME_TICK));
        ShadowLooper.idleMainLooper();
        assertNotNull(find(root(), "2 days late, planned Tue 22 Dec"));

        // Fixing the text keeps the delay.
        ((View) find(root(), "2 days late").getParent()).performClick();
        input(dialog().getWindow().getDecorView(), "Note (optional)").setText("File 12");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertNotNull(find(root(), "File 12"));
        assertNotNull(find(root(), "2 days late"));

        ((CheckBox) find(root(), "Visa file, not done")).performClick();
        assertNotNull(find(root(), "1 of 1 done"));
        ((CheckBox) find(root(), "Visa file, done")).performClick();
        assertNotNull(find(root(), "0 of 1 done"));

        // Survives closing the app.
        c.pause().stop().destroy();
        open("2026-12-25");
        assertNotNull(find(root(), "3 days late"));

        ((View) find(root(), "3 days late").getParent()).performClick();
        dialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        ShadowLooper.idleMainLooper();
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertNull(find(root(), "Visa file"));
    }

    private void pick(String choice, File f) {
        find(root(), "More").performClick();
        android.widget.ListView menu = dialog().getListView();
        int at = choice.equals("Export") ? 1 : 2;
        assertTrue(menu.getAdapter().getItem(at).toString().startsWith(choice.equals("Export") ? "Export" : "Restore"));
        Shadows.shadowOf(menu).performItemClick(at);
        ShadowLooper.idleMainLooper();
        android.content.Intent asked = Shadows.shadowOf(c.get()).getNextStartedActivityForResult().intent;
        assertEquals(at == 1 ? android.content.Intent.ACTION_CREATE_DOCUMENT
                : android.content.Intent.ACTION_OPEN_DOCUMENT, asked.getAction());
        Shadows.shadowOf(c.get()).receiveResult(asked, android.app.Activity.RESULT_OK,
                new android.content.Intent().setData(android.net.Uri.fromFile(f)));
        ShadowLooper.idleMainLooper();
    }
    private String everything() {
        StringBuilder b = new StringBuilder();
        try (Store s = new Store(RuntimeEnvironment.getApplication())) {
            for (Project p : s.all()) b.append(p.name + "|" + p.note + "|" + p.planned + "|" + p.doneOn + "|" + p.urgent + "|" + p.stepId + "\n");
            for (Work w : s.works()) {
                b.append(w.title + "|" + w.note + "\n");
                for (java.util.List<Work.Step> g : w.stages) {
                    for (Work.Step x : g) b.append(" " + x.title + "|" + x.details + "|" + x.state + "|" + x.due + "|" + x.doneOn + "|" + x.id + "|" + x.startedBy + "|" + x.updates.stream().map(u -> u.day + u.text).collect(java.util.stream.Collectors.toList()));
                    b.append("\n");
                }
            }
        }
        return b.toString();
    }

    @Test public void exportThenRestore() throws Exception {
        sample();
        seed("\u09ad\u09bf\u09b8\u09be \"file\"", "line 1\nline 2", "2026-06-12", "2026-06-10");
        sampleWork();
        link("Legal opinion", true);
        String before = everything();
        assertTrue(before.contains("Finance opinion") && before.contains("reply promised"));
        open("2026-06-10");
        File f = File.createTempFile("backup", ".json");
        java.nio.file.Files.write(f.toPath(), new byte[50000]); // an older, longer file
        pick("Export", f);

        try (Store s = new Store(RuntimeEnvironment.getApplication())) { s.replaceAll(new java.util.ArrayList<>(), new java.util.ArrayList<>()); }
        seed("Added later", "", "2026-06-10", null);
        String later = everything();

        pick("Restore", f);
        dialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertEquals("cancel changes nothing", later, everything());
        pick("Restore", f);
        shot(dialog().getWindow().getDecorView(), "restore.png");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(before, everything());
        assertNotNull(find(root(), "3 days late"));
        assertNull(find(root(), "Added later"));
    }

    @Test public void damagedBackupChangesNothing() throws Exception {
        seed("Keep me", "", "2026-06-10", null);
        String before = everything();
        open("2026-06-10");
        String good = new String(Backup.write(new Store(RuntimeEnvironment.getApplication()).all(), new Store(RuntimeEnvironment.getApplication()).works()), "UTF-8");
        for (String bad : new String[] {"", "hello", "{}", good.substring(0, good.length() - 5),
                good.replace("2026-06-10", "2026-99-10"), good.replace("\"version\": 3", "\"version\": 4"),
                good.replace("\"longProjects\": []", "\"longProjects\": [{\"title\":\"x\",\"note\":\"\",\"stages\":[[]]}]")}) {
            assertNotEquals(good, bad);
            File f = File.createTempFile("bad", ".json");
            java.nio.file.Files.write(f.toPath(), bad.getBytes("UTF-8"));
            pick("Restore", f);
            assertNull("no restore offered", find(dialog().getWindow().getDecorView(), "Restore this backup?"));
            assertNotNull(find(dialog().getWindow().getDecorView(), "Nothing has changed"));
            dialog().dismiss();
            assertEquals(before, everything());
        }
    }

    private static Work.Step step(String title, String details, Work.State state, String due, String done) {
        Work.Step x = new Work.Step();
        x.title = title; x.details = details; x.state = state;
        x.due = due == null ? null : LocalDate.parse(due);
        x.doneOn = done == null ? null : LocalDate.parse(done);
        return x;
    }
    private void sampleWork() {
        Work w = new Work();
        w.title = "Visa waiver agreement";
        w.note = "Agreement for official passport holders.";
        w.insert(0, step("Proposal received", "Letter from the embassy with a first draft.", Work.State.DONE, null, "2026-03-02"));
        w.insert(1, step("Draft prepared", "", Work.State.DONE, null, "2026-04-15"));
        w.insert(2, step("Legal opinion", "Sent on 20 May, reminder given.", Work.State.NOW, "2026-06-05", null));
        w.stages.get(2).add(step("Finance opinion", "Received, no objection.", Work.State.DONE, null, "2026-06-01"));
        w.insert(3, step("Send final text to embassy", "", Work.State.NEXT, "2026-06-25", null));
        Work.Update u1 = new Work.Update(), u2 = new Work.Update();
        u1.day = LocalDate.parse("2026-05-20"); u1.text = "Sent to legal wing";
        u2.day = LocalDate.parse("2026-06-08"); u2.text = "Reminder sent, reply promised this week";
        w.stages.get(2).get(0).updates.addAll(java.util.List.of(u1, u2));
        w.insert(4, step("Signing ceremony", "Agree date and venue.", Work.State.NEXT, "2026-09-10", null));
        Work e = new Work();
        e.title = "Training programme for officers";
        try (Store s = new Store(RuntimeEnvironment.getApplication())) { s.save(w); s.save(e); }
    }
    private void tap(View where, String text) {
        for (View v = find(where, text); ; v = (View) v.getParent()) {
            if (v.hasOnClickListeners()) { v.performClick(); break; }
        }
        ShadowLooper.idleMainLooper();
    }
    private View box() { return dialog().getWindow().getDecorView(); }
    private void fillStep(String title) {
        input(box(), "Step, e.g. Draft sent to legal wing").setText(title);
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
    }

    @Test public void buildAndFollowAFlowChart() {
        open("2026-06-10");
        tap(root(), "Projects");
        tap(root(), "Add project");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertTrue("empty name is refused", dialog().isShowing());
        input(box(), "Project name").setText("Treaty");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        tap(root(), "Add step"); fillStep("First");
        tap(root(), "Add step"); fillStep("Second");
        tap(root(), "Add step"); fillStep("Third");
        assertNotNull(find(root(), "Now: First"));
        assertNotNull(find(root(), "Next: Second"));
        openStep("Second");
        tap(box(), "Add a step at the same time"); fillStep("Beside");
        assertNotNull(find(root(), "Next: Second + Beside"));

        Work w = only();
        assertEquals(3, w.stages.size());
        assertEquals(2, w.stages.get(1).size());
        openStep("First"); tap(box(), "Mark as done");
        assertNotNull(find(root(), "Now: Second + Beside"));
        assertEquals(LocalDate.parse("2026-06-10"), only().steps().get(0).doneOn);

        // Changing a step to Done in the form also moves the project on, once both are finished.
        openStep("Beside"); tap(box(), "Mark as done");
        assertNotNull(find(root(), "Now: Second"));
        openStep("Second"); tap(box(), "Edit step"); tap(box(), "Done"); fillStep("Second");
        assertNotNull(find(root(), "Now: Third"));
        openStep("Third"); tap(box(), "Mark as done");
        assertNotNull(find(root(), "Completed"));

        c.get().onBackPressed();
        assertNotNull(find(root(), "Add project"));
        assertFalse(c.get().isFinishing());
        tap(root(), "Treaty"); tap(root(), "Edit project");
        dialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); ShadowLooper.idleMainLooper();
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper();
        assertNotNull(find(root(), "No projects yet"));
    }
    private void link(String step, boolean urgent) {
        try (Store s = new Store(RuntimeEnvironment.getApplication())) {
            for (Work w : s.works()) for (Work.Step x : w.steps()) if (x.title.equals(step)) {
                Project p = new Project();
                p.name = x.title; p.stepId = x.id; p.urgent = urgent; p.planned = LocalDate.parse("2026-06-10");
                s.save(p);
            }
        }
    }
    private String states() {
        StringBuilder b = new StringBuilder();
        for (Work.Step x : only().steps()) b.append(x.state.name().equals("DONE") ? 'D' : x.state.name().equals("NOW") ? 'N' : '-');
        return b.toString();
    }

    @Test public void sendingAStepLinksItBothWays() {
        sampleWork(); open("2026-06-10");
        tap(root(), "Projects"); tap(root(), "Visa waiver agreement");
        openStep("Legal opinion"); tap(box(), "Send to checklist");
        ((android.app.DatePickerDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        openStep("Legal opinion");
        assertNotNull(find(box(), "On checklist: Today"));
        assertNotNull(find(box(), "Change checklist day"));
        dialog().dismiss();

        tap(root(), "Dashboard");
        assertNotNull(find(root(), "Project: Visa waiver agreement"));
        assertEquals("DDND--", states());
        ((CheckBox) find(root(), "Legal opinion, not done")).performClick();
        assertEquals("DDDDN-", states());
        // An accidental tick is undone completely.
        ((CheckBox) find(root(), "Legal opinion, done")).performClick();
        assertEquals("DDND--", states());

        // Finishing it in the project ticks the checklist, and reopening unticks it.
        tap(root(), "Projects"); openStep("Legal opinion"); tap(box(), "Mark as done");
        tap(root(), "Dashboard");
        assertNotNull(find(root(), "Legal opinion, done"));
        tap(root(), "Projects");
        if (exact(root(), "Legal opinion") == null) tap(root(), "Visa waiver agreement");
        openStep("Legal opinion"); tap(box(), "Edit step"); tap(box(), "Now"); fillStep("Legal opinion");
        tap(root(), "Dashboard");
        assertNotNull(find(root(), "Legal opinion, not done"));

        // Deleting the project keeps the entry as an ordinary one.
        try (Store s = new Store(RuntimeEnvironment.getApplication())) { s.delete(only()); }
        c.get().refresh();
        tap(root(), "Day");
        assertNotNull(find(root(), "Legal opinion, not done"));
        assertNull(find(root(), "Project: Visa"));
        ((CheckBox) find(root(), "Legal opinion, not done")).performClick();
        assertNotNull(find(root(), "Legal opinion, done"));
    }

    @Test public void updatesKeepTheirHistory() {
        sampleWork(); open("2026-06-10");
        tap(root(), "Projects"); tap(root(), "Visa waiver agreement");
        assertNotNull(find(root(), "Mon 8 Jun: Reminder sent"));
        openStep("Legal opinion"); tap(box(), "Add an update");
        input(box(), "What happened").setText("Opinion received");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper();
        assertNotNull(find(root(), "Wed 10 Jun: Opinion received"));
        openStep("Legal opinion");
        assertNotNull(find(box(), "Sent to legal wing"));
        tap(box(), "Opinion received");
        dialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); ShadowLooper.idleMainLooper();
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper();
        assertNull(find(root(), "Opinion received"));
        assertEquals(2, only().steps().get(2).updates.size());
    }

    @Test public void searchFindsEverything() throws Exception {
        sample(); sampleWork(); link("Legal opinion", true); open("2026-06-10");
        tap(root(), "Search");
        EditText q = input(root(), "Name, note or file number");
        q.setText("114 VISA");
        assertNotNull(find(root(), "Visa waiver agreement draft"));
        assertNull(find(root(), "Project: "));
        q.setText("promised");
        assertNotNull(find(root(), "Step: Legal opinion (Now)"));
        assertNull(exact(root(), "Checklist"));
        q.setText("zzz");
        assertNotNull(find(root(), "Nothing found"));
        q.setText("legal");
        shot(root(), "search.png");
        ((CheckBox) find(root(), "Legal opinion, not done")).performClick();
        assertEquals("legal", input(root(), "Name, note or file number").getText().toString());
        tap(root(), "Step: Legal opinion");
        assertNotNull("step opens", find(box(), "Add an update"));
        dialog().dismiss();
        assertNotNull(find(root(), "All projects"));
        tap(root(), "Search"); c.get().onBackPressed();
        assertNotNull(find(root(), "Weekly (priority)"));
    }

    @Test public void urgentComesFirst() throws Exception {
        sample(); sampleWork(); link("Legal opinion", false); open("2026-06-10");
        find(root(), "Add to checklist").performClick();
        input(box(), "Work to do").setText("Call the embassy");
        ((CheckBox) find(box(), "Urgent")).setChecked(true);
        shot(box(), "add-entry.png");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper();
        tap(root(), "Day");
        shot(root(), "urgent.png");
        ViewGroup card = (ViewGroup) find(root(), "Call the embassy, not done").getParent().getParent();
        assertNotNull("first row", find(card.getChildAt(1), "Call the embassy"));
        openEntry("Legal opinion"); shot(box(), "edit-entry.png");
        tap(box(), "Open project:");
        assertNotNull(find(root(), "All projects"));
    }
    private void openEntry(String name) { ((View) exact(root(), name).getParent()).performClick(); ShadowLooper.idleMainLooper(); }

    @Test public void backupReminderAppearsAfterAWeek() throws Exception {
        sample();
        open("2026-06-01"); assertNull(find(root(), "Time to back up"));
        date("2026-06-08"); c.pause().stop().start().resume(); assertNull(find(root(), "Time to back up"));
        date("2026-06-09"); c.pause().stop().start().resume(); assertNotNull(find(root(), "Time to back up"));
        shot(root(), "backup-card.png");
        tap(root(), "Remind me tomorrow"); assertNull(find(root(), "Time to back up"));
        date("2026-06-10"); c.pause().stop().start().resume(); assertNotNull(find(root(), "Time to back up"));
        pick("Export", File.createTempFile("backup", ".json"));
        assertNull(find(root(), "Time to back up"));
        date("2026-06-18"); c.pause().stop().start().resume(); assertNotNull(find(root(), "Wed 10 Jun"));
        assertNotNull(find(root(), "Time to back up"));
    }

    @Test public void morningReminder() {
        android.app.Application app = RuntimeEnvironment.getApplication();
        org.robolectric.shadows.ShadowAlarmManager alarms = Shadows.shadowOf(app.getSystemService(android.app.AlarmManager.class));
        android.app.NotificationManager nm = app.getSystemService(android.app.NotificationManager.class);
        open("2026-06-10");
        Shadows.shadowOf(nm).setNotificationsEnabled(true);
        assertNull(alarms.peekNextScheduledAlarm());
        c.get().setReminder(8 * 60);
        assertEquals(1, alarms.getScheduledAlarms().size());
        android.content.Intent fire = new android.content.Intent(Reminder.REMIND);
        new Reminder().onReceive(app, fire);
        assertEquals("silent when there is nothing to do", 0, Shadows.shadowOf(nm).size());
        sample();
        new Reminder().onReceive(app, fire);
        assertEquals("2 entries for today, 1 late", Shadows.shadowOf(nm).getNotification(1).extras.getString("android.text"));
        assertEquals("next day set", 1, alarms.getScheduledAlarms().size());
        new Reminder().onReceive(app, new android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED));
        assertEquals(1, alarms.getScheduledAlarms().size());

        c.get().setReminder(-1);
        assertEquals(0, alarms.getScheduledAlarms().size());

        // Refusing the permission leaves it off and says so.
        Shadows.shadowOf(nm).setNotificationsEnabled(false);
        c.get().setReminder(8 * 60);
        c.get().onRequestPermissionsResult(3, new String[] {"x"}, new int[] {android.content.pm.PackageManager.PERMISSION_DENIED});
        assertEquals(-1, new Settings(app).reminder());
        assertEquals(0, alarms.getScheduledAlarms().size());
        assertNotNull(find(box(), "Notifications are blocked"));
    }

    @Test public void updateFromVersion13KeepsProjects() {
        android.content.Context app = RuntimeEnvironment.getApplication();
        app.getDatabasePath("projects.db").getParentFile().mkdirs();
        android.database.sqlite.SQLiteDatabase old = app.openOrCreateDatabase("projects.db", 0, null);
        old.execSQL("CREATE TABLE project (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, note TEXT NOT NULL, planned TEXT NOT NULL, done_on TEXT)");
        old.execSQL("CREATE TABLE work (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, note TEXT NOT NULL)");
        old.execSQL("CREATE TABLE step (id INTEGER PRIMARY KEY AUTOINCREMENT, work_id INTEGER NOT NULL, stage INTEGER NOT NULL, title TEXT NOT NULL, details TEXT NOT NULL, state TEXT NOT NULL, due TEXT, done_on TEXT)");
        old.execSQL("INSERT INTO project (name, note, planned) VALUES ('Old entry', 'n', '2026-06-08')");
        old.execSQL("INSERT INTO work (title, note) VALUES ('Old project', '')");
        old.execSQL("INSERT INTO step (work_id, stage, title, details, state) VALUES (1, 0, 'Old step', 'd', 'NOW')");
        old.setVersion(2);
        old.close();
        open("2026-06-10");
        assertNotNull(find(root(), "Old entry"));
        tap(root(), "Projects");
        assertNotNull(find(root(), "Now: Old step"));
        link("Old step", false);
        c.get().refresh();
        tap(root(), "Dashboard");
        ((CheckBox) find(root(), "Old step, not done")).performClick();
        assertEquals("D", states());
    }

    @Test public void restoredLinksAreMadeSafe() throws Exception {
        String head = "{\"format\":\"mofa-work-backup\",\"version\":3,\"projects\":[";
        String entry = "{\"name\":\"e\",\"note\":\"\",\"planned\":\"2026-06-10\",\"stepId\":%d}";
        String step = "{\"id\":7,\"title\":\"s\",\"details\":\"\",\"state\":\"NOW\"}";
        String tail = "],\"longProjects\":[{\"title\":\"p\",\"note\":\"\",\"stages\":[[%s]]}]}";
        String ok = head + String.format(entry, 7) + "," + String.format(entry, 7) + "," + String.format(entry, 99) + String.format(tail, step);
        Backup.Data d = Backup.read(new java.io.ByteArrayInputStream(ok.getBytes("UTF-8")));
        assertEquals(7, d.projects.get(0).stepId);
        assertEquals(0, d.projects.get(1).stepId);
        assertEquals(0, d.projects.get(2).stepId);
        String twice = head + String.format(tail, step + "," + step);
        assertThrows(java.io.IOException.class, () -> Backup.read(new java.io.ByteArrayInputStream(twice.getBytes("UTF-8"))));
    }

    /** A real touch, delivered through the whole window. Slow means no fling. */
    private void drag(float fromX, float fromY, float dx, float dy, long ms, boolean lift) {
        long t = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i <= 10; i++) {
            int action = i == 0 ? android.view.MotionEvent.ACTION_DOWN : android.view.MotionEvent.ACTION_MOVE;
            touch(t, t + ms * i / 10, action, fromX + dx * i / 10, fromY + dy * i / 10);
        }
        touch(t, t + ms, lift ? android.view.MotionEvent.ACTION_UP : android.view.MotionEvent.ACTION_CANCEL, fromX + dx, fromY + dy);
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
    }
    private void touch(long down, long now, int action, float x, float y) {
        android.view.MotionEvent e = android.view.MotionEvent.obtain(down, now, action, x, y, 0);
        root().dispatchTouchEvent(e);
        e.recycle();
    }
    private String tab() {
        for (String s : new String[] {"Dashboard", "Day", "Projects"}) if (exact(root(), s).isSelected()) return s;
        return "none";
    }

    @Test public void slidingChangesTabs() {
        sample(); open("2026-06-10");
        ShadowLooper.idleMainLooper();
        android.widget.ScrollView sv = (android.widget.ScrollView) exact(root(), "Weekly (priority)").getParent().getParent().getParent().getParent();
        View page = sv;
        String before = everything();
        drag(600, 900, 400, 0, 200, true); assertEquals("nothing left of Dashboard", "Dashboard", tab());
        assertEquals(0, page.getTranslationX(), 0);
        drag(600, 900, -100, 0, 2000, true); assertEquals("too short and slow", "Dashboard", tab());
        drag(600, 900, -500, 0, 200, false); assertEquals("cancelled by the system", "Dashboard", tab());
        drag(500, 1200, -60, -600, 300, true); assertEquals("mostly vertical", "Dashboard", tab());
        assertTrue("still scrolls", sv.getScrollY() > 0);
        drag(600, 900, -500, 40, 2000, true); assertEquals("Day", tab());
        assertEquals("Dashboard is out of view", View.INVISIBLE, page.getVisibility());

        // Half way through, both pages are in view side by side, and the next one is ready.
        long t = android.os.SystemClock.uptimeMillis();
        touch(t, t, android.view.MotionEvent.ACTION_DOWN, 700, 1400);
        for (int i = 1; i <= 10; i++) touch(t, t + i * 16, android.view.MotionEvent.ACTION_MOVE, 700 - 40 * i, 1400);
        assertNotNull(find(root(), "Today, Wed 10 Jun"));
        assertNotNull(find(root(), "No projects yet"));
        try { shot(root(), "sliding.png"); } catch (Exception e) { throw new RuntimeException(e); }
        touch(t, t + 160, android.view.MotionEvent.ACTION_UP, 300, 1400);
        assertEquals("tab changes the moment the finger lifts", "Projects", tab());
        ShadowLooper.idleMainLooper(Pager.LONGEST_MS + 20, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertNull("settled within a fifth of a second", find(root(), "Today, Wed 10 Jun"));
        drag(200, 1400, 500, 0, 200, true); assertEquals("Day", tab());

        // Another day is forgotten on leaving, as before.
        tap(root(), "Next day"); assertNotNull(find(root(), "Tomorrow, Thu 11 Jun"));
        drag(200, 1400, 500, 0, 200, true);
        drag(600, 1400, -500, 0, 200, true);
        assertNotNull(find(root(), "Today, Wed 10 Jun"));
        // From the empty space below a short list, and with a quick short flick.
        drag(600, 1400, -200, 0, 60, true); assertEquals("Projects", tab());
        assertNotNull(find(root(), "Add project"));
        drag(600, 1400, -500, 0, 200, true); assertEquals("nothing right of Projects", "Projects", tab());
        drag(200, 1400, 500, 0, 200, true); assertEquals("Day", tab());
        // Starting on a tick box must not tick it.
        View box = find(root(), "Reply to embassy letter, not done");
        int[] at = new int[2]; box.getLocationInWindow(at);
        drag(at[0] + 20, at[1] + 20, 500, 0, 200, true); assertEquals("Dashboard", tab());
        assertEquals(before, everything());
        // Each tab remembers its place. Back at the top, an ordinary tap still works.
        assertTrue(sv.getScrollY() > 0);
        sv.scrollTo(0, 0);
        ShadowLooper.idleMainLooper();
        box = find(root(), "Reply to embassy letter, not done");
        box.getLocationInWindow(at);
        drag(at[0] + 20, at[1] + 20, 0, 0, 50, true);
        assertNotNull(find(root(), "Reply to embassy letter, done"));
        tap(root(), "Search"); drag(600, 1400, -500, 0, 200, true); assertEquals("none", tab());
    }

    private Work only() {
        try (Store s = new Store(RuntimeEnvironment.getApplication())) { return s.works().get(0); }
    }
    /** Finds the chart box, whose title is exactly this text. */
    private void openStep(String title) {
        View v = exact(root(), title);
        ((View) v.getParent()).performClick();
        ShadowLooper.idleMainLooper();
    }
    private static View exact(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(text)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = exact(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }

    @Test public void updateFromVersion11KeepsTheChecklist() {
        android.content.Context app = RuntimeEnvironment.getApplication();
        app.getDatabasePath("projects.db").getParentFile().mkdirs();
        android.database.sqlite.SQLiteDatabase old = app.openOrCreateDatabase("projects.db", 0, null);
        old.execSQL("CREATE TABLE project (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, "
                + "note TEXT NOT NULL, planned TEXT NOT NULL, done_on TEXT)");
        old.execSQL("INSERT INTO project (name, note, planned) VALUES ('Old entry', 'n', '2026-06-08')");
        old.setVersion(1);
        old.close();
        open("2026-06-10");
        assertNotNull(find(root(), "Old entry"));
        assertNotNull(find(root(), "2 days late"));
        tap(root(), "Projects");
        assertNotNull(find(root(), "No projects yet"));
        sampleWork();
        assertTrue(everything().contains("Signing ceremony"));
    }

    @Test public void version11BackupLeavesWorkDetailsAlone() throws Exception {
        sampleWork();
        open("2026-06-10");
        File f = File.createTempFile("old", ".json");
        java.nio.file.Files.write(f.toPath(), ("{\"format\":\"mofa-work-backup\",\"version\":1,\"projects\":"
                + "[{\"name\":\"From 1.1\",\"note\":\"\",\"planned\":\"2026-06-10\"}]}").getBytes("UTF-8"));
        pick("Restore", f);
        assertNotNull(find(box(), "your Projects tab will not change"));
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper();
        assertTrue(everything().contains("From 1.1"));
        assertTrue(everything().contains("Signing ceremony"));
    }

    private void workShots(String suffix) throws Exception {
        sampleWork(); open("2026-06-10");
        tap(root(), "Projects"); shot(root(), "work-list" + suffix + ".png");
        tap(root(), "Visa waiver agreement"); shot(root(), "work-chart" + suffix + ".png");
        ViewGroup sv = (ViewGroup) exact(root(), "Signing ceremony").getParent().getParent().getParent().getParent().getParent();
        ((android.widget.ScrollView) sv).scrollTo(0, 5000); shot(root(), "work-chart-end" + suffix + ".png");
        openStep("Legal opinion"); shot(box(), "work-menu" + suffix + ".png");
        tap(box(), "Edit step"); shot(box(), "work-edit" + suffix + ".png");
    }
    @Test public void workShotsDay() throws Exception { workShots(""); }
    @Test @Config(qualifiers = "w393dp-h851dp-night-xhdpi") public void workShotsNight() throws Exception { workShots("-night"); }

    private void sample() {
        seed("Visa waiver agreement draft", "File 114, waiting for legal wing", "2026-06-07", null);
        seed("Reply to embassy letter", "", "2026-06-10", null);
        seed("Update delegation list", "", "2026-06-10", "2026-06-10");
        seed("Briefing note for Friday meeting", "Two pages", "2026-06-11", null);
        seed("Monthly progress report", "", "2026-06-28", null);
        seed("Budget proposal", "", "2026-09-15", null);
        seed("Annual conference", "", "2027-02-10", null);
    }
    @Test public void shots() throws Exception {
        sample(); open("2026-06-10");
        shot(root(), "dashboard.png");
        assertNotNull(find(root(), "Next year onward"));
        find(root(), "Add to checklist").performClick();
        shot(dialog().getWindow().getDecorView(), "add.png");
        dialog().dismiss();
        root().findViewById(android.R.id.content);
        ViewGroup tabs = (ViewGroup) find(root(), "Dashboard").getParent();
        tabs.getChildAt(1).performClick();
        shot(root(), "day.png");
        find(root(), "Next day").performClick();
        assertNotNull(find(root(), "Tomorrow, Thu 11 Jun"));
        assertNotNull(find(root(), "Briefing note"));
        assertNull(find(root(), "Reply to embassy"));
    }
    @Test @Config(qualifiers = "w393dp-h851dp-night-xhdpi") public void nightShot() throws Exception {
        sample(); open("2026-06-10"); shot(root(), "night.png");
    }
}
