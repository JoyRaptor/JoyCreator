package com.fadcam.ui.faditor.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The frame list Joybot hands {@code author_sprite_animation}, read into cell indices (owner's Note 20 report,
 * 12-03: "it won't accept a short four-cell frame list for this sheet, so it keeps refusing").
 *
 * <p>The tool had gone to the model with open arguments, so models sent the list in whatever shape they guessed:
 * a JSON array, numbers as text, one string "0,1,2,3" or "[0,1,2,3]", a range "0-3", or the cells' names. Only a
 * real array of numbers was read; every other shape was refused with the same words, and the model retried the
 * same shape until it gave up. Each of those shapes means one list of cells, so each is read here. A cell that is
 * not on the sheet is still refused, and the refusal says which cells (and names) ARE there, so the next try can
 * be right. An image sequence counts its frames, not the 3x3 grid a new sheet starts with.</p>
 *
 * <p>Pure Java (org.json only), tested by {@code tools/jvm-harness/SpriteFrameArgsTest}.</p>
 */
public final class SpriteFrameArgs {
    private SpriteFrameArgs() { }

    /** The cells, or why not (one plain sentence the model can act on; the tool adds "Error: "). */
    public static final class Result {
        @NonNull public final List<Integer> frames;
        @Nullable public final String error;

        Result(@NonNull List<Integer> frames, @Nullable String error) {
            this.frames = frames;
            this.error = error;
        }

        public boolean ok() { return error == null; }
    }

    /** "0-3", "0 - 3", "4 to 7", "2..5". */
    private static final Pattern RANGE = Pattern.compile("^(-?\\d+)\\s*(?:-|–|\\.\\.|to)\\s*(-?\\d+)$");
    private static final Pattern WHOLE = Pattern.compile("^-?\\d+(?:\\.0+)?$");
    /** A long range is a mistake, not an animation (a 64x64 sheet still fits). */
    private static final int MAX_FRAMES = 4096;

    @NonNull
    public static Result parse(@Nullable Object raw, @NonNull SpriteSheet sheet) {
        List<Object> items = new ArrayList<>();
        flatten(raw, items);
        List<Integer> out = new ArrayList<>();
        if (items.isEmpty()) {
            return new Result(out, "'frames' must list the cells to play in order, e.g. [0,1,2,3] (" + onSheet(sheet) + ").");
        }
        int count = Math.max(0, sheet.cellCount());
        for (Object it : items) {
            String bad = add(it, sheet, count, out);
            if (bad != null) return new Result(new ArrayList<>(), bad);
            if (out.size() > MAX_FRAMES) {
                return new Result(new ArrayList<>(), "that is more than " + MAX_FRAMES + " frames; list the cells to play.");
            }
        }
        return new Result(out, null);
    }

