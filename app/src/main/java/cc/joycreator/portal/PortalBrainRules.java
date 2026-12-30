package cc.joycreator.portal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * The plain part of {@link PortalBrain}: what is asked of the AI service, and what its answers mean. No Android, so it
 * is tested off the phone. The numbers are {@code AnswerEnd}'s, in portal/CONTRACT.md.
 */
final class PortalBrainRules {

    static final int WHOLE = 0, NO_AI = 1, REFUSED = 2, USED_UP = 3, NO_INTERNET = 4, FAILED = 7;

    /** Room for a model that thinks first; that the answer itself is short is asked for in {@link #WHO}. */
    static final int REPLY_TOKENS = 2500;
    static final int PAST = 6;

    static final String WHO = "You are Joybot, the small helper in Joy Portal, an app that joins a person's phone and "
            + "computers. They typed to you on their computer and you answer through their phone. Answer briefly, in "
            + "plain words, as plain text without markdown. Joy Portal can: pair devices; send files and folders between "
            + "them; browse shared folders; keep a folder the same on their own devices; share copied text, pictures and files between their own devices; show a "
            + "computer's screen on the phone and control it; type on a computer from the phone; play, pause and set the "
            + "volume of a computer; draw on a computer with a pen. You cannot do anything from this answer: you cannot "
            + "press, open, send, stop or change anything, and you cannot see their screen, files or devices. Never say "
            + "you did or will do something. If they want something done, tell them to ask Joybot in a few simple words "
            + "or to look in the app. If you do not know something about Joy Portal, say so.";

    private PortalBrainRules() {}

    /** A model is set up. A service of one's own needs a model chosen: the free default is OpenRouter's. */
    static boolean ready(boolean keyOrOwnAddress, boolean ownAddress, String model) {
        boolean chosen = model != null && !model.isEmpty() && !"openrouter/free".equals(model);
        return keyOrOwnAddress && (!ownAddress || chosen);
    }

    /** The request's body. {@code past} is the engine's {@code [{me, text}]}. */
    static String body(String model, JSONArray past, String words, boolean completionTokens) throws JSONException {
        JSONArray messages = new JSONArray().put(message("system", WHO));
        for (int i = Math.max(0, past.length() - PAST); i < past.length(); i++) {
            JSONObject line = past.getJSONObject(i);
            messages.put(message(line.getBoolean("me") ? "user" : "assistant", line.getString("text")));
        }
        messages.put(message("user", words));
        return new JSONObject().put("model", model).put("messages", messages)
                .put(completionTokens ? "max_completion_tokens" : "max_tokens", REPLY_TOKENS)
                .put("stream", true).toString();
    }

    private static JSONObject message(String role, String content) throws JSONException {
        return new JSONObject().put("role", role).put("content", content);
    }

    /** Some services refuse {@code max_tokens} and want the other name: then ask once more. */
    static boolean wantsOtherLimit(int status, String error) {
        return (status == 400 || status == 422) && error.contains("max_tokens");
    }

    /** Why a status that is not success ends the answer. The service's own words go no further. */
    static int reason(int status, String error) {
        String e = error.toLowerCase(Locale.ROOT);
        if (status == 402 || status == 429 || e.contains("insufficient_quota")) return USED_UP;
        return status >= 400 && status < 500 ? REFUSED : FAILED;
    }

    /** One line of the reply: words, its end, or why it broke. */
    static final class Said {
        final String text;
        final boolean done;
        /** {@link #WHOLE} unless the service reported an error in the reply. */
        final int why;

        Said(String text, boolean done, int why) {
            this.text = text;
            this.done = done;
            this.why = why;
        }
    }

    private static final Said NOTHING = new Said("", false, WHOLE);

    /** A line of a streamed reply ({@code data: {..}}), or the whole body of a service that does not stream. */
    static Said read(String line) {
        String data = line.trim();
        if (data.startsWith("data:")) data = data.substring(5).trim();
        if ("[DONE]".equals(data)) return new Said("", true, WHOLE);
        if (!data.startsWith("{")) return NOTHING;
        try {
            JSONObject in = new JSONObject(data);
            if (!in.isNull("error")) {
                JSONObject e = in.optJSONObject("error");
                return new Said("", true, reason(e == null ? 0 : e.optInt("code", 0), in.optString("error")));
            }
            JSONArray choices = in.optJSONArray("choices");
            if (choices == null || choices.length() == 0) return NOTHING;
            JSONObject choice = choices.getJSONObject(0);
            JSONObject part = choice.optJSONObject("delta");
            boolean whole = part == null;
            if (whole) part = choice.optJSONObject("message");
            String text = part == null || part.isNull("content") ? "" : part.optString("content", "");
            return new Said(text, whole || !choice.isNull("finish_reason"), WHOLE);
        } catch (JSONException broken) {
            return NOTHING;
        }
    }
}
