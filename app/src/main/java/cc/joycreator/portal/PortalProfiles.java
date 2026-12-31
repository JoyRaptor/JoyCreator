package cc.joycreator.portal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shortcuts of each program: keybar-profiles.json as it is, and over it what the owner added, changed or hid.
 * His part is kept apart, so a newer file never touches it. No Android: tested on the PC.
 */
final class PortalProfiles {

    /** One shortcut. */
    static final class Entry {
        final String label, sub, send, desc;
        final boolean repeat, confirm, enter;
        /** Added by the owner. */
        final boolean own;
        /** What it is known by in the owner's part. */
        final String id;
        /** What it does in a player, or "": then a sign of {@link PortalPlayerSign} stands on it instead of its name. */
        String act = "";
        /** How many seconds it jumps; 0: not known. */
        int jump;

        Entry(String label, String sub, String send, String desc, boolean repeat, boolean confirm, boolean enter,
              boolean own, String id) {
            this.label = label;
            this.sub = sub;
            this.send = send;
            this.desc = desc;
            this.repeat = repeat;
            this.confirm = confirm;
            this.enter = enter;
            this.own = own;
            this.id = id;
        }

        static Entry of(String label, String sub, String send, String desc, boolean repeat, boolean confirm) {
            return new Entry(label, sub, send, desc, repeat, confirm, false, false, send + "|" + desc);
        }

        Entry player(String act, int jump) {
            this.act = act;
            this.jump = jump;
            return this;
        }
    }

    private static final class Profile {
        String name, parent;
        boolean direct;
        final List<Entry> keys = new ArrayList<>();
        final Map<String, String> hints = new LinkedHashMap<>();
    }

    /** What stands there for a program without a profile. */
    static final List<Entry> COMMON = List.of(Entry.of("Copy", "", "Ctrl+C", "Copy", false, false),
            Entry.of("Paste", "", "Ctrl+V", "Paste", false, false),
            Entry.of("Undo", "", "Ctrl+Z", "Undo", true, false),
            Entry.of("Cut", "", "Ctrl+X", "Cut", false, false),
            Entry.of("Select", "All", "Ctrl+A", "Select all", false, false),
            Entry.of("Save", "", "Ctrl+S", "Save", false, false),
            Entry.of("Find", "", "Ctrl+F", "Find", false, false));

    private final Map<String, Profile> profiles = new LinkedHashMap<>();
    private JSONObject own;

    /** `file`: keybar-profiles.json. `own`: what {@link #own()} gave, or nothing. A key that cannot be sent is left out. */
    PortalProfiles(String file, String own) throws JSONException {
        JSONArray list = new JSONArray(file);
        for (int i = 0; i < list.length(); i++) {
            JSONObject from = list.getJSONObject(i);
            Profile p = new Profile();
            p.name = from.getString("name");
            p.direct = "direct".equals(from.optString("typing"));
            p.parent = from.optString("extends");
            JSONArray keys = from.getJSONArray("keys");
            for (int k = 0; k < keys.length(); k++) {
                Entry e = entry(keys.getJSONObject(k), false);
                if (e != null) p.keys.add(e);
            }
            JSONObject hints = from.optJSONObject("hints");
            if (hints != null) {
                for (java.util.Iterator<String> it = hints.keys(); it.hasNext(); ) {
                    String mod = it.next();
                    p.hints.put(mod.toLowerCase(java.util.Locale.ROOT), hints.getString(mod));
                }
            }
            profiles.put(from.getString("id"), p);
        }
        JSONObject mine;
        try {
            mine = own == null || own.isEmpty() ? new JSONObject() : new JSONObject(own);
        } catch (JSONException e) {
            mine = new JSONObject();
        }
        this.own = mine;
    }

    private static Entry entry(JSONObject k, boolean own) {
        String send = k.optString("send"), desc = k.optString("desc"), label = k.optString("label");
        if (PortalShortcut.read(send) == null || label.isEmpty()) return null;
        return new Entry(label, k.optString("sub"), send, desc, k.optBoolean("repeat"), k.optBoolean("confirm"),
                k.optBoolean("enter"), own, own ? k.optString("id") : send + "|" + desc).player(k.optString("act"), k.optInt("jump"));
    }

    boolean has(String id) {
        return profiles.containsKey(id);
    }

    /** Id and name of each, in the file's order. */
    Map<String, String> names() {
        Map<String, String> out = new LinkedHashMap<>();
        profiles.forEach((id, p) -> out.put(id, p.name));
        return out;
    }

    String name(String id) {
        Profile p = profiles.get(id);
        return p == null ? "" : p.name;
    }

    boolean direct(String id) {
        Profile p = profiles.get(id);
        return p != null && p.direct;
    }

    /** What a held modifier does there with the mouse, or nothing. */
    String hint(String id, String mod) {
        Profile p = profiles.get(id);
        return p == null ? "" : p.hints.getOrDefault(mod, "");
    }

