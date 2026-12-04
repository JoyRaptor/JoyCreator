package cc.joycreator.avatar.ui;

import android.content.Context;
import android.widget.LinearLayout;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Stream;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Motion, Stream (PARITY row 20): the part sent out as a stream of copies (hover rings, bubbles, sparks, steam). The pilot's
 * controls in its order; every change is one named undo step. The edits and ranges are {@link Stream}.
 */
final class StreamSections {
    private StreamSections() {
    }

    static void add(Context c, LinearLayout col, CharacterDoc.Node n, MotionSections.Host host, float dp) {
        final String id = n.id;
        final boolean on = Stream.isOn(n.json);
        col.addView(MotionSections.label(c, "Stream", dp));
        col.addView(WalkSections.tick(c, "Send it out as a stream of copies", on, "Hover rings, bubbles, sparks, steam, dust. Each copy drifts, grows and fades. It shows when you Try it.", dp, v -> {
            try {
                JSONObject tmp = new JSONObject();
                JSONObject have = n.json.optJSONObject("emit");
                if (have != null) tmp.put("emit", new JSONObject(have.toString()));
                if (v) {
                    Stream.turnOn(tmp);
                    host.setValue(id, "emit", tmp.getJSONObject("emit"), "Stream of copies");
                } else if (have != null) host.setValue(id, "emit.on", false, "Stream of copies off");
            } catch (JSONException e) {
                // an in-memory copy cannot fail to take a number; nothing to undo
            }
        }));
        if (!on) return;
        final JSONObject j = n.json;
        col.addView(knob(c, j, id, host, dp, "n", "How many", "How many copies are in the air at once", v -> String.valueOf(Math.round(v)), "How many"));
        col.addView(knob(c, j, id, host, dp, "life", "Each lasts", "How long one copy lives, from where it starts to where it fades away", v -> String.format(Locale.US, "%.1f s", v), "Each lasts"));
        col.addView(knob(c, j, id, host, dp, "dy", "Drifts up / down", "Which way each copy floats as it lives: up for bubbles and steam, down for rain", Stream::driftWords, "Drifts up or down"));
        col.addView(knob(c, j, id, host, dp, "dx", "Drifts sideways", "How far each copy floats to the side as it lives", Stream::sideWords, "Drifts sideways"));
        col.addView(knob(c, j, id, host, dp, "s0", "Starts at size", "How big a copy is when it appears", v -> Math.round(v * 100) + "%", "Starts at size"));
        col.addView(knob(c, j, id, host, dp, "s1", "Ends at size", "How big a copy is when it is gone", v -> Math.round(v * 100) + "%", "Ends at size"));
        col.addView(knob(c, j, id, host, dp, "fade", "Fades out over", "How much of its life a copy spends fading to nothing", v -> "the last " + Math.round(v * 100) + "%", "Fades out"));
        col.addView(knob(c, j, id, host, dp, "spin", "Turns as it goes", "How far each copy turns round during its life", v -> Math.round(v) + "°", "Turns as it goes"));
        col.addView(knob(c, j, id, host, dp, "sway", "Sways", "How far each copy wobbles from side to side as it floats", Stream::swayWords, "Sways"));
        if (Stream.canLoopOnce(j))
            col.addView(WalkSections.tick(c, "Each copy plays the loop once", Stream.loopOnce(j), "On: a copy starts on the first frame and ends on the last. Off: all copies keep time together", dp,
                    v -> host.setValue(id, "pick.life", v, "Each copy plays the loop once")));
    }

    private static android.view.View knob(Context c, JSONObject j, String id, MotionSections.Host host, float dp, String key, String label, String hover, MotionSections.Fmt fmt, String step) {
        return MotionSections.slider(c, label, Stream.min(key), Stream.max(key), Stream.step(key), Stream.get(j, key), fmt, hover,
                v -> host.setValue(id, "emit." + key, snap(key, v), step), dp);
    }

    /** The slider's own steps are the same as {@link Stream#set}; held there too, so a stray number cannot get into the file. */
    private static double snap(String key, double v) {
        try {
            JSONObject t = new JSONObject().put("emit", new JSONObject());
            Stream.set(t, key, v);
            return t.getJSONObject("emit").getDouble(key);
        } catch (JSONException e) {
            return v;
        }
    }
}
