package com.mofawork.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

class Store extends SQLiteOpenHelper {
    Store(Context context) { super(context, "projects.db", null, 2); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE project (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, "
                + "note TEXT NOT NULL, planned TEXT NOT NULL, done_on TEXT)");
        createWorkTables(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if (from < 2) createWorkTables(db);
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
        try (Cursor c = getReadableDatabase().rawQuery("SELECT stage, title, details, state, due, done_on "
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
                last = c.getInt(0);
            }
        }
        return w;
    }

    /** Saves the project together with its whole chart, or nothing if anything fails. */
    void save(Work w) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("title", w.title);
            v.put("note", w.note);
            if (w.id == 0) w.id = db.insertOrThrow("work", null, v);
            else db.update("work", v, "id = ?", new String[] {Long.toString(w.id)});
            db.delete("step", "work_id = ?", new String[] {Long.toString(w.id)});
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
                    db.insertOrThrow("step", null, x);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void delete(Work w) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("step", "work_id = ?", new String[] {Long.toString(w.id)});
            db.delete("work", "id = ?", new String[] {Long.toString(w.id)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ---- Checklist ----

    List<Project> all() {
        List<Project> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, name, note, planned, done_on FROM project ORDER BY planned, id", null)) {
            while (c.moveToNext()) {
                Project p = new Project();
                p.id = c.getLong(0);
                p.name = c.getString(1);
                p.note = c.getString(2);
                p.planned = LocalDate.parse(c.getString(3));
                p.doneOn = c.isNull(4) ? null : LocalDate.parse(c.getString(4));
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
            for (Project p : projects) save(p);
            if (works != null) {
                db.delete("step", null, null);
                db.delete("work", null, null);
                for (Work w : works) save(w);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void delete(Project p) {
        getWritableDatabase().delete("project", "id = ?", new String[] {Long.toString(p.id)});
    }
}
