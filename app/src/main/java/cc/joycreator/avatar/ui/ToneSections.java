package cc.joycreator.avatar.ui;

import android.content.Context;
import android.widget.LinearLayout;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Tone;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Colour sets on Set up (PARITY row 14), from the pilot's tone.section (al-tone.js): the sets, From a picture, Add by hand, See it,
 * each colour (Pick on the picture, Becomes, Reaches, More colour, Lighter), Another colour, How it arrives, Rename, Remove, Done.
 * The edits are {@link Tone}; every control is one named undo step (the see-it slider and the picking are no step).
 */
public final class ToneSections {
    private ToneSections() {
    }

    public interface Edit {
        void run(JSONObject doc) throws JSONException;
    }

    public interface Host {
        /** Runs {@code e} on the character's file as ONE named undo step. */
        void toneEdit(String stepName, Edit e);

        /** The set being worked on and shown on the stage (null: its own colours), and how far it has changed (0..1). */
        String toneTrying();

        double toneAmount();

        void toneTry(String idOrNull);

        void toneAmount(double v);

        /** Choose a picture of the character in other colours; one named undo step makes the set. */
        void toneFromPicture();

        /** Ask for a name, then start an empty set. */
        void toneAddByHand();

        void toneRename(String id);

        /** The next tap on the character gives a colour: {@code stop} is the colour to change, -1 for a new one. */
        void tonePick(String id, int stop);

        boolean tonePicking();
    }

