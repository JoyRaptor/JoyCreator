package cc.joycreator.fleet;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What this phone remembers about others (REM-fleet): who may use it as a camera, which phones are its cameras, and
 * the takes on both sides. In the app's own private settings; the app is not backed up, so the secrets stay here.
 */
final class FleetStore {

    /** A phone that is one of this phone's cameras. */
    static final class Cam {
        final String id, name, secret;
        /** Where it last answered. */
        String host;
        int port;
        /** Ticked: it films when the record button is pressed. */
        boolean films = true;

        Cam(String id, String name, String secret, String host, int port) {
            this.id = id;
            this.name = name;
            this.secret = secret;
            this.host = host;
            this.port = port;
        }
    }

    /** One phone's part in a take. */
    static final class Angle {
        static final String WAITING = "waiting", HOME = "home", NONE = "none";

        /** The phone's id, or "" for this phone. */
        String phone = "", name = "";
        /** waiting (still to come), home (here, whole), none (that phone has no file of this take). */
        String state = WAITING;
        /** When this angle's first frame was, on this phone's clock (elapsed ms); 0 when not known. */
        long startedAt;
        /** The files, here, in order. */
        final List<String> files = new ArrayList<>();
    }

    /** One press of the record button, over every phone that filmed. */
    static final class Take {
        String id = "";
        long at;
        boolean filming;
        final List<Angle> angles = new ArrayList<>();

        String unusedName(String name) {
            List<String> taken = new ArrayList<>();
            for (Angle a : angles) taken.add(a.name);
            return AngleNames.free(name, taken);
        }

        boolean settled() {
            if (filming) return false;
            for (Angle a : angles) if (Angle.WAITING.equals(a.state)) return false;
            return true;
        }

        int home() {
            int n = 0;
            for (Angle a : angles) if (Angle.HOME.equals(a.state)) n++;
            return n;
        }
    }

    /** A take this phone filmed for another one. */
    static final class Mine {
        String take = "", phone = "";
        long startedAt, wallAt;
        boolean done;
        final List<String> files = new ArrayList<>();
    }

    private static final int KEEP = 40;
    private static FleetStore one;

    private final Context app;
    private final SharedPreferences prefs;

    private FleetStore(Context c) {
        app = c.getApplicationContext();
        prefs = app.getSharedPreferences("joy_fleet", Context.MODE_PRIVATE);
    }

    static synchronized FleetStore of(@NonNull Context c) {
        if (one == null) one = new FleetStore(c);
        return one;
    }

    /** This phone's own random id: says nothing about the phone or its owner. */
    synchronized String myId() {
        String id = prefs.getString("me", null);
        if (!FleetGuard.isId(id)) {
            id = FleetKey.randomId();
            prefs.edit().putString("me", id).apply();
        }
        return id;
    }

    /** The name other phones on this Wi-Fi see: the one the phone's settings show, else its model. */
    String myName() {
        String n = null;
        try {
            n = Settings.Global.getString(app.getContentResolver(), "device_name");
        } catch (Exception ignored) {
            // some phones keep it to themselves
        }
        return FleetGuard.cleanName(n == null || n.trim().isEmpty() ? Build.MODEL : n);
    }

    // ---- who may use this phone as a camera ----

