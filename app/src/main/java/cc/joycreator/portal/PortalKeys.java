package cc.joycreator.portal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The key bar, all but its looks: portal/KEYBAR_SPEC.md is the word on it. It knows the mode, what is armed, and what
 * each key does, and hands the computer's events to {@link Out} in order. No Android: tested on the PC.
 */
final class PortalKeys {

    interface Out {
        /** Send these, in this order, on the lane clicks go by too. */
        void carry(List<JSONObject> events);

        /** Something to be seen has changed. */
        void changed();
    }

    /** In the ring's order. */
    enum Page { MEDIA, PC, NAV, APP, KEYS, TASKBAR, FAVORITES }

    enum Do { MOD, KEY, START, FN, ENTRY, WINDOW, FAVORITE, ADD_KEY, ADD_FAVORITE }

    static final int OFF = 0, ONCE = 1, LOCKED = 2;
    static final long DOUBLE_MS = 300, SURE_MS = 2000, SETTLE_MS = 300, REPEAT_AFTER_MS = 400, REPEAT_MS = 70;

    /** One key as it is to be drawn. */
    static final class Key {
        final Do what;
        final String label, sub;
        /** Modifier, engine key name, window or program id. */
        final String arg;
        PortalProfiles.Entry entry;
        int lit;
        boolean repeat;
        /** Of the program in front: not pressed right after another came there. */
        boolean app;
        /** The program whose icon stands on it. */
        String icon = "";

        Key(Do what, String label, String sub, String arg) {
            this.what = what;
            this.label = label;
            this.sub = sub;
            this.arg = arg;
        }
    }

    static final class Row {
        final List<Key> pinned = new ArrayList<>(), keys = new ArrayList<>();
    }

    static final class Window {
        final String id, app, name, title;

        Window(String id, String app, String name, String title) {
            this.id = id;
            this.app = app;
            this.name = name;
            this.title = title;
        }
    }

    private static final List<String> MODS = PortalShortcut.MODS;
    private static final Map<String, String> NAMES = Map.of("win", "Win", "ctrl", "Ctrl", "alt", "Alt", "shift", "Shift");
    /** How a key is written on the bar, by the engine's name for it. */
    private static final Map<String, String> CAPS = new HashMap<>();
    /** Offered while these are held: the engine's key and what it means. */
    private static final Map<String, String> GENERIC = new HashMap<>();
    private static final PortalProfiles.Entry[] PC = {
            PortalProfiles.Entry.of("Tasks", "", "Ctrl+Shift+Esc", "Task Manager", false, false),
            PortalProfiles.Entry.of("Lock", "", "lock", "Lock the PC", false, true),
            PortalProfiles.Entry.of("Move", "", "Win+Shift+Right", "Move window to next monitor", false, false),
            PortalProfiles.Entry.of("Desk", "", "Win+D", "Show desktop", false, false),
            PortalProfiles.Entry.of("Snip", "", "Win+Shift+S", "Snip", false, false),
            PortalProfiles.Entry.of("Files", "", "Win+E", "Files", false, false),
            PortalProfiles.Entry.of("Clips", "", "Win+V", "Clipboard", false, false)};
    private static final PortalProfiles.Entry[] MEDIA = {
            PortalProfiles.Entry.of("Prev", "", "MediaPrev", "Previous track", false, false).player("prev", 0),
            PortalProfiles.Entry.of("Play", "", "MediaPlayPause", "Play or pause", false, false).player("play", 0),
            PortalProfiles.Entry.of("Next", "", "MediaNext", "Next track", false, false).player("next", 0),
            PortalProfiles.Entry.of("Vol −", "", "VolumeDown", "Volume down", true, false).player("quieter", 0),
            PortalProfiles.Entry.of("Vol +", "", "VolumeUp", "Volume up", true, false).player("louder", 0),
            PortalProfiles.Entry.of("Mute", "", "VolumeMute", "Mute", false, false).player("mute", 0)};
    private static final String[] NAV = {"escape", "left", "up", "down", "right", "delete", "home", "end", "pageup",
            "pagedown", "insert", "printscreen"};
    private static final List<String> REPEATS = List.of("left", "up", "down", "right", "delete", "backspace", "pageup",
            "pagedown");

