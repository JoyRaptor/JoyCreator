package com.fadcam.ui.faditor.ai.joybot.his;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Whether one of Joybot's changes can still be taken back from the project as it is now, what else that would touch, and
 * the project without it. Reads only: the caller saves {@link Plan#project} once the person has agreed.
 */
public final class HisUndo {
    private HisUndo() { }

    public enum State {
        /** In the project, and can be taken back. */
        THERE,
        /** No longer in the project, whoever took it out. */
        BACK,
        /** Somebody has worked on the same thing since. */
        CHANGED,
        /** Too long ago: what it needs was let go. */
        OLD
    }

    /** One change against the project as it is now. */
    public static final class Plan {
        @NonNull public State state = State.BACK;
        /** One line: why it can't be taken back; "" when it can, or is back already. */
        @NonNull public String why = "";
        /** What the person should know before it is taken back, one sentence each. Empty: nothing newer is touched. */
        @NonNull public final List<String> heads = new ArrayList<>();
        /** Newer changes of his that were made on top of this one and go with it, newest first. */
        @NonNull public final List<HisLog.Entry> also = new ArrayList<>();
        /** The project without it ({@link ProjectDelta#write} it back); null unless {@link State#THERE}. */
        @Nullable public JSONObject project;
    }

    /** {@code all}: his changes, oldest first. {@code now}: {@link ProjectDelta#read} of the project; left as it is. */
    @NonNull
    public static Plan plan(@NonNull List<HisLog.Entry> all, @NonNull HisLog.Entry it, @NonNull JSONObject now) throws JSONException {
        Plan p = new Plan();
        if (it.old || it.ops.isEmpty()) {
            p.state = State.OLD;
            p.why = "That was too long ago for me to take back.";
            return p;
        }
        JSONObject without = new JSONObject(now.toString());
        ProjectDelta.Back back = ProjectDelta.takeBack(without, it.ops);
        if (!back.since.isEmpty()) {
            ProjectDelta.Op in = back.since.get(0);
            // Was it he himself? Then his newer change goes first, and this one after it.
            without = new JSONObject(now.toString());
            for (int i = all.size() - 1; i >= 0 && all.get(i) != it; i--) {
                HisLog.Entry e = all.get(i);
                if (e.old || !sameThing(e, it)) continue;
                JSONObject tryIt = new JSONObject(without.toString());
                ProjectDelta.Back b = ProjectDelta.takeBack(tryIt, e.ops);
                if (b.since.isEmpty() && b.done > 0) {
                    without = tryIt;
                    p.also.add(e);
                }
            }
            back = p.also.isEmpty() ? back : ProjectDelta.takeBack(without, it.ops);
            if (!back.since.isEmpty()) {
                p.also.clear();
                p.state = State.CHANGED;
                p.why = changedSince(now, in);
                return p;
            }
        }
        if (back.done == 0) return p;   // nothing of it is left in the project
        p.state = State.THERE;
        p.project = without;
        for (HisLog.Entry e : p.also) p.heads.add("Newer work of mine goes too: " + lower(UndoWords.what(e.parts)) + ".");
        Set<String> kept = new LinkedHashSet<>();
        for (ProjectDelta.Op o : back.kept) kept.add(called(now, o));
        if (!kept.isEmpty()) p.heads.add(cap(names(kept)) + (kept.size() == 1 ? " stays where you moved it." : " stay where you moved them."));
        long longer = HisLog.length(without) - HisLog.length(now);
        Set<String> newer = new LinkedHashSet<>();
        for (JSONObject o : HisLog.things(now)) if (!it.stood.contains(o.optString("id"))) newer.add(quoted(WhatChanged.name(o), "a layer"));
        if (Math.abs(longer) >= 500 && !newer.isEmpty()) {
            p.heads.add("The video gets " + seconds(Math.abs(longer)) + (longer > 0 ? " longer" : " shorter") + ". " + cap(names(newer))
                    + (newer.size() == 1 ? ", added since, keeps its time" : ", added since, keep their times") + ", so check it still fits the picture.");
        }
        return p;
    }

    private static boolean sameThing(HisLog.Entry a, HisLog.Entry b) {
        Set<String> x = new LinkedHashSet<>();
        for (ProjectDelta.Op o : a.ops) if (!o.derived()) x.add(o.thing().isEmpty() ? UndoWords.join("/", o.path) : o.thing());
        for (ProjectDelta.Op o : b.ops) if (!o.derived() && x.contains(o.thing().isEmpty() ? UndoWords.join("/", o.path) : o.thing())) return true;
        return false;
    }

    private static String changedSince(JSONObject now, ProjectDelta.Op op) {
        return cap(called(now, op)) + " has been changed" + " since, so this stays.";
    }

    /** What the person calls the thing this happened to: “One good day”, "that clip", "the project". */
    private static String called(JSONObject now, ProjectDelta.Op op) {
        if (op.thing().isEmpty()) return op.last().equals(ProjectDelta.MARKS) ? "a marker" : "the same thing";
        if (op.list().equals(ProjectDelta.PINS) || op.list().equals(ProjectDelta.REGIONS)) {
            return quoted(WhatChanged.name(ProjectDelta.byId(now.optJSONArray(op.list())).get(op.thing())), op.list().equals(ProjectDelta.PINS) ? "that marker" : "that region");
        }
        JSONObject t = now.optJSONObject("timeline");
        JSONObject o = t == null ? null : ProjectDelta.byId(t.optJSONArray(op.list())).get(op.thing());
        String thing = op.list().equals("clips") ? "that clip" : op.list().equals("audioClips") ? "that sound"
                : op.list().equals("transitions") ? "that transition" : op.list().equals("textOverlays") ? "that title" : "that layer";
        return quoted(WhatChanged.name(o), thing);
    }

    private static String quoted(String name, String without) { return name.isEmpty() ? without : "“" + UndoWords.shortName(name) + "”"; }

    private static String names(Set<String> all) {
        List<String> l = new ArrayList<>(all);
        if (l.size() > 3) return l.get(0) + ", " + l.get(1) + " and " + (l.size() - 2) + " more";
        if (l.size() == 1) return l.get(0);
        return UndoWords.join(", ", l.subList(0, l.size() - 1)) + " and " + l.get(l.size() - 1);
    }

    private static String seconds(long ms) {
        return ms < 9950 ? String.format(Locale.US, "%.1f", ms / 1000.0).replace(".0", "") + " s" : Math.round(ms / 1000.0) + " s";
    }

    private static String cap(String s) { return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.US) + s.substring(1); }

    private static String lower(String s) { return s.isEmpty() ? s : s.substring(0, 1).toLowerCase(Locale.US) + s.substring(1); }

    /** His changes, newest first, as the list in the chat shows them. */
    @NonNull
    public static List<HisLog.Entry> newestFirst(@NonNull List<HisLog.Entry> all) {
        List<HisLog.Entry> l = new ArrayList<>(all);
        Collections.reverse(l);
        return l;
    }
}