    /** Any shape into single entries: arrays opened, a string holding a list split at commas or spaces. */
    private static void flatten(@Nullable Object raw, @NonNull List<Object> into) {
        if (raw == null || raw == org.json.JSONObject.NULL) return;
        if (raw instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) raw;
            for (int i = 0; i < a.length(); i++) flatten(a.opt(i), into);
            return;
        }
        if (raw instanceof org.json.JSONObject) {
            org.json.JSONObject o = (org.json.JSONObject) raw;   // {"cell":3} or {"frame":3}
            Object c = o.has("cell") ? o.opt("cell") : o.has("frame") ? o.opt("frame") : o.opt("index");
            into.add(c == null ? o.toString() : c);
            return;
        }
        if (raw instanceof Number) { into.add(raw); return; }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty()) return;
        if (s.startsWith("[") && s.endsWith("]")) {
            try {
                flatten(new org.json.JSONArray(s), into);
                return;
            } catch (Exception e) {
                s = s.substring(1, s.length() - 1).trim();   // [walk 1, walk 2]: not JSON, still a list
            }
        }
        if (s.contains(",") || s.contains(";")) {
            for (String part : s.split("[,;]")) flatten(part, into);
            return;
        }
        // Spaces split only a run of numbers ("0 1 2 3"); "walk 1" and "4 to 7" stay whole.
        if (s.matches("-?\\d+(\\s+-?\\d+)+")) {
            for (String part : s.split("\\s+")) into.add(part);
            return;
        }
        into.add(s);
    }

    /** One entry onto {@code out}; null, or the refusal. */
    @Nullable
    private static String add(@NonNull Object it, @NonNull SpriteSheet sheet, int count, @NonNull List<Integer> out) {
        if (it instanceof Number) {
            double d = ((Number) it).doubleValue();
            if (d != Math.rint(d)) return "frame " + it + " isn't a whole cell number (" + onSheet(sheet) + ").";
            return cell((int) d, sheet, count, out);
        }
        String s = String.valueOf(it).trim().replaceAll("^[\"']|[\"']$", "").trim();
        if (WHOLE.matcher(s).matches()) return cell((int) Double.parseDouble(s), sheet, count, out);
        Matcher r = RANGE.matcher(s.toLowerCase(Locale.US));
        if (r.matches()) {
            int a = Integer.parseInt(r.group(1)), b = Integer.parseInt(r.group(2));
            int step = a <= b ? 1 : -1;
            for (int c = a; ; c += step) {
                String bad = cell(c, sheet, count, out);
                if (bad != null) return bad;
                if (c == b || out.size() > MAX_FRAMES) break;
            }
            return null;
        }
        int named = byName(s, sheet, count);
        if (named >= 0) { out.add(named); return null; }
        // W1-P065: "smile x3" holds a cell for three ticks; "walk" is every cell tagged walk, or Walk 1, Walk 2, ... in order.
        Matcher hold = HOLD.matcher(s);
        if (hold.matches()) {
            int times = Integer.parseInt(hold.group(2));
            if (times < 1 || times > MAX_HOLD) return "hold a cell 1 to " + MAX_HOLD + " times, not " + times + ".";
            List<Integer> one = new ArrayList<>();
            String bad = add(hold.group(1), sheet, count, one);
            if (bad != null) return bad;
            for (int i = 0; i < times; i++) out.addAll(one);
            return null;
        }
        List<Integer> group = group(s, sheet, count);
        if (!group.isEmpty()) { out.addAll(group); return null; }
        return "no cell or group is called \"" + s + "\" (" + onSheet(sheet) + ").";
    }

    /** "smile x3", "smile ×3", "smile*3". */
    private static final Pattern HOLD = Pattern.compile("^(.+?)\\s*[x×*]\\s*(\\d+)$", Pattern.CASE_INSENSITIVE);
    private static final int MAX_HOLD = 64;

    /**
     * W1-P065: the cells a word means as a group, in order: those TAGGED with it (reading order), else the numbered family
     * of names it starts ("walk" → Walk 1, Walk 2, Walk 10 by their number). Empty when it means none.
     */
    @NonNull
    static List<Integer> group(@NonNull String s, @NonNull SpriteSheet sheet, int count) {
        String want = key(s);
        List<Integer> out = new ArrayList<>();
        if (want.isEmpty()) return out;
        for (int i = 0; i < count; i++) {
            SpriteSheet.Cell c = sheet.cellAt(i);
            if (c == null) continue;
            for (String t : c.tags) if (key(t).equals(want)) { out.add(i); break; }
        }
        if (!out.isEmpty()) return out;
        List<int[]> family = new ArrayList<>();   // {number, cell}
        for (int i = 0; i < count; i++) {
            String n = sheet.cellName(i);
            if (n == null) continue;
            String k = key(n);
            if (k.length() > want.length() && k.startsWith(want) && k.substring(want.length()).matches("\\d{1,4}")) {
                family.add(new int[]{Integer.parseInt(k.substring(want.length())), i});
            }
        }
        java.util.Collections.sort(family, (a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        for (int[] f : family) out.add(f[1]);
        return out;
    }

    /** "walk (4 cells), mouth (6 cells)": the tags on the sheet, for a refusal or the sheet's description. */
    @NonNull
    static String tagsOn(@NonNull SpriteSheet sheet) {
        java.util.LinkedHashMap<String, Integer> seen = new java.util.LinkedHashMap<>();
        java.util.Map<String, String> spelt = new java.util.HashMap<>();   // one entry per tag, any case; its first spelling
        int count = Math.max(0, sheet.cellCount());
        for (int i = 0; i < count; i++) {
            SpriteSheet.Cell c = sheet.cellAt(i);
            if (c == null) continue;
            for (String t : c.tags) {
                String n = t.trim();
                if (n.isEmpty()) continue;
                String k = key(n);
                if (!spelt.containsKey(k)) spelt.put(k, n);
                seen.put(k, seen.containsKey(k) ? seen.get(k) + 1 : 1);
            }
        }
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : seen.entrySet()) {
            if (b.length() > 0) b.append(", ");
            b.append(spelt.get(e.getKey())).append(" (").append(e.getValue()).append(e.getValue() == 1 ? " cell)" : " cells)");
        }
        return b.toString();
    }

    @Nullable
    private static String cell(int c, @NonNull SpriteSheet sheet, int count, @NonNull List<Integer> out) {
        if (c < 0 || c >= count) return "cell " + c + " is not on this sheet (" + onSheet(sheet) + ").";
        out.add(c);
        return null;
    }

    /** The display cell named {@code s} (case, spaces, dashes and underscores ignored), or -1. */
    private static int byName(@NonNull String s, @NonNull SpriteSheet sheet, int count) {
        String want = key(s);
        if (want.isEmpty()) return -1;
        for (int i = 0; i < count; i++) {
            String n = sheet.cellName(i);
            if (n != null && key(n).equals(want)) return i;
        }
        return -1;
    }

    @NonNull
    private static String key(@NonNull String s) {
        return s.toLowerCase(Locale.US).replaceAll("[\\s_\\-]+", "");
    }

    /** "it has cells 0 to 7; named: 0 idle, 1 Walk 1" — what the next try can use. */
    @NonNull
    static String onSheet(@NonNull SpriteSheet sheet) {
        int count = Math.max(0, sheet.cellCount());
        if (count == 0) return "this sheet has no cells yet";
        StringBuilder b = new StringBuilder(count == 1 ? "it has only cell 0" : "it has cells 0 to " + (count - 1))
                .append(", numbered left to right, top to bottom from 0");
        int shown = 0;
        for (int i = 0; i < count && shown < 24; i++) {
            String n = sheet.cellName(i);
            if (n == null || n.trim().isEmpty()) continue;
            b.append(shown++ == 0 ? "; named: " : ", ").append(i).append(' ').append(n.trim());
        }
        String tags = tagsOn(sheet);
        if (!tags.isEmpty()) b.append("; groups by tag: ").append(tags);
        return b.toString();
    }
}