    static {
        String[] caps = {"left", "←", "right", "→", "up", "↑", "down", "↓", "delete", "Del", "backspace", "⌫", "pageup",
                "PgUp", "pagedown", "PgDn", "insert", "Ins", "printscreen", "PrtSc", "escape", "Esc", "tab", "Tab",
                "enter", "Enter", "space", "Space", "home", "Home", "end", "End", "minus", "-", "equals", "=",
                "leftbracket", "[", "rightbracket", "]", "backslash", "\\", "semicolon", ";", "quote", "'", "backquote",
                "`", "comma", ",", "period", ".", "slash", "/", "decimal", "Num ."};
        for (int i = 0; i < caps.length; i += 2) CAPS.put(caps[i], caps[i + 1]);
        for (int i = 0; i <= 9; i++) CAPS.put("numpad" + i, "Num " + i);
        GENERIC.put("ctrl", "tab,left,right,enter,backspace,delete,home,end,c:Copy,v:Paste,x:Cut,z:Undo,a:All,s:Save");
        GENERIC.put("alt", "tab,f4:Close,left:Back,right:Forward,enter:Properties");
        GENERIC.put("shift", "tab,left,up,down,right,home,end,enter");
        GENERIC.put("win", "start,tab,left,up,down,right,d:Desktop,e:Files,v:Clipboard");
        GENERIC.put("ctrl+shift", "escape:Task Manager,tab,left,right,t:Reopen,z:Redo");
        GENERIC.put("win+shift", "left:Move monitor,right:Move monitor,s:Snip");
        GENERIC.put("ctrl+alt", "tab,delete");
    }

    private final Out out;
    private final PortalProfiles profiles;

    private final int[] lit = new int[4];
    /** What the computer has down because of us, and whether a key was pressed with it since. */
    private final boolean[] down = new boolean[4], used = new boolean[4];
    private int lastMod = -1;
    private long lastAt;
    /** A program's own "hold" key locked it: the bar stays with the program. */
    private boolean hold;
    private boolean fn;
    /** The modifier a window or tab switcher hangs on, or -1. */
    private int switching = -1;

    private Page page = Page.KEYS;
    private String drag = "";
    private String sure = "";
    private long sureAt;

    private String frontWindow = "", frontApp = "", frontName = "", frontProfile = "";
    private long settled;
    private List<Window> windows = List.of();
    private List<Window> favorites = List.of();
    private final Map<String, String> picked = new HashMap<>();
    private final Map<String, Boolean> typing = new HashMap<>();

    private String draft = "";
    private boolean parked;

    PortalKeys(PortalProfiles profiles, Out out) {
        this.profiles = profiles;
        this.out = out;
    }

    // ---------------------------------------------------------------- what is told

    /** What is in front of the computer, and its open windows in their order. */
    void front(String window, String app, String name, String profile, List<Window> open, long now) {
        boolean other = !app.equals(frontApp) || !profile.equals(frontProfile);
        boolean first = frontApp.isEmpty() && frontWindow.isEmpty();
        frontWindow = window;
        frontApp = app;
        frontName = name;
        frontProfile = profile;
        windows = new ArrayList<>(open);
        if (other) {
            if (!first) settled = now + SETTLE_MS;
            drag = "";
            sure = "";
            if (hold) {
                List<JSONObject> ev = new ArrayList<>();
                off(ev, true);
                give(ev);
            }
        }
        out.changed();
    }

    /** The computer let go of everything by itself: only the lights go out here. */
    void lost() {
        for (int m = 0; m < 4; m++) {
            lit[m] = OFF;
            down[m] = used[m] = false;
        }
        hold = fn = false;
        switching = -1;
        drag = "";
        out.changed();
    }

