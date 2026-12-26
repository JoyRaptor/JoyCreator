package cc.joycreator.portal;

import android.app.Notification;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

import com.fadcam.FLog;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Which apps' messages may go to the owner's own computers, and how an answer is handed back to the app. Only package
 * and app names are kept on disk. Message text is never written down or logged.
 */
final class PortalTexts {

    private static final String PREFS = "portal_texts";
    private static final String CHOSEN = "chosen";
    /** Package name to app name, for the apps that have sent a message: what the owner can choose from. */
    private static final String SEEN = "seen:";
    private static final int ANSWERABLE_MAX = 50;

    /** In memory only: how to answer the latest messages. */
    private static final Map<Integer, Notification.Action> answerable = new LinkedHashMap<>();
    private static int last;

    private PortalTexts() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** None until the owner ticks one. */
    static Set<String> chosen(Context c) {
        return new HashSet<>(prefs(c).getStringSet(CHOSEN, new HashSet<>()));
    }

    static void choose(Context c, String pkg, boolean on) {
        Set<String> set = chosen(c);
        if (on) set.add(pkg);
        else set.remove(pkg);
        prefs(c).edit().putStringSet(CHOSEN, set).apply();
    }

    static void saw(Context c, String pkg, String label) {
        if (!label.equals(prefs(c).getString(SEEN + pkg, null))) prefs(c).edit().putString(SEEN + pkg, label).apply();
    }

    /** Package name to app name. */
    static Map<String, String> seen(Context c) {
        Map<String, String> out = new java.util.TreeMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey().startsWith(SEEN)) out.put(e.getKey().substring(SEEN.length()), String.valueOf(e.getValue()));
        }
        return out;
    }

    /** The notification's own reply action: the one that takes free words. Null when it has none. */
    static Notification.Action replyAction(Notification n) {
        if (n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            RemoteInput[] in = a.getRemoteInputs();
            if (in == null || a.actionIntent == null) continue;
            for (RemoteInput r : in) {
                if (r.getAllowFreeFormInput()) return a;
            }
        }
        return null;
    }

    static synchronized int keep(Notification.Action reply) {
        int id = ++last;
        if (reply != null) {
            answerable.put(id, reply);
            if (answerable.size() > ANSWERABLE_MAX) answerable.remove(answerable.keySet().iterator().next());
        }
        return id;
    }

    /** Hand the words to the app. False when that message can no longer be answered. */
    private static boolean send(Context c, int id, String text) {
        Notification.Action a;
        synchronized (PortalTexts.class) {
            a = answerable.get(id);
        }
        if (a == null || text.isEmpty()) return false;
        Intent fill = new Intent();
        Bundle words = new Bundle();
        for (RemoteInput r : a.getRemoteInputs()) words.putCharSequence(r.getResultKey(), text);
        RemoteInput.addResultsToIntent(a.getRemoteInputs(), fill, words);
        try {
            a.actionIntent.send(c, 0, fill);
            return true;
        } catch (android.app.PendingIntent.CanceledException | RuntimeException e) {
            FLog.w("Portal", "an answer was not taken: " + e.getClass().getSimpleName());
            return false;
        }
    }

    /** The engine's event {@code app_text_reply}: do it and say how it went. False when the event is another one. */
    static boolean answered(Context c, PortalEngine engine, String json) {
        if (!json.contains("\"app_text_reply\"")) return false;
        try {
            JSONObject in = new JSONObject(json);
            if (!"app_text_reply".equals(in.optString("name"))) return false;
            JSONObject d = in.getJSONObject("data");
            boolean ok = chosenAny(c) && send(c, d.getInt("id"), d.getString("text"));
            String out = new JSONObject().put("cmd", "text_replied")
                    .put("args", new JSONObject().put("req", d.getString("req")).put("ok", ok)).toString();
            // Not from inside the engine's own call.
            new Thread(() -> engine.command(out), "portal-answer").start();
        } catch (JSONException e) {
            FLog.w("Portal", "an answer could not be read");
        }
        return true;
    }

    private static boolean chosenAny(Context c) {
        return !chosen(c).isEmpty();
    }
}
