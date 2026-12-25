package cc.joycreator.avatar.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

/**
 * Joybot's hands on a card of this room (R-AV1): what is on the card in words, and a control set the way a finger sets it. He uses
 * the card's own sliders, ticks and chips, so whatever a card can do he can do, by the same edit and the same named undo step.
 */
public final class CardHands {
    private CardHands() { }

    /** What a slider's row carries besides its views. */
    private static final class Slider {
        final String label;
        final double min, max, step, value;
        final String shows;
        final DoubleConsumer set;

        Slider(String label, double min, double max, double step, double value, String shows, DoubleConsumer set) {
            this.label = label;
            this.min = min;
            this.max = max;
            this.step = step;
            this.value = value;
            this.shows = shows;
            this.set = set;
        }
    }

    private static final class Tick {
        final String label;
        final boolean on;

        Tick(String label, boolean on) {
            this.label = label;
            this.on = on;
        }
    }

    /** Only the person's own finger: the microphone, the camera, a button that is held. */
    private static final Object BY_HAND = new Object();

    static <V extends View> V slider(V row, String label, double min, double max, double step, double value, String shows, DoubleConsumer set) {
        row.setTag(R.id.avatar_joybot_control, new Slider(label, min, max, step, value, shows, set));
        return row;
    }

    static <V extends View> V tick(V row, String label, boolean on) {
        row.setTag(R.id.avatar_joybot_control, new Tick(label, on));
        return row;
    }

    static <V extends View> V byHand(V v) {
        v.setTag(R.id.avatar_joybot_control, BY_HAND);
        return v;
    }

    /** One control as it stands. */
    public static final class Control {
        public final String section, label;
        final Slider slider;
        final boolean tick, on;
        final View view;

        Control(String section, String label, Slider slider, boolean tick, boolean on, View view) {
            this.section = section;
            this.label = label;
            this.slider = slider;
            this.tick = tick;
            this.on = on;
            this.view = view;
        }

        /** "Depth 12 (0 to 30)", "Breathing [on]", "Mirror". */
        @NonNull
        public String words() {
            if (slider == null) return label + (tick ? on ? " [on]" : " [off]" : on ? " [chosen]" : "");
            String v = num(slider.value);
            return label + " " + v + " (" + num(slider.min) + " to " + num(slider.max) + (slider.shows == null || slider.shows.equals(v) ? "" : ", shown as “" + slider.shows + "”") + ")";
        }
    }

    private static String num(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-6 ? String.valueOf(Math.round(v)) : String.format(Locale.US, "%.2f", v).replaceAll("0+$", "");
    }

    /** Every control of a card, folded sections too, top to bottom. */
    @NonNull
    public static List<Control> read(@NonNull View card) {
        List<Control> out = new ArrayList<>();
        walk(card, new String[]{""}, out);
        return out;
    }

    private static void walk(View v, String[] section, List<Control> out) {
        if (v instanceof TextView && Boolean.TRUE.equals(v.getTag(R.id.avatar_section_start))) {
            section[0] = String.valueOf(((TextView) v).getText()).trim();
            return;
        }
        Object tag = v.getTag(R.id.avatar_joybot_control);
        if (tag == BY_HAND) return;
        if (tag instanceof Slider) {
            out.add(new Control(section[0], ((Slider) tag).label, (Slider) tag, false, false, v));
            return;
        }
        if (tag instanceof Tick) {
            out.add(new Control(section[0], ((Tick) tag).label, null, true, ((Tick) tag).on, v));
            return;
        }
        if (v.hasOnClickListeners()) {
            String label = text(v).trim();
            if (!label.isEmpty()) out.add(new Control(section[0], label, null, false, v.isSelected(), v));
            return;
        }
        if (!(v instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) v;
        if (g instanceof LinearLayout && RoomSeg.TRACK.equals(g.getTag()) && g.getParent() instanceof ViewGroup) {     // "Drawn facing": Left, Front, Right
            String of = text(((ViewGroup) g.getParent()).getChildAt(0)).trim();
            for (int i = 0; i < g.getChildCount(); i++) {
                View o = g.getChildAt(i);
                out.add(new Control(section[0], of + ": " + text(o).trim(), null, false, o.isSelected(), o));
            }
            return;
        }
        for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), section, out);
    }

    private static String text(View v) {
        if (v instanceof TextView) return String.valueOf(((TextView) v).getText());
        StringBuilder b = new StringBuilder();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            String s = text(((ViewGroup) v).getChildAt(i)).trim();
            if (!s.isEmpty()) b.append(b.length() == 0 ? "" : " ").append(s);
        }
        return b.toString();
    }

    /** The card in words, one line per section. */
    @NonNull
    public static String describe(@NonNull List<Control> controls) {
        StringBuilder b = new StringBuilder();
        String in = null;
        for (Control c : controls) {
            if (!c.section.equals(in)) {
                b.append(b.length() == 0 ? "" : "\n").append(c.section.isEmpty() ? "" : c.section + ": ");
                in = c.section;
            } else b.append("; ");
            b.append(c.words());
        }
        return b.toString();
    }

    private static String plain(@Nullable String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** The controls a name fits: exactly, or else as a part of the label; {@code section} narrows it. */
    @NonNull
    public static List<Control> find(@NonNull List<Control> all, @NonNull String name, @Nullable String section) {
        String want = plain(name), in = plain(section);
        List<Control> exact = new ArrayList<>(), part = new ArrayList<>();
        for (Control c : all) {
            if (!in.isEmpty() && !plain(c.section).contains(in)) continue;
            String l = plain(c.label);
            if (l.equals(want)) exact.add(c);
            else if (!want.isEmpty() && l.contains(want)) part.add(c);
        }
        return exact.isEmpty() ? part : exact;
    }

    /** What {@link #set} refuses with: words for the person. */
    public static final class Not extends Exception {
        Not(String why) {
            super(why);
        }
    }

    /**
     * Sets one control as a finger does. {@code value}: a slider's number; on or off for a tick or a chip that stays lit; nothing for a
     * chip that does something. False when it stood that way already.
     */
    public static boolean set(@NonNull Control c, @Nullable String value) throws Not {
        String v = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (c.slider != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[-+]?[0-9]*\\.?[0-9]+").matcher(v);
            if (!m.find()) throw new Not(c.label + " needs a number, " + num(c.slider.min) + " to " + num(c.slider.max) + ". It is " + num(c.slider.value) + " now.");
            double want = Double.parseDouble(m.group());
            if (want < c.slider.min - 1e-6 || want > c.slider.max + 1e-6)
                throw new Not(c.label + " goes from " + num(c.slider.min) + " to " + num(c.slider.max) + ", not " + num(want) + ".");
            double at = c.slider.min + Math.rint((want - c.slider.min) / c.slider.step) * c.slider.step;
            if (Math.abs(at - c.slider.value) < c.slider.step / 1000) return false;
            c.slider.set.accept(at);
            return true;
        }
        boolean off = v.matches("off|false|no|0"), on = v.matches("on|true|yes|1");
        if (on && c.on || off && !c.on) return false;
        if (c.tick && !on && !off) throw new Not(c.label + " is on or off. It is " + (c.on ? "on" : "off") + " now.");
        c.view.performClick();
        return true;
    }
}
