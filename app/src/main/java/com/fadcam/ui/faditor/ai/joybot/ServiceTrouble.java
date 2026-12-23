package com.fadcam.ui.faditor.ai.joybot;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What to tell the person when the AI service answers with trouble instead of a reply: always plain words, never a
 * code, a web page or the service's own JSON. The raw error stays in the log. Pure Java, so the bench reads it too.
 */
public final class ServiceTrouble {

    /** A web page came back instead of an answer: a Wi-Fi sign-in page, or an address that is no AI service. */
    static final String WEB_PAGE = "a web page answered";

    /** The answer's own wrapping was broken: nothing in it can be read. */
    static final String HALF_ANSWER = "the answer arrived in pieces";

    private static final Pattern CODE = Pattern.compile("^API error (\\d{3})\\b");
    private static final Pattern MESSAGE = Pattern.compile("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private ServiceTrouble() {}

    /** {@code raw}: "API error 502: body", "API error: message", {@link #WEB_PAGE} or {@link #HALF_ANSWER}. */
    public static String plain(String raw) {
        if (WEB_PAGE.equals(raw)) {
            return "A web page answered instead of the AI service. If this Wi-Fi has a sign-in page, open it in your"
                    + " browser first. Otherwise check the address in ⚙.";
        }
        Matcher m = CODE.matcher(raw);
        int code = m.find() ? Integer.parseInt(m.group(1)) : 0;
        String l = raw.toLowerCase(Locale.US);
        // Out of credit FIRST: OpenAI sends it as a 429 ("insufficient_quota"), the same code as
        // "busy", and the owner was told to wait a minute for an account that had no money on it
        // (Note 9, 2026-10-17).
        if (l.contains("insufficient_quota") || l.contains("no credits") || l.contains("credit_balance")
                || l.contains("billing") || l.contains("exceeded your current quota")) {
            return "That account has no credit left, so it can't answer. Add credit on the AI service's"
                    + " website (OpenAI: platform.openai.com → Settings → Billing), or tap the"
                    + " model name at the top and switch to your free models.";
        }
        // Said in many ways, and not only with the "wrong key" number: Google answers 400, and a reply can break off with it.
        if (l.contains("key limit")) {
            return "Your AI key has used up its own spending limit. Raise the limit on the AI service's website, or pick a"
                    + " free model (tap the model name at the top).";
        }
        if (l.matches("(?s).*api[ _-]?key.{0,40}(not valid|invalid|incorrect|expired|revoked|disabled|not found|missing).*")
                || l.matches("(?s).*(invalid|incorrect|expired|revoked|disabled|wrong|missing|no)[ _-](x-)?api[ _-]?key.*")
                || l.contains("authentication_error") || l.contains("user not found")) {
            return "The AI service didn't accept the key. Check it in ⚙.";
        }
        if (is(code, 429, l) || l.contains("rate limit") || l.contains("rate-limit")) {
            return "The AI service is busy, or I've hit its limit for now (free models allow a few "
                    + "requests a minute). Try again in a minute, or pick another model in ⚙.";
        }
        if (is(code, 401, l) || l.contains("unauthorized") || l.contains("invalid api key")
                || l.contains("no auth")) {
            return "The AI service didn't accept the key. Check it in ⚙.";
        }
        if (is(code, 402, l) || l.contains("credit") || l.contains("insufficient")) {
            return "That model needs credit on your AI account. Pick a free one in ⚙, or add credit.";
        }
        if (code >= 500 || code == 408 || HALF_ANSWER.equals(raw)
                || code == 0 && (l.contains("overloaded") || l.contains("provider returned error") || l.contains("internal error")
                || l.contains("server error") || l.contains("unavailable"))) {
            return "The AI service is having trouble right now. Try again in a minute, or pick another model"
                    + " (tap its name at the top).";
        }
        if (code == 403) {
            return "The AI service said no to this request. Check the key in ⚙, or pick another model"
                    + " (tap its name at the top).";
        }
        if (code == 404) {
            return "The AI service doesn't have that model, or its address is wrong. Pick another model (tap its"
                    + " name at the top), or check the address in ⚙.";
        }
        if (tooLong(raw)) {
            return "That was too much for this model to read at once. Start a new chat, or send it in smaller pieces.";
        }
        String said = message(raw);
        return said == null
                ? "The AI service couldn't answer that. Try again, or pick another model (tap its name at the top)."
                : "The AI service couldn't answer that. It said: “" + said + "”";
    }

    /** The service says the conversation is more than this model can read at once. */
    public static boolean tooLong(String raw) {
        String l = raw.toLowerCase(Locale.US);
        return raw.startsWith("API error 413") || l.contains("context length") || l.contains("context_length")
                || l.contains("context window") || l.contains("too long") || l.contains("too many tokens")
                || l.contains("reduce the length");
    }

    /** The code when the service gave one; the number anywhere in its words otherwise. */
    private static boolean is(int code, int want, String lower) {
        return code != 0 ? code == want : lower.contains(String.valueOf(want));
    }

    /** The service's own sentence, when it reads like one; null for JSON, HTML, codes and nothing. */
    private static String message(String raw) {
        Matcher m = MESSAGE.matcher(raw);
        String s = m.find() ? m.group(1).replace("\\\"", "\"").replace("\\n", " ")
                : raw.startsWith("API error: ") ? raw.substring(11) : null;
        if (s == null) return null;
        s = s.trim();
        if (PlainTrouble.isTechnical(s)) return null;
        if (s.length() < 8 || s.length() > 160 || !s.contains(" ") || s.indexOf('{') >= 0 || s.indexOf('<') >= 0) return null;
        return s;
    }
}