    /** Leaving, or the phone goes to sleep. */
    void letGo() {
        List<JSONObject> ev = new ArrayList<>();
        off(ev, true);
        ev.add(event("letgo"));
        give(ev);
        lost();
    }

    // ---------------------------------------------------------------- modes

    Page page() {
        return page;
    }

    /** The mode a swipe leads to: -1 to the left on the ring, 1 to the right. */
    Page near(int way) {
        Page[] ring = Page.values();
        int at = page.ordinal();
        do {
            at = Math.floorMod(at + way, ring.length);
        } while (ring[at] == Page.TASKBAR && windows.size() <= 1);
        return ring[at];
    }

    /** Armed or F-keys: the bar offers what goes with it, and the mode does not change. */
    boolean busy() {
        return fn || armed() && !hold;
    }

    /** The finger went `right`, or left; the mode on that side comes. */
    void swipe(boolean right, boolean reversed) {
        if (!busy()) go(near(right != reversed ? -1 : 1));
    }

    void go(Page to) {
        if (busy()) return;
        page = to;
        sure = "";
        out.changed();
    }

    String app() {
        return !profile().isEmpty() ? profiles.name(profile()) : frontName;
    }

    // ---------------------------------------------------------------- the program in front

    /** The profile in use: the one the owner picked for this program, else the one the computer found. */
    String profile() {
        String mine = picked.get(frontApp);
        String id = mine != null ? mine : frontProfile;
        return profiles.has(id) ? id : "";
    }

    /** Under which name his own keys and choices are kept. */
    String owner() {
        String id = profile();
        return id.isEmpty() ? "app:" + frontApp : id;
    }

    /** "" for the computer's own finding. */
    void pick(String id) {
        if (id.isEmpty()) picked.remove(frontApp);
        else picked.put(frontApp, id);
        drag = "";
        out.changed();
    }

    boolean picked() {
        return picked.containsKey(frontApp);
    }

    boolean direct() {
        Boolean mine = typing.get(owner());
        return mine != null ? mine : profiles.direct(profile());
    }

    void direct(boolean on) {
        typing.put(owner(), on);
        out.changed();
    }

