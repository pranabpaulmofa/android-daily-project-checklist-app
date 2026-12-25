package com.mofawork.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class Store extends SQLiteOpenHelper {
    Store(Context context) { super(context, "projects.db", null, 3); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE project (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, "
                + "note TEXT NOT NULL, planned TEXT NOT NULL, done_on TEXT)");
        onUpgrade(db, 1, 3);
    }

    /** Each step takes the tables from one version to the next, so nothing already entered is lost. */
    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if (from < 2) createWorkTables(db);
        if (from < 3) {
            db.execSQL("ALTER TABLE project ADD COLUMN urgent INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE project ADD COLUMN step_id INTEGER");
            db.execSQL("ALTER TABLE step ADD COLUMN started_by INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE TABLE step_update (id INTEGER PRIMARY KEY AUTOINCREMENT, step_id INTEGER NOT NULL, "
                    + "day TEXT NOT NULL, text TEXT NOT NULL)");
        }
    }

    private static void createWorkTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE work (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, note TEXT NOT NULL)");
        db.execSQL("CREATE TABLE step (id INTEGER PRIMARY KEY AUTOINCREMENT, work_id INTEGER NOT NULL, "
                + "stage INTEGER NOT NULL, title TEXT NOT NULL, details TEXT NOT NULL, state TEXT NOT NULL, "
                + "due TEXT, done_on TEXT)");
    }

    // ---- Long projects ----

    List<Work> works() {
        List<Work> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id FROM work ORDER BY id", null)) {
            while (c.moveToNext()) out.add(work(c.getLong(0)));
        }
        return out;
    }

    /** Null if it no longer exists. */
    Work work(long id) {
        String[] key = {Long.toString(id)};
        Work w = new Work();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT title, note FROM work WHERE id = ?", key)) {
            if (!c.moveToNext()) return null;
            w.id = id;
            w.title = c.getString(0);
            w.note = c.getString(1);
        }
        try (Cursor c = getReadableDatabase().rawQuery("SELECT stage, title, details, state, due, done_on, id, started_by "
                + "FROM step WHERE work_id = ? ORDER BY stage, id", key)) {
            int last = -1;
            while (c.moveToNext()) {
                Work.Step s = new Work.Step();
                s.title = c.getString(1);
                s.details = c.getString(2);
                s.state = Work.State.valueOf(c.getString(3));
                s.due = c.isNull(4) ? null : LocalDate.parse(c.getString(4));
                s.doneOn = c.isNull(5) ? null : LocalDate.parse(c.getString(5));
                if (c.getInt(0) == last) w.stages.get(w.stages.size() - 1).add(s);
                else w.insert(w.stages.size(), s);
                s.id = c.getLong(6);
                s.startedBy = c.getLong(7);
                last = c.getInt(0);
            }
        }
        try (Cursor c = getReadableDatabase().rawQuery("SELECT u.step_id, u.day, u.text FROM step_update u "
                + "JOIN step s ON s.id = u.step_id WHERE s.work_id = ? ORDER BY u.id", key)) {
            while (c.moveToNext()) {
                Work.Update u = new Work.Update();
                u.day = LocalDate.parse(c.getString(1));
                u.text = c.getString(2);
                w.step(c.getLong(0)).updates.add(u);
            }
        }
        return w;
    }

    /** The project title for every step, by step id. */
    Map<Long, String> stepProjects() {
        Map<Long, String> out = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT s.id, w.title FROM step s JOIN work w ON w.id = s.work_id", null)) {
            while (c.moveToNext()) out.put(c.getLong(0), c.getString(1));
        }
        return out;
    }

    /** The project that contains this step, or null. */
    Work workOfStep(long stepId) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT work_id FROM step WHERE id = ?",
                new String[] {Long.toString(stepId)})) {
            return c.moveToNext() ? work(c.getLong(0)) : null;
        }
    }

    /**
     * Saves the project together with its whole chart, or nothing if anything fails.
     * Checklist entries sent from its steps are ticked or unticked to match.
     */
    void save(Work w) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("title", w.title);
            v.put("note", w.note);
            if (w.id == 0) w.id = db.insertOrThrow("work", null, v);
            else db.update("work", v, "id = ?", new String[] {Long.toString(w.id)});
            deleteSteps(db, w.id);
            for (int i = 0; i < w.stages.size(); i++) {
                for (Work.Step s : w.stages.get(i)) {
                    ContentValues x = new ContentValues();
                    x.put("work_id", w.id);
                    x.put("stage", i);
                    x.put("title", s.title);
                    x.put("details", s.details);
                    x.put("state", s.state.name());
                    x.put("due", s.due == null ? null : s.due.toString());
                    x.put("done_on", s.doneOn == null ? null : s.doneOn.toString());
                    x.put("started_by", s.startedBy);
                    if (s.id != 0) x.put("id", s.id);
                    s.id = db.insertOrThrow("step", null, x);
                    for (Work.Update u : s.updates) {
                        ContentValues y = new ContentValues();
                        y.put("step_id", s.id);
                        y.put("day", u.day.toString());
                        y.put("text", u.text);
                        db.insertOrThrow("step_update", null, y);
                    }
                    String[] key = {Long.toString(s.id)};
                    if (s.state != Work.State.DONE) {
                        db.execSQL("UPDATE project SET done_on = NULL WHERE step_id = ?", key);
                    } else if (s.doneOn != null) {
                        db.execSQL("UPDATE project SET done_on = ? WHERE step_id = ?",
                                new String[] {s.doneOn.toString(), key[0]});
                    } else {
                        db.execSQL("UPDATE project SET done_on = ? WHERE step_id = ? AND done_on IS NULL",
                                new String[] {MainActivity.now().toString(), key[0]});
                    }
                }
            }
            unlinkMissingSteps(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void delete(Work w) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            deleteSteps(db, w.id);
            unlinkMissingSteps(db);
            db.delete("work", "id = ?", new String[] {Long.toString(w.id)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void deleteSteps(SQLiteDatabase db, long workId) {
        String[] key = {Long.toString(workId)};
        db.delete("step_update", "step_id IN (SELECT id FROM step WHERE work_id = ?)", key);
        db.delete("step", "work_id = ?", key);
    }

    /** An entry whose step was deleted stays on the checklist as an ordinary entry. */
    private static void unlinkMissingSteps(SQLiteDatabase db) {
        db.execSQL("UPDATE project SET step_id = NULL WHERE step_id NOT IN (SELECT id FROM step)");
    }

    // ---- Checklist ----

    /** The checklist entry sent from this step, or null. */
    Project entryOfStep(long stepId) {
        for (Project p : all()) if (stepId != 0 && p.stepId == stepId) return p;
        return null;
    }

    /** Ticks an entry, or unticks it with null. Returns the project that moved along with it, or null. */
    Work setDone(Project p, LocalDate doneOn) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            p.doneOn = doneOn;
            save(p);
            Work w = p.stepId == 0 ? null : workOfStep(p.stepId);
            if (w != null) {
                Work.Step s = w.step(p.stepId);
                if (doneOn == null) w.reopen(s);
                else w.finish(s, doneOn);
                save(w);
            }
            db.setTransactionSuccessful();
            return w;
        } finally {
            db.endTransaction();
        }
    }

    List<Project> all() {
        List<Project> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, name, note, planned, done_on, urgent, step_id FROM project ORDER BY planned, id", null)) {
            while (c.moveToNext()) {
                Project p = new Project();
                p.id = c.getLong(0);
                p.name = c.getString(1);
                p.note = c.getString(2);
                p.planned = LocalDate.parse(c.getString(3));
                p.doneOn = c.isNull(4) ? null : LocalDate.parse(c.getString(4));
                p.urgent = c.getInt(5) != 0;
                p.stepId = c.getLong(6);
                out.add(p);
            }
        }
        return out;
    }

    void save(Project p) {
        ContentValues v = new ContentValues();
        v.put("name", p.name);
        v.put("note", p.note);
        v.put("planned", p.planned.toString());
        v.put("done_on", p.doneOn == null ? null : p.doneOn.toString());
        v.put("urgent", p.urgent ? 1 : 0);
        v.put("step_id", p.stepId == 0 ? null : p.stepId);
        SQLiteDatabase db = getWritableDatabase();
        if (p.id == 0) p.id = db.insertOrThrow("project", null, v);
        else db.update("project", v, "id = ?", new String[] {Long.toString(p.id)});
    }

    /** Swaps everything. If anything fails, the old data stays. Null works leaves the long projects alone. */
    void replaceAll(List<Project> projects, List<Work> works) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("project", null, null);
            if (works != null) {
                db.delete("step_update", null, null);
                db.delete("step", null, null);
                db.delete("work", null, null);
                for (Work w : works) save(w);
            }
            // After the works, so that entries can point to their steps.
            for (Project p : projects) save(p);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void delete(Project p) {
        getWritableDatabase().delete("project", "id = ?", new String[] {Long.toString(p.id)});
    }
}
