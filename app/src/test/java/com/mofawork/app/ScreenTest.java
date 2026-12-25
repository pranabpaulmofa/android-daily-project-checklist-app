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
        find(root(), "Add project").performClick();
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertTrue("empty name is refused", dialog().isShowing());
        input(dialog().getWindow().getDecorView(), "Project name").setText("Visa file");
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
        find(root(), "Backup").performClick();
        android.widget.ListView menu = dialog().getListView();
        int at = choice.equals("Export") ? 0 : 1;
        assertTrue(menu.getAdapter().getItem(at).toString().startsWith(choice.equals("Export") ? "Export" : "Restore"));
        Shadows.shadowOf(menu).performItemClick(at);
        ShadowLooper.idleMainLooper();
        android.content.Intent asked = Shadows.shadowOf(c.get()).getNextStartedActivityForResult().intent;
        assertEquals(at == 0 ? android.content.Intent.ACTION_CREATE_DOCUMENT
                : android.content.Intent.ACTION_OPEN_DOCUMENT, asked.getAction());
        Shadows.shadowOf(c.get()).receiveResult(asked, android.app.Activity.RESULT_OK,
                new android.content.Intent().setData(android.net.Uri.fromFile(f)));
        ShadowLooper.idleMainLooper();
    }
    private String everything() {
        StringBuilder b = new StringBuilder();
        try (Store s = new Store(RuntimeEnvironment.getApplication())) {
            for (Project p : s.all()) b.append(p.name + "|" + p.note + "|" + p.planned + "|" + p.doneOn + "\n");
            for (Work w : s.works()) {
                b.append(w.title + "|" + w.note + "\n");
                for (java.util.List<Work.Step> g : w.stages) {
                    for (Work.Step x : g) b.append(" " + x.title + "|" + x.details + "|" + x.state + "|" + x.due + "|" + x.doneOn);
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
        String before = everything();
        assertTrue(before.contains("Finance opinion"));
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
                good.replace("2026-06-10", "2026-99-10"), good.replace("\"version\": 2", "\"version\": 3"),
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
        tap(root(), "Work details");
        tap(root(), "Add long project");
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
        openStep("Second"); tap(box(), "Edit or update"); tap(box(), "Done"); fillStep("Second");
        assertNotNull(find(root(), "Now: Third"));
        openStep("Third"); tap(box(), "Mark as done");
        assertNotNull(find(root(), "Completed"));

        c.get().onBackPressed();
        assertNotNull(find(root(), "Add long project"));
        assertFalse(c.get().isFinishing());
        tap(root(), "Treaty"); tap(root(), "Edit project");
        dialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); ShadowLooper.idleMainLooper();
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper();
        assertNotNull(find(root(), "No long projects yet"));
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
        tap(root(), "Work details");
        assertNotNull(find(root(), "No long projects yet"));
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
        assertNotNull(find(box(), "those will not change"));
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper();
        assertTrue(everything().contains("From 1.1"));
        assertTrue(everything().contains("Signing ceremony"));
    }

    private void workShots(String suffix) throws Exception {
        sampleWork(); open("2026-06-10");
        tap(root(), "Work details"); shot(root(), "work-list" + suffix + ".png");
        tap(root(), "Visa waiver agreement"); shot(root(), "work-chart" + suffix + ".png");
        ViewGroup sv = (ViewGroup) exact(root(), "Signing ceremony").getParent().getParent().getParent().getParent().getParent();
        ((android.widget.ScrollView) sv).scrollTo(0, 5000); shot(root(), "work-chart-end" + suffix + ".png");
        openStep("Legal opinion"); shot(box(), "work-menu" + suffix + ".png");
        tap(box(), "Edit or update"); shot(box(), "work-edit" + suffix + ".png");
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
        find(root(), "Add project").performClick();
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
