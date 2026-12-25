package com.fadcam.ui.faditor.ai.joybot.his;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What Joybot's Undo is called: the thing it takes back, said from what he really did (the owner, 12-23: "Undo only does
 * stuff, but not my work. Should say undo Joybot something or other").
 *
 * <p>{@link #full} is for the chat, which has room: "Undo Joybot's 14 cuts and the transcript". {@link #brief} is for tight
 * places: "Undo Joybot's cuts". More than three kinds of thing at once, or something with no plain name: "Undo Joybot".
 * {@link #gone} is what he says afterwards.</p>
 */
public final class UndoWords {

    /** One kind of thing he did: 14 cuts, one title called "One good day", the volume of "music". */
    public static final class Part {
        /** What it is, one of it: "cut", "title", "volume change". */
        public final String noun;
        /** How many. */
        public int count;
        /** Its own name when there is one of it and it has one; "" otherwise. */
        public final String name;
        /** The things it was done to, so the same one is not counted twice. */
        final List<String> ids = new ArrayList<>();

        Part(String noun, int count, String name) {
            this.noun = noun;
            this.count = count;
            this.name = name == null ? "" : name;
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("noun", noun).put("n", count).put("name", name).put("ids", new JSONArray(ids));
        }

        static Part of(JSONObject o) {
            Part p = new Part(o.optString("noun"), o.optInt("n", 1), o.optString("name"));
            JSONArray a = o.optJSONArray("ids");
            for (int i = 0; a != null && i < a.length(); i++) p.ids.add(a.optString(i));
            return p;
        }

        /** "cut", "14 cuts", "title “One good day”", "volume change on “music”". */
        private String words() {
            if (count > 1) return String.format(Locale.US, "%,d", count) + " " + many(noun);
            if (name.isEmpty()) return noun;
            String to = noun.endsWith("delete") || noun.equals("lining up") || noun.endsWith(" clean-up") ? " of" : noun.startsWith("removed ") ? " from" : noun.endsWith(" effect") ? " on" : noun.equals("new name") ? " for" : touches(noun) ? " on" : "";
            return noun + to + " “" + name + "”";
        }
    }

    private static final int KINDS = 3, NAME = 40;

    private UndoWords() { }

    // ── The button ───────────────────────────────────────────────────────────────────────────────────────────

    /** The chat's button: "Undo Joybot's 14 cuts and the transcript". */
    public static String full(List<Part> parts) { return "Undo " + whose(parts); }

    /** A pop-up note, the player: "Undo Joybot's cuts". */
    public static String brief(List<Part> parts) {
        return parts.size() == 1 ? brief(parts.get(0).noun, parts.get(0).count) : "Undo Joybot";
    }

    private static String brief(String noun, int count) { return UndoNoun.brief(count > 1 ? many(noun) : noun); }

    /** The step's name in a history: "Joybot's 14 cuts and the transcript"; "Joybot" with no good words. */
    public static String whose(List<Part> parts) {
        return parts.isEmpty() || parts.size() > KINDS ? "Joybot" : "Joybot's " + list(parts, "the ");
    }

    // ── What he says ─────────────────────────────────────────────────────────────────────────────────────────

    /** "My transcript is gone. Your edits are still here." */
    public static String gone(List<Part> parts) { return went(parts) + " Your edits are still here."; }

    private static String went(List<Part> parts) {
        if (parts.isEmpty() || parts.size() > KINDS) return "What I did is gone.";
        boolean back = true;
        for (Part p : parts) back &= p.noun.equals("delete");
        if (back) {
            Part p = parts.get(0);
            return p.count > 1 ? "The " + p.count + " things I deleted are back." : p.name.isEmpty() ? "What I deleted is back." : "“" + p.name + "” is back.";
        }
        boolean several = parts.size() > 1 || parts.get(0).count > 1 || many(parts.get(0).noun).equals(parts.get(0).noun);
        return "My " + list(parts, "the ") + (several ? " are gone." : " is gone.");
    }

    /** For the list of what he did: "14 cuts and the transcript", or "Several things". */
    public static String what(List<Part> parts) {
        if (parts.isEmpty()) return "A change";
        String s = parts.size() <= 6 ? list(parts, "the ") : "several things";
        return s.substring(0, 1).toUpperCase(Locale.US) + s.substring(1);
    }

    /** In the middle of a sentence: "14 cuts and the transcript"; "" with no good words. */
    public static String said(List<Part> parts) { return parts.size() > KINDS ? "several things" : list(parts, "the "); }

    private static String list(List<Part> parts, String the) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) b.append(i == parts.size() - 1 ? " and " : ", ");
            if (i > 0 && parts.get(i).count == 1) b.append(the);
            b.append(parts.get(i).words());
        }
        return b.toString();
    }

    /** A change to something that was there, not a new thing. */
    private static boolean touches(String noun) {
        return noun.endsWith(" change") || noun.equals("filter") || noun.equals("copied look") || noun.equals("bleep") || noun.equals("quiet stretch") || noun.equals("cleaned stretch") || noun.equals("mask") || noun.equals("new name") || noun.equals("new order") || noun.startsWith("hidden") || noun.startsWith("locked");
    }

    /** Android 7 has no String.join. */
    static String join(String by, Iterable<String> all) {
        StringBuilder b = new StringBuilder();
        boolean first = true;
        for (String s : all) {
            if (!first) b.append(by);
            first = false;
            b.append(s);
        }
        return b.toString();
    }

    static String many(String noun) {
        if (noun.endsWith("s")) return noun;   // captions, settings
        if (noun.endsWith("y")) return noun.substring(0, noun.length() - 1) + "ies";
        return noun + "s";
    }

    // ── What he did, from the change itself ──────────────────────────────────────────────────────────────────

    /** Adds what this save did to what the same request had done before it. {@code known}: noun, name, id, or null. */
    static void add(List<Part> to, JSONObject before, JSONObject after, List<ProjectDelta.Op> ops, String[] known) {
        List<Part> found = new WhatChanged(before, after, ops).parts();
        if (known != null && !ops.isEmpty()) {
            found.clear();
            found.add(new Part(known[0], 1, shortName(known[1])));
            found.get(0).ids.add(known[2]);
        }
        for (Part p : found) {
            boolean his = !p.ids.isEmpty();
            for (String id : p.ids) his &= made(to, id);
            if (his && touches(p.noun)) continue;   // he is still finishing what this request made
            Part same = null;
            for (Part q : to) if (q.noun.equals(p.noun)) same = q;
            if (same == null) {
                to.add(p);
                continue;
            }
            int more = 0;
            for (String id : p.ids) {
                if (same.ids.contains(id)) continue;
                same.ids.add(id);
                more++;
            }
            int n = p.ids.isEmpty() ? p.count : more;
            if (n > 0) to.set(to.indexOf(same), counted(same, same.count + n));
        }
    }

    private static Part counted(Part p, int n) {
        Part q = new Part(p.noun, n, "");
        q.ids.addAll(p.ids);
        return q;
    }

    private static boolean made(List<Part> to, String id) {
        for (Part p : to) if (!touches(p.noun) && p.ids.contains(id)) return true;
        return false;
    }

    /** A name short enough for a button, ended at a word. */
    static String shortName(String s) {
        String t = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        if (t.length() <= NAME) return t;
        int at = t.lastIndexOf(' ', NAME);
        return t.substring(0, at < 12 ? NAME : at) + "…";
    }
}
