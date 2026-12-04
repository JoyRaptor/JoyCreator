package cc.joycreator.avatar.ui;

import android.content.Context;
import android.widget.LinearLayout;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.RoundShape;

import org.json.JSONObject;

/**
 * PARITY row 21, from the pilot's al-cards.js: the card of any part gets "Round shape" (a body that turns like a ball: Turns, Nods,
 * turn right round) and, for a part inside a round shape, "On the round shape" (Stays put / Painted on / Sticks out, lies flat,
 * stands off, keeps its shape, on the back). The head has its own block in {@link MotionSections}. Each control is one named undo
 * step ({@link RoundShape}); every control has a hover label.
 */
final class RoundSections {
    private RoundSections() {
    }

    static void add(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node n, ArrangeSections.Host host, float dp) {
        if ("head".equals(n.role)) return;
        final String id = n.id;
        final JSONObject j = n.json;
        if (!"art".equals(n.type) && !n.kids.isEmpty()) own(c, col, j, id, host, dp);
        if (RoundShape.hostBall(doc.json.optJSONObject("root"), id) != null) onShape(c, col, j, id, host, dp);
    }

    private static void own(Context c, LinearLayout col, JSONObject j, String id, ArrangeSections.Host host, float dp) {
        final JSONObject ball = RoundShape.own(j);
        col.addView(MotionSections.label(c, "Round shape", dp));
        LinearLayout tick = new LinearLayout(c);
        tick.addView(MotionSections.chip(c, "It turns like a round thing", ball != null,
                "Parts that sit on it slide round as it turns, and ears or a backpack swing behind. One drawing turns like many", dp,
                v -> host.partEdit(ball != null ? "Round shape off" : "Round shape on", id, (d, s) -> {
                    if (ball != null) RoundShape.setOwnOn(s, false);
                    else if (!RoundShape.makeOwn(s, host.bounds(id))) throw new org.json.JSONException("no drawing to make round");
                })));
        col.addView(MotionSections.scroll(c, tick));
        if (ball == null) return;
        col.addView(MotionSections.slider(c, "Turns", 0, 90, 1, ball.optDouble("yaw", 50), v -> (int) v + "°",
                "How far round it goes when the head looks fully left or right. A body turns less than a head",
                v -> host.partEdit("Round shape turns", id, (d, s) -> s.getJSONObject("ball").put("yaw", (int) v)), dp));
        col.addView(MotionSections.slider(c, "Nods", 0, 60, 1, ball.optDouble("pitch", 30), v -> (int) v + "°",
                "How far it tips when it looks fully up or down",
                v -> host.partEdit("Round shape nods", id, (d, s) -> s.getJSONObject("ball").put("pitch", (int) v)), dp));
        LinearLayout spin = new LinearLayout(c);
        final boolean on = ball.optBoolean("spin");
        spin.addView(MotionSections.chip(c, "It can be turned right round", on,
                "Adds a Turn right round slider in Perform: to its side, to its back. Parts marked on the back come into view", dp,
                v -> host.partEdit("Turn right round", id, (d, s) -> RoundShape.setSpin(s, !on))));
        col.addView(MotionSections.scroll(c, spin));
    }

    private static void onShape(Context c, LinearLayout col, JSONObject j, String id, ArrangeSections.Host host, float dp) {
        final String w = RoundShape.wrap(j);
        col.addView(MotionSections.label(c, "On the round shape", dp));
        LinearLayout seg = new LinearLayout(c);
        seg.addView(MotionSections.chip(c, "Stays put", w.isEmpty(), "It does not move when the head turns", dp, v -> mode(host, id, "")));
        seg.addView(MotionSections.chip(c, "Painted on", "on".equals(w), "It slides over the head as the head turns, and squashes toward the edge", dp, v -> mode(host, id, "on")));
        seg.addView(MotionSections.chip(c, "Sticks out", "out".equals(w), "It rides the head's surface in one piece, and goes behind the head on the far side (ears, horns, hair)", dp, v -> mode(host, id, "out")));
        col.addView(MotionSections.scroll(c, seg));
        if (w.isEmpty()) return;
        if ("out".equals(w)) {
            final boolean flat = j.optBoolean("flat");
            LinearLayout f = new LinearLayout(c);
            f.addView(MotionSections.chip(c, "It lies flat against the head", flat, "A disc or plate on the side of the head: thin from the front, round from the side", dp,
                    v -> host.partEdit("Lies flat", id, (d, s) -> RoundShape.setFlat(s, !flat))));
            col.addView(MotionSections.scroll(c, f));
        }
        col.addView(MotionSections.slider(c, "Stands off the surface", 0, 50, 1, RoundShape.lift(j), v -> v == 0 ? "flat on it" : (int) v + "%",
                "A nose stands off the face, so it moves further and shows in profile",
                v -> host.partEdit("Stands off", id, (d, s) -> RoundShape.setLift(s, (int) v)), dp));
        if ("on".equals(w) && !"art".equals(j.optString("type")))
            col.addView(MotionSections.slider(c, "Keeps its shape", 0, 100, 5, RoundShape.keep(j), v -> v < 3 ? "a sticker" : v > 97 ? "never squashes" : (int) v + "%",
                    "A sticker squashes and leans exactly as the surface does. A cartoon eye stays upright and only narrows a little",
                    v -> host.partEdit("Keeps its shape", id, (d, s) -> RoundShape.setKeep(s, (int) v)), dp));
        final boolean back = j.optBoolean("back");
        LinearLayout b = new LinearLayout(c);
        b.addView(MotionSections.chip(c, "It is on the back", back, "A backpack, a tail, the back of the hair: it comes into view when the character is turned right round", dp,
                v -> host.partEdit("On the back", id, (d, s) -> RoundShape.setBack(s, !back))));
        col.addView(MotionSections.scroll(c, b));
    }

    private static void mode(ArrangeSections.Host host, String id, String m) {
        host.partEdit("Round shape: " + (m.isEmpty() ? "stays put" : "on".equals(m) ? "painted on" : "sticks out"), id, (d, s) -> RoundShape.setWrap(s, m));
    }
}