    /**
     * The keys to show: the owner's first, then the file's own, then its parent's, without the hidden ones.
     * `owner` names whose keys they are: the profile's id, or the program's own where there is no profile.
     */
    List<Entry> keys(String id, String owner) {
        List<Entry> out = new ArrayList<>();
        JSONObject mine = own.optJSONObject(owner);
        JSONArray added = mine == null ? null : mine.optJSONArray("add");
        for (int i = 0; added != null && i < added.length(); i++) {
            Entry e = added.optJSONObject(i) == null ? null : entry(added.optJSONObject(i), true);
            if (e != null) out.add(e);
        }
        for (Entry e : defaults(id)) {
            if (hidden(owner, e.id)) continue;
            JSONObject edit = mine == null || mine.optJSONObject("edit") == null ? null
                    : mine.optJSONObject("edit").optJSONObject(e.id);
            if (edit != null) {
                String send = edit.optString("send", e.send);
                boolean same = send.equals(e.send);
                if (PortalShortcut.read(send) != null) {
                    String label = edit.optString("label", e.label);
                    boolean named = !label.equals(e.label);       // his own name is to be read
                    e = new Entry(label, label.equals(e.label) ? e.sub : "", send, same ? e.desc : label, e.repeat,
                            e.confirm, e.enter, false, e.id).player(named ? "" : e.act, e.jump);
                }
            }
            out.add(e);
        }
        return out;
    }

    private List<Entry> defaults(String id) {
        if (!profiles.containsKey(id)) return COMMON;
        List<Entry> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (String at = id; profiles.containsKey(at) && !seen.contains(at); at = profiles.get(at).parent) {
            seen.add(at);
            out.addAll(profiles.get(at).keys);
        }
        return out;
    }

    private boolean hidden(String owner, String entry) {
        JSONObject mine = own.optJSONObject(owner);
        JSONArray list = mine == null ? null : mine.optJSONArray("hide");
        for (int i = 0; list != null && i < list.length(); i++) if (entry.equals(list.optString(i))) return true;
        return false;
    }

    // ---------------------------------------------------------------- the owner's part

    /** To be kept, and given back next time. */
    String own() {
        return own.toString();
    }

    private JSONObject part(String owner) throws JSONException {
        JSONObject mine = own.optJSONObject(owner);
        if (mine == null) own.put(owner, mine = new JSONObject());
        return mine;
    }

    /** False when that cannot be sent or has no name. */
    boolean add(String owner, String label, String send) {
        if (label.trim().isEmpty() || PortalShortcut.read(send) == null) return false;
        try {
            JSONObject mine = part(owner);
            JSONArray list = mine.optJSONArray("add");
            if (list == null) mine.put("add", list = new JSONArray());
            int next = mine.optInt("next") + 1;
            mine.put("next", next);
            list.put(new JSONObject().put("id", "own" + next).put("label", label.trim()).put("send", send)
                    .put("desc", label.trim()));
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    /** Another name or shortcut for this key. */
    boolean edit(String owner, Entry e, String label, String send) {
        if (label.trim().isEmpty() || PortalShortcut.read(send) == null) return false;
        try {
            JSONObject mine = part(owner);
            if (e.own) {
                JSONArray list = mine.optJSONArray("add");
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject k = list.getJSONObject(i);
                    if (e.id.equals(k.optString("id"))) {
                        k.put("label", label.trim()).put("send", send).put("desc", label.trim());
                    }
                }
            } else {
                JSONObject edits = mine.optJSONObject("edit");
                if (edits == null) mine.put("edit", edits = new JSONObject());
                edits.put(e.id, new JSONObject().put("label", label.trim()).put("send", send));
            }
            return true;
        } catch (JSONException x) {
            return false;
        }
    }

    /** An own key goes; one of the file's is only not shown. */
    void hide(String owner, Entry e) {
        try {
            JSONObject mine = part(owner);
            if (!e.own) {
                JSONArray list = mine.optJSONArray("hide");
                if (list == null) mine.put("hide", list = new JSONArray());
                if (!hidden(owner, e.id)) list.put(e.id);
                return;
            }
            JSONArray list = mine.optJSONArray("add"), left = new JSONArray();
            for (int i = 0; list != null && i < list.length(); i++) {
                if (!e.id.equals(list.getJSONObject(i).optString("id"))) left.put(list.getJSONObject(i));
            }
            mine.put("add", left);
        } catch (JSONException x) {
            throw new IllegalStateException(x);
        }
    }

    boolean changed(String owner) {
        JSONObject mine = own.optJSONObject(owner);
        return mine != null && (mine.has("hide") || mine.has("edit"));
    }

    /** The file's keys as they came. Own keys stay. */
    void restore(String owner) {
        JSONObject mine = own.optJSONObject(owner);
        if (mine == null) return;
        mine.remove("hide");
        mine.remove("edit");
    }
}