    synchronized List<FleetGuard.Known> bases() {
        List<FleetGuard.Known> out = new ArrayList<>();
        JSONArray a = array("bases");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && FleetGuard.isId(o.optString("id"))) {
                out.add(new FleetGuard.Known(o.optString("id"), o.optString("name"), o.optString("secret")));
            }
        }
        return out;
    }

    synchronized void saveBases(@NonNull List<FleetGuard.Known> all) {
        JSONArray a = new JSONArray();
        for (FleetGuard.Known k : all) a.put(put(put(put(new JSONObject(), "id", k.id), "name", k.name), "secret", k.secret));
        prefs.edit().putString("bases", a.toString()).apply();
    }

    // ---- this phone's cameras ----

    synchronized List<Cam> cams() {
        List<Cam> out = new ArrayList<>();
        JSONArray a = array("cams");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !FleetGuard.isId(o.optString("id"))) continue;
            Cam c = new Cam(o.optString("id"), o.optString("name"), o.optString("secret"), o.optString("host"), o.optInt("port"));
            c.films = o.optBoolean("films", true);
            out.add(c);
        }
        return out;
    }

    synchronized void saveCams(@NonNull List<Cam> all) {
        JSONArray a = new JSONArray();
        for (Cam c : all) {
            JSONObject o = put(put(put(new JSONObject(), "id", c.id), "name", c.name), "secret", c.secret);
            a.put(put(put(put(o, "host", c.host), "port", c.port), "films", c.films));
        }
        prefs.edit().putString("cams", a.toString()).apply();
    }

    boolean iFilm() {
        return prefs.getBoolean("i_film", true);
    }

    void setIFilm(boolean on) {
        prefs.edit().putBoolean("i_film", on).apply();
    }

    // ---- takes, on the phone that asked for them ----

    synchronized List<Take> takes() {
        List<Take> out = new ArrayList<>();
        JSONArray a = array("takes");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Take t = new Take();
            t.id = o.optString("id");
            t.at = o.optLong("at");
            t.filming = o.optBoolean("filming");
            JSONArray g = o.optJSONArray("angles");
            for (int j = 0; g != null && j < g.length(); j++) {
                JSONObject q = g.optJSONObject(j);
                if (q == null) continue;
                Angle n = new Angle();
                n.phone = q.optString("phone");
                n.name = q.optString("name");
                n.state = q.optString("state", Angle.WAITING);
                n.startedAt = q.optLong("started");
                strings(q.optJSONArray("files"), n.files);
                t.angles.add(n);
            }
            out.add(t);
        }
        return out;
    }

    synchronized void saveTakes(@NonNull List<Take> all) {
        JSONArray a = new JSONArray();
        for (Take t : all.subList(Math.max(0, all.size() - KEEP), all.size())) {
            JSONArray g = new JSONArray();
            for (Angle n : t.angles) {
                JSONObject q = put(put(put(new JSONObject(), "phone", n.phone), "name", n.name), "state", n.state);
                g.put(put(put(q, "started", n.startedAt), "files", new JSONArray(n.files)));
            }
            a.put(put(put(put(put(new JSONObject(), "id", t.id), "at", t.at), "filming", t.filming), "angles", g));
        }
        prefs.edit().putString("takes", a.toString()).apply();
    }

    // ---- takes this phone filmed for others ----

    synchronized List<Mine> mine() {
        List<Mine> out = new ArrayList<>();
        JSONArray a = array("mine");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Mine m = new Mine();
            m.take = o.optString("take");
            m.phone = o.optString("phone");
            m.startedAt = o.optLong("started");
            m.wallAt = o.optLong("wall");
            m.done = o.optBoolean("done");
            strings(o.optJSONArray("files"), m.files);
            out.add(m);
        }
        return out;
    }

    synchronized void saveMine(@NonNull List<Mine> all) {
        JSONArray a = new JSONArray();
        for (Mine m : all.subList(Math.max(0, all.size() - KEEP), all.size())) {
            JSONObject o = put(put(put(new JSONObject(), "take", m.take), "phone", m.phone), "started", m.startedAt);
            a.put(put(put(put(o, "wall", m.wallAt), "done", m.done), "files", new JSONArray(m.files)));
        }
        prefs.edit().putString("mine", a.toString()).apply();
    }

    // ---- small helpers ----

    private JSONArray array(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (JSONException e) {
            FLog.w("FleetStore", key + " could not be read");
            return new JSONArray();
        }
    }

    private static void strings(@Nullable JSONArray from, List<String> to) {
        for (int i = 0; from != null && i < from.length(); i++) to.add(from.optString(i));
    }

    static JSONObject put(JSONObject o, String key, Object value) {
        try {
            return o.put(key, value);
        } catch (JSONException e) {
            return o;
        }
    }
}
