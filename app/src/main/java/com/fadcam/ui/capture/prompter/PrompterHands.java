package com.fadcam.ui.capture.prompter;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.DocLooks;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Joybot's hands on Capture's teleprompter (R-CA3): the same choices as its own buttons, kept where they keep them; the
 * screen shows them when it is next in front. One call is one Undo.
 */
public final class PrompterHands {
    /** The words roll when Capture comes up within this. */
    private static final long ROLL_MS = 120_000;

    private PrompterHands() { }

    /** What to change; null leaves it. {@code pace} 1 is one step faster, -1 slower. */
    public static final class Want {
        /** A document in the Joy Creator folder, by its path there. */
        @Nullable public String script;
        @Nullable public String look;
        @Nullable public Boolean open, mirror, line, countdown;
        @Nullable public Float speed, size;
        public int pace;
        public boolean top, roll;
    }

    /** What is so now, for the person; "" when nothing was asked. */
    @NonNull
    public static String change(@NonNull Context app, @NonNull String noun, @NonNull Want w) {
        PrompterPrefs p = new PrompterPrefs(app);
        SharedPreferences kept = app.getSharedPreferences(PrompterPrefs.FILE, Context.MODE_PRIVATE);
        Map<String, ?> was = kept.getAll();
        StringBuilder b = new StringBuilder();
        if (w.script != null) {
            p.script(w.script);
            p.open(true);
            b.append("The teleprompter reads “").append(name(w.script)).append("”. ");
        } else if (w.open != null) {
            p.open(w.open);
            b.append(w.open ? "The teleprompter is open. " : "The teleprompter is closed. ");
        }
        if (w.look != null) {
            p.look(w.look);
            b.append("Look: ").append(DocLooks.byId(w.look).name).append(". ");
        }
        if (w.speed != null || w.pace != 0) {
            float s = w.speed != null ? w.speed : p.speed();
            for (int i = 0; i < Math.abs(w.pace); i++) s = PrompterSpeed.step(s, w.pace > 0 ? 1 : -1);
            p.speed(PrompterSpeed.clamp(s));
            b.append("Speed: ").append(n(p.speed())).append(" lines a second. ");
        }
        if (w.size != null) {
            p.size(PrompterPlace.clampSize(w.size));
            b.append("Letters ").append(Math.round(p.size() * 100)).append(" %. ");
        }
        if (w.mirror != null) {
            p.mirror(w.mirror);
            b.append(w.mirror ? "The words are mirrored, for a glass in front of the lens. " : "The words aren't mirrored. ");
        }
        if (w.line != null) {
            p.ticker(w.line);
            b.append(w.line ? "One line under the lens. " : "A column of words. ");
        }
        if (w.countdown != null) {
            p.countdown(w.countdown);
            b.append(w.countdown ? "It counts 3-2-1 first. " : "It starts without a 3-2-1. ");
        }
        if (w.top) {
            if (p.script() != null) p.place(p.script(), 0f);
            Prompter.toTop = true;
            b.append("Back at the top. ");
        }
        if (w.roll) {
            p.open(true);
            Prompter.rollBefore = SystemClock.uptimeMillis() + ROLL_MS;
        }
        boolean shows = Prompter.refresh();
        if (w.roll) b.append(shows ? "The words roll. " : "The words roll when Capture shows. ");
        Map<String, ?> now = kept.getAll();
        if (!now.equals(was)) {
            AppUndo.did(noun, () -> differs(was, kept.getAll()), () -> {
                SharedPreferences.Editor e = kept.edit();
                for (String k : now.keySet()) if (!was.containsKey(k)) e.remove(k);
                for (Map.Entry<String, ?> x : was.entrySet()) {
                    if (Objects.equals(x.getValue(), now.get(x.getKey()))) continue;
                    if (x.getValue() instanceof Boolean) e.putBoolean(x.getKey(), (Boolean) x.getValue());
                    else if (x.getValue() instanceof Float) e.putFloat(x.getKey(), (Float) x.getValue());
                    else e.putString(x.getKey(), String.valueOf(x.getValue()));
                }
                e.commit();
                Prompter.rollBefore = 0;
                Prompter.refresh();
                return "The teleprompter is as before.";
            });
        }
        return b.toString().trim();
    }

    /** What is kept that isn't as it was; the place in a script moves by itself while it is read. */
    private static String differs(Map<String, ?> was, Map<String, ?> now) {
        java.util.TreeMap<String, Object> d = new java.util.TreeMap<>();
        for (Map.Entry<String, ?> e : now.entrySet()) {
            if (!e.getKey().startsWith("place:") && !Objects.equals(e.getValue(), was.get(e.getKey()))) d.put(e.getKey(), e.getValue());
        }
        return d.toString();
    }

    /** How it is set, for him to read. */
    @NonNull
    public static String describe(@NonNull Context app) {
        PrompterPrefs p = new PrompterPrefs(app);
        return "Teleprompter: " + (p.open() ? "open" : "closed") + ", script " + (p.script() == null ? "none yet" : "“" + name(p.script()) + "”")
                + ", " + n(p.speed()) + " lines a second, look " + p.look() + ", letters " + Math.round(p.size() * 100) + " %"
                + (p.mirror() ? ", mirrored" : "") + (p.ticker() ? ", one line" : ", a column") + (p.countdown() ? ", counts 3-2-1" : ", no 3-2-1");
    }

    public static boolean hasScript(@NonNull Context app) { return new PrompterPrefs(app).script() != null; }

    private static String name(String rel) {
        String f = rel.substring(rel.lastIndexOf('/') + 1);
        int dot = f.lastIndexOf('.');
        return dot > 0 ? f.substring(0, dot) : f;
    }

    private static String n(float v) { return String.format(Locale.US, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", ""); }
}