    /** The picks and typing choices, to be kept. */
    String choices() {
        try {
            JSONObject p = new JSONObject(), t = new JSONObject();
            for (Map.Entry<String, String> e : picked.entrySet()) p.put(e.getKey(), e.getValue());
            for (Map.Entry<String, Boolean> e : typing.entrySet()) t.put(e.getKey(), (boolean) e.getValue());
            JSONArray f = new JSONArray();
            for (Window w : favorites) f.put(new JSONObject().put("app", w.app).put("name", w.name));
            return new JSONObject().put("picked", p).put("direct", t).put("favorites", f).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    void choices(String kept) {
        try {
            JSONObject all = new JSONObject(kept);
            JSONObject p = all.optJSONObject("picked"), t = all.optJSONObject("direct");
            for (java.util.Iterator<String> it = p == null ? Collections.emptyIterator() : p.keys(); it.hasNext(); ) {
                String k = it.next();
                picked.put(k, p.optString(k));
            }
            for (java.util.Iterator<String> it = t == null ? Collections.emptyIterator() : t.keys(); it.hasNext(); ) {
                String k = it.next();
                typing.put(k, t.optBoolean(k));
            }
            JSONArray f = all.optJSONArray("favorites");
            List<Window> list = new ArrayList<>();
            for (int i = 0; f != null && i < f.length(); i++) {
                JSONObject w = f.getJSONObject(i);
                list.add(new Window("", w.getString("app"), w.getString("name"), ""));
            }
            favorites = list;
        } catch (JSONException e) {
            favorites = List.of();
        }
    }

    // ---------------------------------------------------------------- favorites

    List<Window> windows() {
        return windows;
    }

    boolean favorite(String app) {
        for (Window w : favorites) if (w.app.equals(app)) return true;
        return false;
    }

    /** Pin this open program; the computer remembers how to start it. */
    void favor(Window w) {
        if (favorite(w.app)) return;
        List<Window> list = new ArrayList<>(favorites);
        list.add(new Window("", w.app, w.name, ""));
        favorites = list;
        give(one(bar("pin", "app", w.app)));
        out.changed();
    }

    void unfavor(String app) {
        List<Window> list = new ArrayList<>();
        for (Window w : favorites) if (!w.app.equals(app)) list.add(w);
        favorites = list;
        out.changed();
    }

    // ---------------------------------------------------------------- what is seen

    boolean armed() {
        for (int l : lit) if (l != OFF) return true;
        return false;
    }

    int lit(String mod) {
        return lit[MODS.indexOf(mod)];
    }

    /** The button at the right: Esc while anything is armed or a draft is parked, else Enter. */
    boolean escape() {
        return armed() || fn || parked && !draft.isEmpty();
    }

    /** The words show in place of the keys. */
    boolean showsDraft() {
        return !draft.isEmpty() && !parked && !busy() && !direct();
    }

    /** The view-turning key now lit, as buttons and modifiers, or null. */
    PortalShortcut dragging() {
        return drag.isEmpty() ? null : PortalShortcut.read(drag);
    }

    /** What the armed modifier does with the mouse in this program, or nothing. */
    String hint() {
        for (int m = 0; m < 4; m++) {
            if (lit[m] == OFF) continue;
            String said = profiles.hint(profile(), MODS.get(m));
            if (!said.isEmpty()) return said;
        }
        return "";
    }

    /** What a long press on it tells: the shortcut it sends. */
    static String shortcut(Key k) {
        if (k.entry == null) return "";
        String send = k.entry.send;
        PortalShortcut s = PortalShortcut.read(send);
        if (s == null) return "";
        switch (s.kind) {
            case TEXT:
                return s.what + (k.entry.enter ? " + Enter" : "");
            case HOLD:
                return send.substring(5);
            case DRAG:
                return send.substring(5) + " drag";
            case OBS:
            case LOCK:
            case MEDIA:
                return k.entry.desc;
            default:
                return send;
        }
    }

    Row row(long now) {
        Row r = new Row();
        if (fn) {
            r.pinned.add(fnKey());
            for (int m = 0; m < 4; m++) if (lit[m] != OFF) r.pinned.add(mod(m));
            for (int i = 1; i <= 12; i++) r.keys.add(new Key(Do.KEY, "F" + i, "", "f" + i));
            return r;
        }
        if (busy()) {
            for (int m = 0; m < 4; m++) r.pinned.add(mod(m));
            r.keys.addAll(suggestions());
            r.keys.add(fnKey());
            return r;
        }
        switch (page) {
            case KEYS:
                for (int m = 0; m < 4; m++) r.keys.add(mod(m));
                r.keys.add(plain("tab"));
                r.keys.add(fnKey());
                for (String k : new String[]{"escape", "left", "up", "down", "right", "delete"}) r.keys.add(plain(k));
                break;
            case NAV:
                for (String k : NAV) r.keys.add(plain(k));
                break;
            case MEDIA:
                for (PortalProfiles.Entry e : MEDIA) r.keys.add(entry(e, now, false));
                break;
            case PC:
                for (PortalProfiles.Entry e : PC) r.keys.add(entry(e, now, false));
                break;
            case APP:
                for (PortalProfiles.Entry e : profiles.keys(profile(), owner())) r.keys.add(entry(e, now, true));
                r.keys.add(new Key(Do.ADD_KEY, "+", "Add", ""));
                break;
            case TASKBAR:
                for (Window w : windows) {
                    boolean twice = false;
                    for (Window o : windows) twice |= o != w && o.app.equals(w.app);
                    Key k = new Key(Do.WINDOW, "", twice && !w.title.isEmpty() ? w.title : w.name, w.id);
                    k.icon = w.app;
                    k.lit = w.id.equals(frontWindow) ? ONCE : OFF;
                    r.keys.add(k);
                }
                break;
            case FAVORITES:
                for (Window w : favorites) {
                    Key k = new Key(Do.FAVORITE, "", w.name, w.app);
                    k.icon = w.app;
                    k.lit = w.app.equals(frontApp) ? ONCE : OFF;
                    r.keys.add(k);
                }
                r.keys.add(new Key(Do.ADD_FAVORITE, "+", "Add", ""));
                break;
        }
        return r;
    }

    private Key mod(int m) {
        Key k = new Key(Do.MOD, NAMES.get(MODS.get(m)), "", MODS.get(m));
        k.lit = lit[m];
        return k;
    }

    private Key fnKey() {
        Key k = new Key(Do.FN, "Fn", "", "");
        k.lit = fn ? ONCE : OFF;
        return k;
    }

    private static String cap(String key) {
        String c = CAPS.get(key);
        return c != null ? c : key.toUpperCase(java.util.Locale.ROOT);
    }

    private static Key plain(String key) {
        Key k = new Key(Do.KEY, cap(key), "", key);
        k.repeat = REPEATS.contains(key);
        return k;
    }

    private Key entry(PortalProfiles.Entry e, long now, boolean app) {
        boolean asks = e.id.equals(sure) && now < sureAt + SURE_MS;
        Key k = new Key(Do.ENTRY, asks ? "Sure?" : e.label, e.sub, "");
        k.entry = e;
        k.repeat = e.repeat;
        k.app = app;
        PortalShortcut s = PortalShortcut.read(e.send);
        if (s != null && s.kind == PortalShortcut.Kind.HOLD) {
            boolean all = true;
            for (String m : s.mods) all &= lit(m) != OFF;
            k.lit = all ? LOCKED : OFF;
        } else if (e.send.equals(drag)) {
            k.lit = ONCE;
        }
        return k;
    }

    /** What goes with the modifiers now lit: first what a phone keyboard does not have, and the program's before the rest. */
    private List<Key> suggestions() {
        List<String> held = new ArrayList<>();
        // In a switcher Shift only turns the way round: Tab and the arrows stay where they are.
        for (int m = 0; m < 4; m++) if (lit[m] != OFF && (switching < 0 || m == switching)) held.add(MODS.get(m));
        List<Key> first = new ArrayList<>(), letters = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (PortalProfiles.Entry e : profiles.keys(profile(), owner())) {
            PortalShortcut s = PortalShortcut.read(e.send);
            if (s == null || s.kind != PortalShortcut.Kind.KEYS || s.chords.size() != 1) continue;
            PortalShortcut.Chord c = s.chords.get(0);
            if (!c.mods.equals(held) || seen.contains(c.key)) continue;
            seen.add(c.key);
            String cap = cap(c.key);
            Key k = new Key(Do.KEY, cap, meaning(e, cap), c.key);
            k.repeat = e.repeat;
            k.app = true;
            (c.key.length() == 1 ? letters : first).add(k);
        }
        String list = GENERIC.getOrDefault(String.join("+", held), "");
        for (String one : list.isEmpty() ? new String[0] : list.split(",")) {
            String[] parts = one.split(":");
            if (seen.contains(parts[0])) continue;
            String sub = parts.length > 1 ? parts[1] : "";
            Key k = parts[0].equals("start") ? new Key(Do.START, "Start", sub, "")
                    : new Key(Do.KEY, cap(parts[0]), sub, parts[0]);
            k.repeat = REPEATS.contains(parts[0]);
            (parts[0].length() == 1 ? letters : first).add(k);
        }
        first.addAll(letters);
        return first;
    }

    /** A few letters on what it does: the whole of it where it is short, else the names on its own key. */
    private static String meaning(PortalProfiles.Entry e, String cap) {
        if (e.desc.length() <= 9) return e.desc;
        String name = e.label.equals(cap) ? "" : e.label;
        return (name + " " + e.sub).trim();
    }

    // ---------------------------------------------------------------- pressing

    /** The key was tapped. What it returns is for the page to do: ADD_KEY or ADD_FAVORITE, else null. */
    Do press(Key k, long now) {
        if (k.app && now < settled) return null;
        if (k.what != Do.ENTRY) sure = "";
        switch (k.what) {
            case MOD:
                tapMod(MODS.indexOf(k.arg), now);
                return null;
            case KEY:
                send(k.arg, false);
                return null;
            case START: {
                List<JSONObject> ev = new ArrayList<>();
                tap(ev, "win");
                off(ev, true);
                give(ev);
                break;
            }
            case FN:
                fn = !fn;
                break;
            case ENTRY:
                run(k.entry, now, false);
                break;
            case WINDOW:
            case FAVORITE: {
                List<JSONObject> ev = new ArrayList<>();
                off(ev, true);
                ev.add(k.what == Do.WINDOW ? bar("switch", "window", k.arg) : bar("launch", "app", k.arg));
                give(ev);
                page = Page.APP;
                break;
            }
            default:
                return k.what;
        }
        out.changed();
        return null;
    }

    /** Held down and repeating: once now, and again at each call. What is armed stays until {@link #repeated}. */
    void repeat(Key k, long now) {
        if (!k.repeat || k.app && now < settled) return;
        if (k.what == Do.KEY) send(k.arg, true);
        else if (k.what == Do.ENTRY) run(k.entry, now, true);
    }

    /** The finger left a repeating key. */
    void repeated() {
        if (switching < 0) spend();
    }

    private void tapMod(int m, long now) {
        boolean quick = lastMod == m && now - lastAt < DOUBLE_MS;
        lastMod = m;
        lastAt = now;
        List<JSONObject> ev = new ArrayList<>();
        if (lit[m] == ONCE && quick) {
            lit[m] = LOCKED;
        } else if (lit[m] != OFF) {
            up(ev, m, switching == m);
            if (switching == m) switching = -1;
        } else {
            lit[m] = ONCE;
            hold = false;
            down(ev, m);
        }
        fn = false;
        if (!armed()) hold = false;
        give(ev);
        out.changed();
    }

    /** Ctrl, Alt and Shift go down at once; Win waits for its key, so Start never opens by accident. */
    private void down(List<JSONObject> ev, int m) {
        used[m] = false;
        if (m == 0 || down[m]) return;
        down[m] = true;
        ev.add(key(MODS.get(m), true));
    }

    /** A lone Alt opens a menu when it comes up: a key nothing listens to goes before it. */
    private void up(List<JSONObject> ev, int m, boolean chosen) {
        lit[m] = OFF;
        if (!down[m]) return;
        if (m == 2 && !used[m] && !chosen) ev.add(bar("mask", null, null));
        down[m] = false;
        ev.add(key(MODS.get(m), false));
    }

    private void off(List<JSONObject> ev, boolean all) {
        for (int m = 3; m >= 0; m--) if (lit[m] == ONCE || all && lit[m] == LOCKED) up(ev, m, switching == m);
        fn = false;
        switching = -1;
        if (!armed()) hold = false;
    }

    /** What was armed for one use has had it. */
    private void spend() {
        List<JSONObject> ev = new ArrayList<>();
        off(ev, false);
        give(ev);
        out.changed();
    }

    /** One key with whatever is lit. */
    private void send(String key, boolean stay) {
        List<JSONObject> ev = new ArrayList<>();
        with(ev, key, null);
        lastMod = -1;
        if (key.equals("tab") && (lit[2] != OFF || lit[1] != OFF)) switching = lit[2] != OFF ? 2 : 1;
        else if (switching < 0 && !stay) off(ev, false);
        give(ev);
        out.changed();
    }

    /** `key`, or the typed `character` where no key name fits, with Win around it when that is lit. */
    private void with(List<JSONObject> ev, String key, String character) {
        if (lit[0] != OFF) ev.add(key("win", true));
        if (key != null) tap(ev, key);
        else ev.add(bar("chars", "s", character));
        if (lit[0] != OFF) ev.add(key("win", false));
        for (int m = 0; m < 4; m++) if (down[m]) used[m] = true;
    }

    private void run(PortalProfiles.Entry e, long now, boolean stay) {
        if (e.confirm && !(e.id.equals(sure) && now < sureAt + SURE_MS)) {
            sure = e.id;
            sureAt = now;
            return;
        }
        sure = "";
        PortalShortcut s = PortalShortcut.read(e.send);
        if (s == null) return;
        List<JSONObject> ev = new ArrayList<>();
        switch (s.kind) {
            case HOLD: {
                boolean all = true;
                for (String m : s.mods) all &= lit(m) != OFF;
                for (String m : s.mods) {
                    int i = MODS.indexOf(m);
                    if (all) {
                        up(ev, i, false);
                    } else {
                        lit[i] = LOCKED;
                        down(ev, i);
                    }
                }
                hold = armed();
                give(ev);
                return;
            }
            case DRAG:
                drag = e.send.equals(drag) ? "" : e.send;
                return;
            case TEXT:
                around(ev, List.of(), () -> {
                    ev.addAll(PortalTyper.words(s.what));
                    if (e.enter) tap(ev, "enter");
                });
                break;
            case OBS:
                ev.add(bar("obs", "ask", s.what));
                break;
            case LOCK:
                off(ev, true);
                ev.add(bar("lock", null, null));
                break;
            case MEDIA:
                ev.add(bar("media", "key", s.what));
                break;
            case KEYS:
                for (PortalShortcut.Chord c : s.chords) around(ev, c.mods, () -> tap(ev, c.key));
                break;
        }
        if (!stay && !hold) off(ev, false);
        give(ev);
    }

    /**
     * Exactly these modifiers while `what` is sent, whatever a "hold" key keeps down: Undo with Smooth held is Undo,
     * not Redo. Then all is as it was.
     */
    private void around(List<JSONObject> ev, List<String> mods, Runnable what) {
        List<Integer> lifted = new ArrayList<>(), pressed = new ArrayList<>();
        for (int m = 3; m >= 0; m--) {
            if (!down[m] || mods.contains(MODS.get(m))) continue;
            if (m == 2 && !used[m]) ev.add(bar("mask", null, null));
            ev.add(key(MODS.get(m), false));
            lifted.add(0, m);
        }
        for (int m = 0; m < 4; m++) {
            if (down[m] || !mods.contains(MODS.get(m))) continue;
            ev.add(key(MODS.get(m), true));
            pressed.add(0, m);
        }
        what.run();
        for (int m = 0; m < 4; m++) if (down[m] && mods.contains(MODS.get(m))) used[m] = true;
        for (int m : pressed) ev.add(key(MODS.get(m), false));
        for (int m : lifted) {
            ev.add(key(MODS.get(m), true));
            used[m] = false;
        }
    }

    /** A shortcut by itself, from a place at the edge of the live screen; what is held by hand counts as at a key. */
    void shortcut(String send) {
        List<JSONObject> ev = new ArrayList<>();
        PortalShortcut s = PortalShortcut.read(send);
        if (s == null) tap(ev, send.toLowerCase(java.util.Locale.ROOT));        // Win alone is no shortcut
        else for (PortalShortcut.Chord c : s.chords) around(ev, c.mods, () -> tap(ev, c.key));
        off(ev, false);
        give(ev);
        out.changed();
    }

    /** Down until it is tapped again, for a place at the edge. */
    void hold(String mod) {
        int m = MODS.indexOf(mod);
        List<JSONObject> ev = new ArrayList<>();
        if (lit[m] != OFF) {
            up(ev, m, false);
        } else {
            lit[m] = LOCKED;
            down(ev, m);
        }
        give(ev);
        out.changed();
    }

    /** The button at the right. */
    void right() {
        if (armed() || fn) {
            List<JSONObject> ev = new ArrayList<>();
            // Ctrl+Esc would open Start, and Ctrl+Tab has nothing to cancel.
            if (switching == 2) tap(ev, "escape");
            off(ev, true);
            give(ev);
            out.changed();
        } else if (parked && !draft.isEmpty()) {
            parked = false;
            out.changed();
        } else {
            enter();
        }
    }

    // ---------------------------------------------------------------- typing

    /** What stands in the box. */
    void draft(String words) {
        if (words.equals(draft)) return;
        boolean typed = words.length() > draft.length();
        draft = words;
        if (typed || words.isEmpty()) parked = false;
        if (typed) fn = false;
        out.changed();
    }

    String draft() {
        return draft;
    }

    /** The keycap beside the words: keys, and the words wait. */
    void park() {
        parked = true;
        page = Page.KEYS;
        out.changed();
    }

    boolean parked() {
        return parked && !draft.isEmpty();
    }

    /** Keys are not to be written in the box but go over: armed, F-keys, or typing goes straight there. */
    boolean takesKeys() {
        return armed() || direct();
    }

    /** Enter on the phone's keyboard or the bar: the words go and Enter after them, or Enter alone. */
    void enter() {
        if (armed()) {
            send("enter", false);
            return;
        }
        List<JSONObject> ev = new ArrayList<>();
        if (!draft.isEmpty()) ev.addAll(PortalTyper.words(draft));
        tap(ev, "enter");
        draft = "";
        parked = false;
        give(ev);
        out.changed();
    }

    void backspace() {
        send("backspace", false);
    }

    /** One typed character while {@link #takesKeys}: a shortcut when armed, whatever its case. */
    void typed(String character) {
        if (character.equals("\n")) {
            enter();
            return;
        }
        List<JSONObject> ev = new ArrayList<>();
        if (!armed()) {
            ev.add(bar("chars", "s", character));
            fn = false;
            give(ev);
            return;
        }
        String key = character.equals(" ") ? "space" : PortalShortcut.key(character);
        with(ev, key, character);
        lastMod = -1;
        if (switching < 0) off(ev, false);
        give(ev);
        out.changed();
    }

    /** Spoken, pasted or glided: always text, and nothing is held meanwhile. */
    void text(String words) {
        List<JSONObject> ev = new ArrayList<>();
        off(ev, true);
        ev.addAll(PortalTyper.words(words));
        give(ev);
        out.changed();
    }

    // ---------------------------------------------------------------- the screen

    /** A click or drag over there has ended. A switcher's choice is made with it. */
    void clicked() {
        if (!armed()) return;
        List<JSONObject> ev = new ArrayList<>();
        off(ev, switching >= 0);
        give(ev);
        out.changed();
    }

    private final List<Integer> dragged = new ArrayList<>();

    /** A finger begins to turn the view. The button to press after this, or null when no such key is lit. */
    String dragStart() {
        PortalShortcut s = dragging();
        if (s == null) return null;
        List<JSONObject> ev = new ArrayList<>();
        dragged.clear();
        for (String mod : s.mods) {
            int m = MODS.indexOf(mod);
            if (down[m]) continue;
            dragged.add(0, m);
            ev.add(key(mod, true));
        }
        give(ev);
        return s.what;
    }

    /** After that button came up again. */
    void dragEnd() {
        List<JSONObject> ev = new ArrayList<>();
        for (int m : dragged) {
            if (m == 2 || m == 0) ev.add(bar("mask", null, null));
            ev.add(key(MODS.get(m), false));
        }
        dragged.clear();
        give(ev);
    }

    // ---------------------------------------------------------------- events

    private void give(List<JSONObject> ev) {
        if (!ev.isEmpty()) out.carry(ev);
    }

    private static List<JSONObject> one(JSONObject e) {
        List<JSONObject> out = new ArrayList<>();
        out.add(e);
        return out;
    }

    private static void tap(List<JSONObject> ev, String key) {
        ev.add(key(key, true));
        ev.add(key(key, false));
    }

    private static JSONObject event(String t) {
        try {
            return new JSONObject().put("t", t);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONObject key(String name, boolean down) {
        try {
            return event("key").put("k", name).put("down", down);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONObject bar(String what, String name, String value) {
        try {
            JSONObject e = event("bar").put("do", what);
            return name == null ? e : e.put(name, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
