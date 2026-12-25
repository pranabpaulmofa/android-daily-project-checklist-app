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

/** Turns the checklist and the long projects into a backup file and back. */
class Backup {
    private static final String FORMAT = "mofa-work-backup";
    private static final int VERSION = 2;
    private static final int MAX_BYTES = 10 * 1024 * 1024;

    static class Data {
        final List<Project> projects = new ArrayList<>();
        /** Null when the backup is from version 1.1, which had no long projects. */
        List<Work> works;
    }

    static byte[] write(List<Project> projects, List<Work> works) throws IOException {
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
            JSONArray workList = new JSONArray();
            for (Work w : works) {
                JSONArray stages = new JSONArray();
                for (List<Work.Step> stage : w.stages) {
                    JSONArray steps = new JSONArray();
                    for (Work.Step s : stage) {
                        JSONObject o = new JSONObject().put("title", s.title).put("details", s.details)
                                .put("state", s.state.name());
                        if (s.due != null) o.put("due", s.due.toString());
                        if (s.doneOn != null) o.put("doneOn", s.doneOn.toString());
                        steps.put(o);
                    }
                    stages.put(steps);
                }
                workList.put(new JSONObject().put("title", w.title).put("note", w.note).put("stages", stages));
            }
            return new JSONObject().put("format", FORMAT).put("version", VERSION).put("projects", list)
                    .put("longProjects", workList)
                    .toString(2).getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Reads the whole file or fails, so a damaged backup is never half restored. */
    static Data read(InputStream in) throws IOException {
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
            Data out = new Data();
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                Project p = new Project();
                p.name = o.getString("name");
                p.note = o.getString("note");
                p.planned = LocalDate.parse(o.getString("planned"));
                if (o.has("doneOn")) p.doneOn = LocalDate.parse(o.getString("doneOn"));
                out.projects.add(p);
            }
            if (root.getInt("version") >= 2) out.works = readWorks(root.getJSONArray("longProjects"));
            return out;
        } catch (JSONException | DateTimeException | IllegalArgumentException e) {
            throw new IOException(e);
        }
    }

    private static List<Work> readWorks(JSONArray list) throws JSONException, IOException {
        List<Work> out = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.getJSONObject(i);
            Work w = new Work();
            w.title = o.getString("title");
            w.note = o.getString("note");
            JSONArray stages = o.getJSONArray("stages");
            for (int j = 0; j < stages.length(); j++) {
                JSONArray steps = stages.getJSONArray(j);
                if (steps.length() == 0 || steps.length() > Work.MAX_SIDE_BY_SIDE) throw new IOException("Bad stage");
                List<Work.Step> stage = new ArrayList<>();
                for (int k = 0; k < steps.length(); k++) {
                    JSONObject x = steps.getJSONObject(k);
                    Work.Step s = new Work.Step();
                    s.title = x.getString("title");
                    s.details = x.getString("details");
                    s.state = Work.State.valueOf(x.getString("state"));
                    if (x.has("due")) s.due = LocalDate.parse(x.getString("due"));
                    if (x.has("doneOn")) s.doneOn = LocalDate.parse(x.getString("doneOn"));
                    stage.add(s);
                }
                w.stages.add(stage);
            }
            out.add(w);
        }
        return out;
    }
}
