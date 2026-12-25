package com.mofawork.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Turns the project list into a backup file and back. */
class Backup {
    private static final String FORMAT = "mofa-work-backup";
    private static final int VERSION = 1;
    private static final int MAX_BYTES = 10 * 1024 * 1024;

    static byte[] write(List<Project> projects) throws IOException {
        try {
            JSONArray list = new JSONArray();
            for (Project p : projects) {
                JSONObject o = new JSONObject();
                o.put("name", p.name);
                o.put("note", p.note);
                o.put("planned", p.planned.toString());
                if (p.isDone()) o.put("doneOn", p.doneOn.toString());
                list.put(o);
            }
            return new JSONObject().put("format", FORMAT).put("version", VERSION).put("projects", list)
                    .toString(2).getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Reads the whole file or fails, so a damaged backup is never half restored. */
    static List<Project> read(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        for (int n; (n = in.read(chunk)) != -1; ) {
            bytes.write(chunk, 0, n);
            if (bytes.size() > MAX_BYTES) throw new IOException("Too large to be a backup");
        }
        try {
            JSONObject root = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            if (!FORMAT.equals(root.getString("format")) || root.getInt("version") > VERSION) {
                throw new IOException("Unknown backup format");
            }
            JSONArray list = root.getJSONArray("projects");
            List<Project> out = new ArrayList<>();
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                Project p = new Project();
                p.name = o.getString("name");
                p.note = o.getString("note");
                p.planned = LocalDate.parse(o.getString("planned"));
                if (o.has("doneOn")) p.doneOn = LocalDate.parse(o.getString("doneOn"));
                out.add(p);
            }
            return out;
        } catch (JSONException | DateTimeException e) {
            throw new IOException(e);
        }
    }
}
