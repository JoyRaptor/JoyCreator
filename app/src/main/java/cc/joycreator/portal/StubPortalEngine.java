package cc.joycreator.portal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Pretend answers for every command in the spec's bridge table. Nothing leaves the phone. */
final class StubPortalEngine implements PortalEngine {

    private static final long MB = 1024 * 1024;

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Set<Integer> cancelled = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService later = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "portal-stub");
        t.setDaemon(true);
        return t;
    });
    private final long step;

    private boolean paired;
    private boolean forgotDesk;
    private boolean forgotLaptop;
    private String folder = "Download/Joy Portal";
    private int volume = 40;
    private boolean playing;
    private int jobs;

    StubPortalEngine() {
        this(400);
    }

    /** @param stepMillis how long each pretend step takes */
    StubPortalEngine(long stepMillis) {
        step = stepMillis;
    }

    @Override public void addListener(Listener listener) {
        listeners.add(listener);
    }

    @Override public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    @Override public synchronized String command(String json) {
        try {
            JSONObject in = new JSONObject(json);
            JSONObject a = in.optJSONObject("args");
            if (a == null) a = new JSONObject();
            switch (in.getString("cmd")) {
                case "devices":
                    return ok(devices());
                case "pair_open":
                    return ok(new JSONObject().put("ticket", "pretend-ticket-7Q4M")
                            .put("qr", "pretend-ticket-7Q4M"));
                case "pair_join":
                    if (a.optString("ticket").isEmpty()) return fail("That pairing code is empty.");
                    event("pair_number", new JSONObject().put("number", "4821").put("name", "Studio tablet"), 1);
                    return ok(new JSONObject());
                case "pair_answer":
                    if (a.optBoolean("yes")) {
                        paired = true;
                        event("paired", new JSONObject().put("id", "stub-tablet"), 1);
                        event("devices", devices(), 1);
                    }
                    return ok(new JSONObject());
                case "forget":
                    String gone = a.optString("id");
                    if ("stub-desk".equals(gone)) forgotDesk = true;
                    else if ("stub-laptop".equals(gone)) forgotLaptop = true;
                    else if ("stub-tablet".equals(gone)) paired = false;
                    else return fail("That device is not paired.");
                    event("devices", devices(), 1);
                    return ok(new JSONObject());
                case "introduce":
                    return ok(new JSONObject().put("on", true).put("demote", true));
                case "brought":                           // who came through the desk computer: one he knows, one he does not
                    JSONArray came = new JSONArray();
                    if ("stub-desk".equals(a.optString("id"))) {
                        if (!forgotLaptop) came.put(new JSONObject().put("id", "stub-laptop").put("name", "Laptop").put("kind", "computer").put("online", false));
                        came.put(new JSONObject().put("id", "stub-unknown").put("name", "DESKTOP-4F2K").put("kind", "computer").put("online", true));
                    }
                    return ok(new JSONObject().put("devices", came));
                case "send_files":
                    JSONArray send = a.optJSONArray("paths");
                    if (a.optString("to").isEmpty() || send == null || send.length() == 0) return fail("Nothing to send.");
                    return ok(job(send, "out"));
                case "fetch":
                    JSONArray get = a.optJSONArray("paths");
                    if (a.optString("from").isEmpty() || get == null || get.length() == 0) return fail("Nothing to fetch.");
                    return ok(job(get, "in"));
                case "cancel":
                    cancelled.add(a.optInt("job"));
                    return ok(new JSONObject());
                case "receive_folder":
                    if (!a.optString("path").isEmpty()) folder = a.optString("path");
                    return ok(new JSONObject().put("path", folder));
                case "input":
                    return ok(new JSONObject());
                case "media":
                    if (a.has("volume")) volume = Math.max(0, Math.min(100, a.optInt("volume")));
                    if ("play".equals(a.optString("do"))) playing = !playing;
                    if ("mute".equals(a.optString("do"))) volume = 0;
                    JSONObject media = new JSONObject().put("title", "").put("artist", "")
                            .put("playing", playing).put("volume", volume);
                    event("media", media, 1);
                    return ok(media);
                case "copied":
                    return ok(new JSONObject());
                case "clips":
                    return ok(clips());
                case "clip_use":
                    event("clips", clips(), 1);
                    return ok(new JSONObject());
                case "browse":
                    return ok(new JSONObject().put("path", a.optString("path")).put("items", items()));
                case "just_now":
                    return ok(items());
                default:
                    return fail("Joy Portal does not know how to do that yet.");
            }
        } catch (JSONException e) {
            return fail("Joy Portal could not read that request.");
        }
    }

    private JSONArray devices() throws JSONException {
        JSONArray list = new JSONArray();
        if (!forgotDesk) list.put(device("stub-desk", "Desk computer", "computer", "online", "direct"));
        if (!forgotLaptop) list.put(device("stub-laptop", "Laptop", "computer", "asleep", "none"));
        if (paired) list.put(device("stub-tablet", "Studio tablet", "phone", "online", "relay"));
        return list;
    }

    private static JSONObject device(String id, String name, String kind, String state, String path) throws JSONException {
        return new JSONObject().put("id", id).put("name", name).put("kind", kind)
                .put("state", state).put("path", path).put("mine", true);
    }

    private static JSONArray clips() throws JSONException {
        long now = System.currentTimeMillis();
        JSONArray on = new JSONArray().put("stub-desk");
        return new JSONArray()
                .put(new JSONObject().put("id", "c1").put("kind", "text").put("preview", "A line copied on the computer")
                        .put("at", now - 60_000).put("on", on))
                .put(new JSONObject().put("id", "c2").put("kind", "image").put("preview", "sketch.png")
                        .put("at", now - 600_000).put("on", on));
    }

    private static JSONArray items() throws JSONException {
        long now = System.currentTimeMillis();
        return new JSONArray()
                .put(new JSONObject().put("name", "Pictures").put("dir", true).put("size", 0).put("at", now - 86_400_000))
                .put(new JSONObject().put("name", "sketch.png").put("dir", false).put("size", 2 * MB).put("at", now - 600_000))
                .put(new JSONObject().put("name", "notes.txt").put("dir", false).put("size", 1200).put("at", now - 3_600_000));
    }

    /** A job that waits, moves in four steps and is done, unless it is cancelled. */
    private JSONObject job(JSONArray paths, String dir) throws JSONException {
        final int job = ++jobs;
        String first = paths.optString(0);
        String name = first.substring(first.lastIndexOf('/') + 1);
        if (paths.length() > 1) name += " +" + (paths.length() - 1);
        final long total = 8 * MB * paths.length();
        for (int i = 0; i <= 4; i++) {
            final String state = i == 0 ? "waiting" : i == 4 ? "done" : "moving";
            event("job", new JSONObject().put("job", job).put("name", name).put("done", total * i / 4)
                    .put("total", total).put("state", state).put("dir", dir), i + 1);
        }
        return new JSONObject().put("job", job);
    }

    private void event(String name, Object data, int steps) throws JSONException {
        final String json = new JSONObject().put("name", name).put("data", data).toString();
        final int job = "job".equals(name) ? ((JSONObject) data).getInt("job") : 0;
        later.schedule(() -> {
            if (job != 0 && cancelled.contains(job)) return;
            for (Listener l : listeners) l.onEvent(json);
        }, step * steps, TimeUnit.MILLISECONDS);
    }

    private static String ok(Object data) throws JSONException {
        return new JSONObject().put("ok", true).put("data", data).toString();
    }

    private static String fail(String words) {
        return "{\"ok\":false,\"error\":" + JSONObject.quote(words) + "}";
    }
}
