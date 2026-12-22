package com.fadcam.vislab.room;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.vislab.model.VisScene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The folder has been read: its looks join the ones on the list, some of which the person may already have made or
 * changed (the read takes seconds on a phone). Two rules: the newest edit wins, and nothing is dropped. Pure Java: the
 * JVM harness tests it (run-lookstakein.sh).
 *
 * <ul>
 *   <li>A look nobody touched becomes its file's version.</li>
 *   <li>A look changed here stays as it is, and goes on being that file's look.</li>
 *   <li>A look made here whose name or id a file already has gets the next free one ("My look 2").</li>
 *   <li>A built-in look changed here, when the person had their own copy of it in the folder: that older copy stays too,
 *       as a look beside it.</li>
 * </ul>
 */
final class LooksTakeIn {

    /** A look file read before the rest of the folder: where it is, and the look's text as it was read. */
    static final class Ahead {
        final String rel, text;

        Ahead(@NonNull String rel, @NonNull String text) {
            this.rel = rel;
            this.text = text;
        }
    }

    /** The list as it is now: the built-in looks, the packs', the person's own, then what was made here. */
    final List<VisScene> looks = new ArrayList<>();
    /** Where each look of the old list is now. */
    final int[] where;
    /** For each look of the old list: a file's version took its place. */
    final boolean[] replaced;
    /** The look on screen, when the person made or changed it here: it stays on screen. Else -1. */
    final int stay;
    /** Looks opened ahead of the read and taken off the list since: their files go to the Trash, as asked. */
    final List<String> gone = new ArrayList<>();
    /** Old id of a look that had to take another -> its new id, its new name and the name it had. */
    private final Map<String, String[]> renamed = new HashMap<>();

    /**
     * @param here     the list so far: the built-in looks first
     * @param onScreen the position of the look on screen
     * @param factory  built-in id -> its text as the app ships it
     * @param ahead    look id -> the file it was read from ahead of the rest
     * @param files    look id -> the look its file holds (not changed here)
     * @param rels     look id -> that file
     * @param packs    look id -> a pack's look
     */
    LooksTakeIn(@NonNull List<VisScene> here, int onScreen, @NonNull Map<String, String> factory,
                @NonNull Map<String, Ahead> ahead, @NonNull Map<String, VisScene> files, @NonNull Map<String, String> rels,
                @NonNull Map<String, VisScene> packs) {
        int n = here.size();
        Map<String, VisScene> own = new LinkedHashMap<>(files);
        VisScene[] now = new VisScene[n];
        replaced = new boolean[n];
        boolean[] touched = new boolean[n];
        List<VisScene> older = new ArrayList<>(), made = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        for (VisScene s : here) listed.add(s.id());
        for (int i = 0; i < n; i++) {
            VisScene s = here.get(i);
            now[i] = s;
            String shipped = factory.get(s.id());
            if (shipped != null) {
                VisScene file = own.remove(s.id());
                touched[i] = !shipped.equals(text(s));
                if (file != null && !touched[i]) {
                    now[i] = file;
                    replaced[i] = true;
                } else if (file != null && !text(file).equals(shipped) && !text(file).equals(text(s))) {
                    older.add(file.copy());
                }
                looks.add(now[i]);
                continue;
            }
            Ahead a = ahead.get(s.id());
            String id = a == null ? null : idOf(a.rel, rels);
            if (id == null || !own.containsKey(id)) {   // made here (or its file is gone)
                touched[i] = true;
                made.add(s);
                continue;
            }
            touched[i] = !a.text.equals(text(s));
            if (touched[i]) {
                if (!id.equals(s.id())) become(s, id, s.name());   // two files with one id: the second goes by another
                own.put(id, s);
            } else {
                now[i] = own.get(id);
                replaced[i] = true;
            }
        }
        for (Map.Entry<String, Ahead> a : ahead.entrySet()) {
            String id = listed.contains(a.getKey()) ? null : idOf(a.getValue().rel, rels);
            if (id != null && own.remove(id) != null) gone.add(id);
        }
        for (Map.Entry<String, VisScene> e : packs.entrySet()) {
            VisScene theirs = own.remove(e.getKey());   // the person's copy of a pack look wins
            looks.add(theirs != null ? theirs : e.getValue());
        }
        looks.addAll(own.values());
        Set<String> ids = new HashSet<>(), names = new HashSet<>();
        for (VisScene s : looks) take(s, ids, names);
        for (List<VisScene> late : Arrays.asList(older, made)) {
            for (VisScene s : late) {
                String name = freeName(s.name(), names);
                if (!name.equals(s.name()) || ids.contains(s.id())) {
                    // an older copy is a new look, not the old one renamed: undo steps go on meaning the one changed
                    if (late == older) call(s, freeId(name, ids), name);
                    else become(s, freeId(name, ids), name);
                }
                take(s, ids, names);
                looks.add(s);
            }
        }
        where = new int[n];
        for (int i = 0; i < n; i++) {
            where[i] = -1;
            for (int k = 0; k < looks.size(); k++) if (looks.get(k) == now[i]) where[i] = k;
        }
        stay = onScreen >= 0 && onScreen < n && touched[onScreen] ? where[onScreen] : -1;
    }

