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
