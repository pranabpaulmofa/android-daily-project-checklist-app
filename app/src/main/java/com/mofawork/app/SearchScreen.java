package com.mofawork.app;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import com.mofawork.app.Work.Step;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Finds checklist entries, projects and steps that contain every word typed. */
class SearchScreen {
    private static final int MOST_ENTRIES = 50;

    private final MainActivity a;
    private final Store store;
    String query = "";

    SearchScreen(MainActivity activity, Store store) {
        a = activity;
        this.store = store;
    }

    void show(LinearLayout content) {
        EditText box = a.field("Name, note or file number", query, false);
        box.setInputType(InputType.TYPE_CLASS_TEXT);
        content.addView(box);
        LinearLayout results = a.column();
        content.addView(results);
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                find(results);
            }
        });
        find(results);
        if (query.isEmpty()) a.showKeyboard(box);
    }

    static boolean matches(String query, String... fields) {
        String all = String.join("\n", fields).toLowerCase(Locale.ROOT);
        for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) if (!all.contains(word)) return false;
        return true;
    }

    private void find(LinearLayout results) {
        results.removeAllViews();
        if (query.trim().isEmpty()) {
            results.addView(a.emptyLine("Type a word to search your checklist, projects and steps."));
            return;
        }
        List<Project> entries = new ArrayList<>();
        for (Project p : store.all()) if (matches(query, p.name, p.note, a.projectOf(p))) entries.add(p);
        // Open work first, then the most recent.
        entries.sort(Comparator.comparing(Project::isDone)
                .thenComparing(p -> p.day(a.today()), Comparator.reverseOrder()));
        if (!entries.isEmpty()) {
            LinearLayout card = a.card(false);
            card.addView(a.text("Checklist", 18, R.color.text, true));
            for (Project p : entries.subList(0, Math.min(MOST_ENTRIES, entries.size()))) {
                card.addView(a.text(a.dayName(p.day(a.today())), 14, R.color.accent, true));
                card.addView(a.projectRow(p));
            }
            if (entries.size() > MOST_ENTRIES) {
                card.addView(a.emptyLine((entries.size() - MOST_ENTRIES) + " more. Add another word to narrow the search."));
            }
            results.addView(card, a.cardParams());
        }

        boolean found = !entries.isEmpty();
        for (Work w : store.works()) {
            List<Step> steps = new ArrayList<>();
            for (Step s : w.steps()) {
                StringBuilder updates = new StringBuilder();
                for (Work.Update u : s.updates) updates.append(u.text).append('\n');
                if (matches(query, s.title, s.details, updates.toString())) steps.add(s);
            }
            if (steps.isEmpty() && !matches(query, w.title, w.note)) continue;
            found = true;
            LinearLayout card = a.card(false);
            card.addView(line("Project: " + w.title, 18, R.color.text, v -> a.openProject(w.id, 0)));
            for (Step s : steps) {
                card.addView(line("Step: " + s.title + " (" + WorkScreen.label(s.state) + ")", 16, R.color.accent,
                        v -> a.openProject(w.id, s.id)));
            }
            results.addView(card, a.cardParams());
        }
        if (!found) results.addView(a.emptyLine("Nothing found for \"" + query.trim() + "\"."));
    }

    private View line(String s, int size, int color, View.OnClickListener go) {
        View t = a.link(s, size, color, go);
        t.setMinimumHeight(a.dp(48));
        return t;
    }
}
