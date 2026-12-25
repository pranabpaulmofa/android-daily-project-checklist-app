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
    Store(Context context) { super(context, "projects.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE project (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, "
                + "note TEXT NOT NULL, planned TEXT NOT NULL, done_on TEXT)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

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

    /** Swaps the whole list. If anything fails, the old list stays. */
    void replaceAll(List<Project> projects) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("project", null, null);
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
