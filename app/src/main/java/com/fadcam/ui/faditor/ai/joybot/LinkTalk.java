package com.fadcam.ui.faditor.ai.joybot;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Make the hat follow Bob's left hand", read with no AI: who should follow whom, or let go, or what a pin is called now.
 * It only reads the sentence; the chat finds the things by name. Pure Java, tested off the phone.
 */
public final class LinkTalk {
    private LinkTalk() { }

    public static final class Ask {
        /** "link", "unlink" or "name". */
        public final String what;
        /** The one that follows or lets go; the pin to name. */
        public final String thing;
        /** What it follows; the pin's new name; "" for unlink. */
        public final String other;

        Ask(String what, String thing, String other) {
            this.what = what;
            this.thing = thing;
            this.other = other;
        }
    }

    private static final String PLEASE = "^(?:(?:hey )?joybot,? )?(?:please |(?:can|could|will|would) you (?:please )?|i (?:want|need) you to )?";
    private static final String END = "(?: from now on| for me)?(?: please)?$";
    private static final Pattern FOLLOW = p("(?:make|have|let|get) (.+?) (?:to )?(?:follow|move with|stick to|go with|ride on)s? (.+?)");
    private static final Pattern SHOULD = p("(?:i (?:want|need) )?(.+?) (?:should|to|must) (?:follow|move with|stick to|go with) (.+?)");
    private static final Pattern ATTACH = p("(?:attach|link|stick|glue|tie|fix|parent|connect|pin) (.+?) (?:on ?to|to|with) (.+?)");
    private static final Pattern FREE = p("(?:unlink|detach|unstick|unpin|unparent|let go of|release) (.+?)(?: from .+?)?");
    private static final Pattern STOP = p("(?:make |have |let |get )?(.+?) (?:stop|not|no longer) follow(?:ing)?(?: .+?)?");
    private static final Pattern STOPS = p("stop (.+?) (?:from )?following(?: .+?)?");
    private static final Pattern NAME = p("(?:name|call|rename|label) (.+?\\bpin \\d+)(?: to| as)?,? (.+?)");

    private static Pattern p(String middle) { return Pattern.compile(PLEASE + middle + END); }

    /** Null when the sentence is not about this. */
    public static Ask read(String text) {
        String t = text.replace('’', '\'').replaceAll("[“”\"]", "").replaceAll("\\s+", " ").trim().replaceAll("[.!?]+$", "").toLowerCase(Locale.ROOT);
        if (t.length() > 120) return null;
        Matcher m = NAME.matcher(t);
        if (m.matches()) return new Ask("name", m.group(1), m.group(2));
        for (Pattern p : new Pattern[]{STOPS, STOP, FREE}) {
            if ((m = p.matcher(t)).matches()) return thing(m.group(1)) ? new Ask("unlink", m.group(1), "") : null;
        }
        for (Pattern p : new Pattern[]{FOLLOW, ATTACH, SHOULD}) {
            if ((m = p.matcher(t)).matches()) return thing(m.group(1)) && thing(m.group(2)) ? new Ask("link", m.group(1), m.group(2)) : null;
        }
        return null;
    }

    /** "How does it know when to follow me" names no two things. */
    private static boolean thing(String s) {
        return s.split(" ").length <= 8 && !s.matches("(how|why|what|when|where|who|does|do|is|are|if)\\b.*");
    }

    /** "this", "it": what is picked on the timeline. */
    public static boolean picked(String s) {
        return s.matches("this|it|that|the (selected|picked)( one| layer| thing)?|this (one|layer|picture|title|sprite)");
    }
}