    /** True when every look from {@code from} on in the old list is at the end of the new one, in the same order. */
    boolean tailKept(int from) {
        for (int i = from; i < where.length; i++) if (where[i] != looks.size() - (where.length - i)) return false;
        return true;
    }

    /** A look's text from before (an undo step) under the id and name the look has now. */
    @NonNull
    String follow(@NonNull String json) {
        VisScene s = VisScene.parse(json);
        String[] to = renamed.get(s.id());
        if (to == null) return json;
        s.json().addProperty("id", to[0]);
        if (s.name().equals(to[2])) s.json().addProperty("name", to[1]);
        return s.toJson();
    }

    private void become(@NonNull VisScene s, @NonNull String id, @NonNull String name) {
        renamed.put(s.id(), new String[]{id, name, s.name()});
        call(s, id, name);
    }

    private static void call(@NonNull VisScene s, @NonNull String id, @NonNull String name) {
        s.json().addProperty("id", id);
        s.json().addProperty("name", name);
        s.touch();
    }

    private static void take(@NonNull VisScene s, @NonNull Set<String> ids, @NonNull Set<String> names) {
        ids.add(s.id());
        names.add(s.name().toLowerCase(Locale.ROOT));
    }

    @Nullable
    private static String idOf(@NonNull String rel, @NonNull Map<String, String> rels) {
        for (Map.Entry<String, String> e : rels.entrySet()) if (rel.equalsIgnoreCase(e.getValue())) return e.getKey();
        return null;
    }

    private static final Pattern NUMBERED = Pattern.compile("(.*\\S)\\s+(\\d{1,6})");

    /** {@code name}, or the next free number after it: "My look" -> "My look 2", "My look 2" -> "My look 3". */
    @NonNull
    static String freeName(@NonNull String name, @NonNull Set<String> takenLowercase) {
        String base = name;
        int n = 2;
        Matcher m = NUMBERED.matcher(name);
        if (m.matches()) {
            base = m.group(1);
            n = Integer.parseInt(m.group(2)) + 1;
        }
        String out = name;
        for (; takenLowercase.contains(out.toLowerCase(Locale.ROOT)); n++) out = base + " " + n;
        return out;
    }

    /** An id for a look from its name: "Calm Ocean" -> "calm-ocean", then "calm-ocean-2"... */
    @NonNull
    static String freeId(@NonNull String name, @NonNull Set<String> taken) {
        String base = slug(name), id = base;
        for (int n = 2; taken.contains(id); n++) id = base + "-" + n;
        return id;
    }

    @NonNull
    static String slug(@NonNull String s) {
        String b = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return b.isEmpty() ? "look" : b;
    }

    /** A look as its file holds it: pretty JSON, so it reads and hand-edits well. */
    @NonNull
    static String text(@NonNull VisScene s) {
        return s.toJson() + "\n";
    }
}
