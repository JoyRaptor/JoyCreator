package com.fadcam.ui.faditor.ai.joybot;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The 14 Editor settings, asked of Joybot in words, with no AI. This only reads the sentence; the chat does it.
 * Pure Java: tested off the phone (HelpQuestionsTest). A question gets an answer from the help book instead.
 */
public final class StudioSettingsTalk {
    private StudioSettingsTalk() { }

    public enum Setting { SEE_THROUGH, WIDE, SECOND_SIDE, LEFT, COLUMN, SAFE_ZONE, TRANSCRIBE, LAYERS_AFTER, ORPHANS,
        OVERLAP, WAVEFORM, SOUND_DELAY, SELF_CONTAINED, IN_STEP }

    /** What was asked. {@code value}: "on"/"off", a choice, a number, "+10"/"-10", or "open". */
    public static final class Ask {
        public final Setting setting;
        public final String value;
        Ask(Setting setting, String value) { this.setting = setting; this.value = value; }
    }

    private static final Pattern NUMBER = Pattern.compile("-?\\d+");

    public static Ask read(String text) {
        // As typed first: mending a typo can also "mend" a right word ("area" to "are"). Mended when that reads nothing.
        Ask typed = read(text, text);
        return typed != null ? typed : read(text, HelpWords.mend(text));
    }

    private static Ask read(String text, String words) {
        String t = words.toLowerCase(Locale.US).replace("’", "").replace("'", "").replace('-', ' ').trim();
        String raw = text.toLowerCase(Locale.US);
        if (t.endsWith("?") && !t.matches("(can|could|will|would) you\\b(?s).*") || HelpBook.asksOnly(text)) return null;
        if (has(t, "(isnt|doesnt|wont|cant|not working|broken|by itself|on its own)")) return null;

        if (has(t, "drawers?") && has(t, "(see through|transparent|transparency|opaque|solid)")) {
            Matcher n = NUMBER.matcher(t);
            if (n.find()) return new Ask(Setting.SEE_THROUGH, n.group());
            if (has(t, "(less see through|less transparent|more (solid|opaque)|darker)")) return new Ask(Setting.SEE_THROUGH, "-10");
            if (has(t, "(more see through|more transparent|less (solid|opaque)|see through more)")) return new Ask(Setting.SEE_THROUGH, "+10");
            return null;
        }
        if (has(t, "(second drawer|other drawer)")) return onOff(Setting.SECOND_SIDE, t);
        if (has(t, "(left hand(ed)?|right hand(ed)?|drawers? (on|to) the (left|right))")) {
            boolean right = has(t, "(right hand(ed)?|the right)");
            Ask a = onOff(Setting.LEFT, t);
            boolean off = a != null && "off".equals(a.value);
            return new Ask(Setting.LEFT, right != off ? "off" : "on");
        }
        if (has(t, "(tall column|full height drawers?)")) return onOff(Setting.COLUMN, t);
        if (has(t, "drawers?") && has(t, "(drop down|dropdown|beside|automatic|auto)")) {
            return new Ask(Setting.WIDE, has(t, "(drop down|dropdown)") ? "drop" : has(t, "beside") ? "beside" : "auto");
        }
        if (has(t, "(safe zone|safe area)") || raw.contains("9:16 guide")) return onOff(Setting.SAFE_ZONE, t);
        if (has(t, "transcri\\w*") && has(t, "(ask|asking|offer|offering)")) return onOff(Setting.TRANSCRIBE, t);
        if (has(t, "(length change|change (a |the )?length|shorten\\w*|lengthen\\w*)") && has(t, "(layers?|objects?)")) {
            String v = has(t, "(ask|asking)") && !has(t, "(stop|dont) ask\\w*") ? "ASK"
                    : has(t, "(leave|stay|keep .* where|dont move|stop moving)") ? "LEAVE" : has(t, "move") ? "MOVE" : null;
            return v == null ? null : new Ask(Setting.LAYERS_AFTER, v);
        }
        if (has(t, "(deleted clips?|delete a clip|clip i delete|when i delete)") && has(t, "(objects?|layers?|keep|delete them|ask)")) {
            String v = has(t, "(ask|asking)") ? "ask" : has(t, "keep") ? "reanchor"
                    : has(t, "(delete|remove) (them|the objects?|objects?|layers?)") ? "delete" : null;
            return v == null ? null : new Ask(Setting.ORPHANS, v);
        }
        if (has(t, "overlap\\w*") && has(t, "transitions?")) return onOff(Setting.OVERLAP, t);
        if (has(t, "preview in step")) {
            return has(t, "(automatic|automatically|auto)") ? new Ask(Setting.IN_STEP, "auto") : onOff(Setting.IN_STEP, t);
        }
        if (has(t, "waveform visuali[sz]er")) return order(t) ? new Ask(Setting.WAVEFORM, "open") : null;
        if (has(t, "(sound delay|audio delay|a/v sync|av sync|audio sync)") || raw.contains("a/v sync")) {
            Matcher n = NUMBER.matcher(raw);
            if (n.find() && has(t, "(set|make|put|use|to)")) return new Ask(Setting.SOUND_DELAY, n.group());
            return order(t) ? new Ask(Setting.SOUND_DELAY, "open") : null;
        }
        if (has(t, "(self contained|copy (all )?(the )?(files|media) into (the |this )?project)")) {
            return order(t) ? new Ask(Setting.SELF_CONTAINED, "open") : null;
        }
        return null;
    }

    private static boolean order(String t) {
        return has(t, "(open|show|set|adjust|change|make|copy|do|run|start)");
    }

    private static Ask onOff(Setting s, String t) {
        if (has(t, "(off|hide|disable|stop|dont|remove|without|no more|never)")) return new Ask(s, "off");
        if (has(t, "(turn on|switch on|enable|show|use|start|give me|put|make|allow|ask me|always)") || t.matches("(?s).*\\bon[.!]?")) {
            return new Ask(s, "on");
        }
        return null;
    }

    private static boolean has(String t, String words) {
        return Pattern.compile("\\b" + words + "\\b").matcher(t).find();
    }
}
