package com.fadcam.ui.faditor.ai.joybot;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BOT2-m: something went wrong, in the person's words. Everything Joybot shows about a failure passes through here: a key is
 * never shown, and neither is an error number, an exception's name, JSON, or an id the app gave a clip. The raw text stays in
 * the log. Pure Java: tested off the phone (TroubleE2E, IdeaEngineTest).
 */
public final class PlainTrouble {
    private PlainTrouble() { }

    public static final String STEP_FAILED = "That step didn't work.";

    /** Anything shaped like a key of the services the app knows, however short a piece of it. */
    private static final Pattern KEY = Pattern.compile("(?<![A-Za-z0-9_-])(?:sk-|AIza|gsk_|xai-|Bearer\\s+)[A-Za-z0-9_*.…-]{4,}");
    private static final Pattern TECHNICAL = Pattern.compile(
            "(?i:\\b(error|code|status|http)\\W{0,3}\\d{3}\\b)"
            + "|\\b\\w*(Exception|Throwable)\\b|(?i:\\b(json|null|nan|undefined|regex|args?|argument|parse|api|stack trace)\\b)"
            + "|[{}<>\\[\\]\\\\]|(?i:\\bhttps?\\b)|\\b[a-z]+_[a-z_]+\\b|\\b[a-z]+[A-Z][A-Za-z]*\\b"
            + "|\\b(java|android|com|org)\\.[a-z]|\\bE(NOSPC|IO|ACCES|ROFS|PERM|NOENT)\\b|(^|\\s|:)/(data|storage|sdcard|proc)/"
            + "|content://|file://|\\breq_|\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|\\bOp \\d");
    private static final Pattern MISSING = Pattern.compile(
            "(?i)\\b(project|audio clip|clip|item|layer|overlay|text|sheet|sequence|transition|picture|sound|asset|marker|track|transcript)s? "
            + "(?:is |was )?not found");
    private static final Pattern ID = Pattern.compile("\\b(?=[0-9a-f-]*\\d)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\\b");

    /** The text with any key in it blanked. */
    public static String hideKeys(String s) {
        return s == null ? "" : KEY.matcher(s).replaceAll("(your key)");
    }

    /** Whether this sentence names the insides of a service or of the app. */
    public static boolean isTechnical(String s) {
        return KEY.matcher(s).find() || ID.matcher(s).find() || TECHNICAL.matcher(s).find();
    }

    /** Why something failed, from what was thrown; {@code otherwise} (a whole sentence) when its own words are no use. */
    public static String why(Throwable t, String otherwise) {
        Throwable x = t;
        for (int deep = 0; x != null && deep < 8; deep++, x = x.getCause()) {
            String m = String.valueOf(x.getMessage());
            if (outOfRoom(m)) return NO_ROOM;
            if (x instanceof OutOfMemoryError) return "It was too big for the phone's memory.";
            if (x instanceof SecurityException) return "The phone didn't let me open it.";
            if (x instanceof java.net.UnknownHostException) return "I couldn't reach the internet.";
            if (x instanceof java.net.SocketTimeoutException) return "It took too long to answer.";
            if (x instanceof java.io.FileNotFoundException) return "The file isn't there any more.";
        }
        return plain(t == null ? null : t.getMessage(), otherwise);
    }

    /** "The export didn't start." with the reason after it when there is one worth reading ({@code lead} has no full stop). */
    public static String because(String lead, Throwable t) {
        String w = why(t, "");
        return lead + "." + (w.isEmpty() ? "" : " " + w);
    }

    private static final String NO_ROOM = "The phone is out of storage. Free some space and try again.";

    private static boolean outOfRoom(String s) {
        return s.contains("ENOSPC") || s.toLowerCase(Locale.US).contains("no space left");
    }

    /** The plain sentences at the front of {@code said}; {@code otherwise} when there are none. */
    public static String plain(String said, String otherwise) {
        String s = said == null ? "" : said.trim();
        StringBuilder kept = new StringBuilder();
        for (String one : s.split("(?<=[.!?:;])\\s+|\\n+")) {
            if (one.trim().isEmpty()) continue;
            if (isTechnical(one)) break;
            kept.append(kept.length() > 0 ? " " : "").append(one.trim());
        }
        String out = kept.toString();
        if (out.endsWith(":") || out.endsWith(";")) out = out.substring(0, out.length() - 1).trim() + ".";
        // A word or two on their own ("Timeout", "Bad request") tell nobody anything.
        if (out.length() < 8 || !out.contains(" ")) return otherwise;
        return Character.toUpperCase(out.charAt(0)) + out.substring(1);
    }

    /** What the chat says of one failed step: a tool's own answer ("Error: …"), written for the AI, in the person's words. */
    public static String step(String raw) {
        String t = raw == null ? "" : raw.trim();
        t = t.replaceFirst("^(Error|Apply failed|Validation failed|Synthesis failed|Fix failed)([^:.]{0,40}:|\\b)\\s*", "")
                .replaceFirst("^(Op \\d+ \\([A-Z_]+\\)|Failed applying op \\d+ \\([A-Z_]+\\))( would fail)?:?\\s*", "").trim();
        String l = t.toLowerCase(Locale.US);
        if (t.contains("newOrder")) return "That didn't fit the film as it is now, so nothing was changed. Ask me again and I'll take a fresh look.";
        if (l.startsWith("unknown tool") || l.startsWith("there's no action called")) return "I don't have a way to do that.";
        if (t.startsWith("Which one? ")) return "More than one thing here has that name, so tell me which one you mean.";
        if (l.contains("timed out")) return "That took longer than I can wait. Try a shorter clip, or run it from the editor's tools.";
        if (l.contains("unknownhost") || l.contains("unable to resolve")) {
            return "I need the internet once to download the speech model. Connect and try again.";
        }
        if (outOfRoom(t)) return NO_ROOM;
        Matcher m = MISSING.matcher(t);
        if (m.find()) return "I couldn't find that " + m.group(1).toLowerCase(Locale.US) + ".";
        // The action list's own check of what the AI sent ("set_text_words: words is required: …").
        if (t.matches("(?s)^[a-z]+(_[a-z]+)+: .*")) return "I didn't put that step together properly, so it didn't run.";
        return plain(t, STEP_FAILED);
    }
}