    public static void add(Context c, LinearLayout col, CharacterDoc doc, Host host, float dp) {
        final JSONArray list = doc.json.optJSONArray("palettes") == null ? new JSONArray() : doc.json.optJSONArray("palettes");
        final String tryId = host.toneTrying();
        final JSONObject ed = tryId == null ? null : Tone.find(doc.json, tryId);
        col.addView(MotionSections.label(c, "Colour sets", dp));
        if (list.length() == 0)
            col.addView(MotionSections.note(c, "Another set of colours for the same art, changed at the press of a button: a chameleon, a blush, night. Give it a picture of the character in its other colours and the change is worked out for you.", dp));
        LinearLayout row = new LinearLayout(c);
        for (int i = 0; i < list.length(); i++) {
            final JSONObject p = list.optJSONObject(i);
            if (p == null) continue;
            final String id = p.optString("id");
            final boolean on = ed != null && id.equals(tryId);
            row.addView(MotionSections.chip(c, p.optString("name", id), on, on ? "Back to its own colours" : "Show this colour set and work on it", dp, v -> host.toneTry(on ? null : id)));
        }
        android.widget.TextView fromPic = RoomChip.make(c, "From a picture…", false, "Choose a picture of the character in other colours. Its main colours are found and matched to this art, biggest to biggest.", v -> host.toneFromPicture());
        if (list.length() == 0) RoomChip.go(fromPic);                    // the pilot: go-coloured until there is a first set
        row.addView(fromPic);
        row.addView(MotionSections.chip(c, "Add by hand", false, "Start an empty colour set, then tap a colour on the character to change it", dp, v -> host.toneAddByHand()));
        col.addView(MotionSections.scroll(c, row));
        if (ed == null) return;

        final String id = ed.optString("id");
        col.addView(MotionSections.slider(c, "See it", 0, 100, 1, Math.round(host.toneAmount() * 100), v -> v >= 100 ? "changed" : v <= 0 ? "its own" : Math.round(v) + "%",
                "Slide to watch the colours sweep across", v -> { }, v -> host.toneAmount(v / 100), dp));
        final JSONArray stops = ed.optJSONArray("stops") == null ? new JSONArray() : ed.optJSONArray("stops");
        for (int i = 0; i < stops.length(); i++) {
            final int at = i;
            final JSONObject q = stops.optJSONObject(i);
            if (q == null) continue;
            LinearLayout line = new LinearLayout(c);
            line.addView(MotionSections.chip(c, Tone.hueName(q.optDouble("from")) + " becomes " + Tone.hueName(q.optDouble("to")), false,
                    "This colour of the art, and what it turns into", dp, v -> { }));
            line.addView(MotionSections.chip(c, "Pick on the picture", host.tonePicking(), "Then tap the colour on the character that this row should change", dp, v -> host.tonePick(id, at)));
            line.addView(MotionSections.chip(c, "Remove", false, "Remove this colour from the set", dp, v -> host.toneEdit("Remove a colour", d -> Tone.removeStop(Tone.find(d, id), at))));
            col.addView(MotionSections.scroll(c, line));
            col.addView(MotionSections.slider(c, "Becomes", 0, 359, 1, Math.round(((q.optDouble("to") % 360) + 360) % 360), v -> Tone.hueName(v),
                    "The colour it turns into", v -> host.toneEdit("Colour becomes", d -> Tone.setStop(stopOf(d, id, at), "to", v)), dp));
            col.addView(MotionSections.slider(c, "Reaches", 8, 90, 1, q.optDouble("width", 40), v -> v < 22 ? "only that colour" : v > 55 ? "its neighbours too" : "colours near it",
                    "How far from the picked colour this change spreads", v -> host.toneEdit("Colour reaches", d -> Tone.setStop(stopOf(d, id, at), "width", v)), dp));
            col.addView(MotionSections.slider(c, "More colour", 30, 200, 5, Math.round(q.optDouble("sat", 1) * 100), v -> Math.round(v) + "%",
                    "How much stronger the colour gets", v -> host.toneEdit("More colour", d -> Tone.setStop(stopOf(d, id, at), "sat", v / 100)), dp));
            col.addView(MotionSections.slider(c, "Lighter", 50, 160, 5, Math.round(q.optDouble("val", 1) * 100), v -> Math.round(v) + "%",
                    "How much lighter the colour gets", v -> host.toneEdit("Lighter", d -> Tone.setStop(stopOf(d, id, at), "val", v / 100)), dp));
        }
        LinearLayout more = new LinearLayout(c);
        if (stops.length() < Tone.MAX_STOPS)
            more.addView(MotionSections.chip(c, "Another colour", host.tonePicking(), "Tap a colour on the character; it joins this set and you choose what it becomes", dp, v -> host.tonePick(id, -1)));
        col.addView(MotionSections.scroll(c, more));

        col.addView(MotionSections.label(c, "How it arrives", dp));
        col.addView(MotionSections.slider(c, "It takes", 0.1, 4, 0.1, ed.optDouble("time", 0.9), v -> String.format(java.util.Locale.US, "%.1f s", v),
                "How long the change takes", v -> host.toneEdit("It takes", d -> Tone.setTiming(Tone.find(d, id), "time", v)), dp));
        col.addView(MotionSections.slider(c, "Edge of the wave", 2, 100, 1, Math.round(ed.optDouble("soft", 0.22) * 100), v -> v < 12 ? "sharp" : v > 60 ? "all at once" : "soft",
                "A sharp line crossing the character, or a soft one, or the whole thing melting together", v -> host.toneEdit("Edge of the wave", d -> Tone.setTiming(Tone.find(d, id), "soft", v / 100)), dp));
        col.addView(MotionSections.slider(c, "Blotchy", 0, 40, 1, Math.round(ed.optDouble("blotch", 0.12) * 100), v -> v < 1 ? "smooth" : Math.round(v) + "%",
                "How ragged the front of the wave is: skin changing in patches", v -> host.toneEdit("Blotchy", d -> Tone.setTiming(Tone.find(d, id), "blotch", v / 100)), dp));
        final double dir = doc.json.optJSONObject("settings") == null ? 25 : doc.json.optJSONObject("settings").optDouble("toneDir", 25);
        col.addView(MotionSections.slider(c, "It sweeps", 0, 345, 15, dir, v -> new String[]{"left to right", "down and right", "top to bottom", "down and left", "right to left", "up and left", "bottom to top", "up and right"}[(int) Math.round(v / 45) % 8],
                "Which way the change crosses the character", v -> host.toneEdit("It sweeps", d -> Tone.setSweep(d, v)), dp));
        LinearLayout end = new LinearLayout(c);
        end.addView(MotionSections.chip(c, "Rename", false, "Give this colour set another name", dp, v -> host.toneRename(id)));
        end.addView(MotionSections.chip(c, "Remove", false, "Take this colour set away. Undo brings it back.", dp, v -> {
            host.toneTry(null);
            host.toneEdit("Remove a colour set", d -> Tone.remove(d, id));
        }));
        end.addView(MotionSections.chip(c, "Done", false, "Back to its own colours", dp, v -> host.toneTry(null)));
        col.addView(MotionSections.scroll(c, end));
        col.addView(MotionSections.note(c, "Its button is in Perform. A part can be left out: open it and switch on Keeps its own colours.", dp));
    }

    private static JSONObject stopOf(JSONObject d, String id, int at) throws JSONException {
        JSONObject p = Tone.find(d, id);
        if (p == null || p.optJSONArray("stops") == null || at >= p.getJSONArray("stops").length()) throw new JSONException("no such colour");
        return p.getJSONArray("stops").getJSONObject(at);
    }

    /** On any part's card, when there is a colour set: leave this part out of every set. */
    public static void partToggle(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node n, Host host, float dp) {
        JSONArray ps = doc.json.optJSONArray("palettes");
        if (ps == null || ps.length() == 0) return;
        final String nid = n.id;
        col.addView(WalkSections.tick(c, "Keeps its own colours", n.json.optBoolean("noTone", false), "On: colour sets leave this part alone", dp,
                v -> host.toneEdit("Keeps its colours", d -> Tone.keepsColours(find(d.getJSONObject("root"), nid), v))));
    }

    private static JSONObject find(JSONObject n, String id) throws JSONException {
        if (id.equals(n.optString("id"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject f = find(k.getJSONObject(i), id);
            if (f != null) return f;
        }
        return null;
    }
}
