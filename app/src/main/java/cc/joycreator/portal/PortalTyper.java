package cc.joycreator.portal;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Carries what was typed to the computer, one event a command, in order. A full link is waited for, never skipped.
 * Nothing is logged. No Android here, so it is tested on the PC.
 */
final class PortalTyper {

    interface Out {
        String command(String json);
    }

    interface Pause {
        void millis(long n) throws InterruptedException;
    }

    private static final int PIECE = 1000;
    private static final int TRIES = 150;

    private PortalTyper() { }

    static List<JSONObject> key(String name) {
        List<JSONObject> out = new ArrayList<>();
        out.add(event("key", "k", name, "down", true));
        out.add(event("key", "k", name, "down", false));
        return out;
    }

    static List<JSONObject> events(TextSettler.Edit edit) {
        List<JSONObject> out = new ArrayList<>();
        if (edit.collapse) out.addAll(key("right"));
        arrows(out, edit.before);
        for (int i = 0; i < edit.backspaces; i++) out.addAll(key("backspace"));
        out.addAll(words(edit.text));
        arrows(out, edit.move);
        if (edit.select != 0) {
            out.add(event("key", "k", "shift", "down", true));
            arrows(out, edit.select);
            out.add(event("key", "k", "shift", "down", false));
        }
        return out;
    }

    /** Text as it stands, in pieces that fit one message. */
    static List<JSONObject> words(String text) {
        List<JSONObject> out = new ArrayList<>();
        String left = text;
        while (!left.isEmpty()) {
            int end = Math.min(left.length(), PIECE);
            if (end < left.length() && Character.isLowSurrogate(left.charAt(end))) end--;
            out.add(event("text", "s", left.substring(0, end), null, false));
            left = left.substring(end);
        }
        return out;
    }

    private static void arrows(List<JSONObject> out, int n) {
        for (int i = 0; i < Math.abs(n); i++) out.addAll(key(n > 0 ? "right" : "left"));
    }

    private static JSONObject event(String t, String k, String v, String k2, boolean v2) {
        try {
            JSONObject out = new JSONObject().put("t", t).put(k, v);
            return k2 == null ? out : out.put(k2, v2);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Empty when everything went, else why not, in plain words. */
    static String send(Out out, String to, List<JSONObject> events, Pause pause) {
        try {
            for (JSONObject event : events) {
                String command = new JSONObject().put("cmd", "input").put("args",
                        new JSONObject().put("to", to).put("ev", new org.json.JSONArray().put(event))).toString();
                for (int tries = 1; ; tries++) {
                    JSONObject reply = new JSONObject(out.command(command));
                    if (reply.optBoolean("ok")) break;
                    String why = reply.optString("error");
                    if (tries >= TRIES || !why.contains("keeping up")) return why.isEmpty() ? "?" : why;
                    pause.millis(20);
                }
            }
            return "";
        } catch (JSONException e) {
            return "?";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "?";
        }
    }
}
