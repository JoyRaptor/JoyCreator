package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeRecorder;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneClock;
import cc.joycreator.avatar.scene.SceneDraw;
import cc.joycreator.avatar.scene.SceneFile;
import cc.joycreator.avatar.scene.SceneGeometry;
import cc.joycreator.avatar.solve.Signals;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A scene in hand (the pilot's one room with the scene in hand): its picture on the stage, and its own cards for the first three stages.
 * With a scene open the room shows this instead of the single character: {@link SceneStage} draws the set, the things that stand in
 * it and every character; a finger takes a thing and, in Arrange, moves it (up the floor sends it back, smaller, behind what stands in
 * front); the panel is the scene's Set up, Arrange and Motion cards. The empty scene (no scene open) is the room as it always was.
 *
 * <p>Scenes are kept in the Joy Creator folder as {@code <Name>.scene.json} and saved a moment after every change.</p>
 */
public final class SceneRoom {

    /** What the scene needs of the room. */
    public interface Host {
        Context ctx();

        void toast(String text);

        /** The scene came or went: the room shows its own views or the scene's. */
        void sceneShown(boolean shown);

        /** The four stage tabs should show this one chosen. */
        void stageChosen(int idx);

        /** A scene was written to the folder (the list of scenes may have changed). */
        void saved();

        /** The one in hand is about to be let go (another is taken, the scene closes, it comes back from being worked on alone): a pass in progress ends now and is kept on it. */
        default void handLeaving() {
        }

        /** One of your own characters was found in the folder, by its uid (on the folder thread). */
        default void found(String uid, String path, String name) {
        }

        /** The scene called {@code name} could not be saved; it is tried again while the room is open. */
        default void notSaved(String name) {
        }

        /** A character is taken in hand: the room's own performer (stage, inputs, panel) works on it, with this take. */
        void handChanged(CharacterDoc doc, Take take);

        /** The room's own recorder (the one the Record and Play buttons run), for the one in hand. */
        TakeRecorder handRecorder();

        /** The scene's own undo history changed (the room's Undo and Redo buttons follow it). */
        void historyChanged();

        /** What is taken on the stage changed (or was put down): the path tabs follow it. */
        void selectionChanged();

        /** Ask for pictures from a file (the system picker); the answer comes to {@link SceneRoom#picturesChosen}. */
        void pickPictures(String kind);

        /** The walker of the character in hand (the room's own performer), or null when none is. The finger walks it across the stage. */
        cc.joycreator.avatar.perform.Walker walker();

        /** The character on the room's stage, who walks into a new scene made from the empty scene (the pilot's scene.create); or null. */
        default CharacterDoc walkIn() {
            return null;
        }

        /** The panel's head (the scene's Scenes tile stands in its body-map place, the stage's line under the four-way row), or null. */
        default MapHeader panelHead() {
            return null;
        }

        /**
         * AVA-e, the pilot's scene.diveIn: one character of the scene is worked on alone, exactly as when it is opened by itself, on
         * stage {@code idx} (Set up, Arrange or Motion). {@code path} is its own file in the folder, or null (a built-in one: a change
         * makes it yours, saved as a new file, as the pilot).
         */
        default void divedIn(CharacterDoc doc, String path, int idx) {
        }

        /** The way back from a dive: the character as it is now (its changes saved), and whether anything was changed on it. */
        default Back diveOut() {
            return null;
        }
    }

    /** What the room hands back when a dive ends: the character as it is now, and whether it was changed while worked on alone. */
    public static final class Back {
        public final CharacterDoc doc;
        public final boolean changed;

        public Back(CharacterDoc doc, boolean changed) {
            this.doc = doc;
            this.changed = changed;
        }
    }

    private final Host host;
    private final Context c;
    private final float dp;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SceneStage gl;
    private final Touch touch;
    private final FrameLayout view;
    private final ScrollView cardScroll;
    private final LinearLayout card;
    private Scene scene;
    private cc.joycreator.avatar.scene.SceneKeep keep;                 // where this scene is kept (its path is the folder thread's: X6 S12, S13)
    private final java.util.Set<String> carriedOnly = new java.util.HashSet<>();   // cast ids showing the carried copy that the shelf has not been asked about yet
    private SceneClock clock;
    private int stage = 3;
    private String sel;
    private final Map<String, CharacterDoc> docs = new HashMap<>();
    private final Map<String, double[]> boxes = new HashMap<>();       // each thing's box on the stage {x0, y0, x1, y1}, for picking
    private final Map<String, Bitmap> pictures = new HashMap<>();
    private final Runnable saveLater = this::saveNow;
    private double t;
    private double frameDt;                                            // this frame's step, for the others' own engines
    private Double leadX;                                              // where the one in hand stands across the stage (last frame), for the others to watch
    private double f = 0.2, cx, cy;                                    // glass pixels per stage unit and the stage's centre on the glass
    private float[] areaRect;                                          // px: the room the picture has, for a frame that is off
    private float[] frameRect;                                         // px, or null when the frame is off
    private boolean dirtyCard;
    private SceneClock.Cam cam = new SceneClock.Cam();
    private final Map<String, JSONObject> voices = new HashMap<>();         // the voice each take carries ({rate, n, wav}), by cast item id
    private final Map<String, Take> takes = new HashMap<>();             // each character's take in this scene, by cast item id
    private final Map<String, String> pictureData = new LinkedHashMap<>();      // the pictures you added, as the scene file keeps them
    private final Map<String, JSONObject> carriedRaw = new LinkedHashMap<>();   // the characters the file carried, as they were read
    private String hand;                                                 // the cast item the room's performer is working on
    private String dive;                                                 // AVA-e: the cast item worked on alone (Set up, Arrange or Motion), or null
    private int diveAsk;                                                 // (a dive asked for; a later ask or a scene change drops an earlier one)
    private int handChanges;                                             // how many times the performer was handed a character (for tests)
    private final java.util.Set<String> loading = new java.util.HashSet<>();   // cast items whose files are being read right now
    private final SceneTabs tabs;                                        // the tabs of those waiting out of sight (the finger walks them in)
    private final Map<String, Bitmap> thumbs = new HashMap<>();          // a small picture of each waiting character, for its tab
    private final java.util.Set<String> thumbing = new java.util.HashSet<>();
    private final Map<String, Double> standX = new HashMap<>();          // where each cast member stands across the stage as drawn (its place and its walk)
    private final Map<String, Character> tabSide = new HashMap<>();     // which side each waiting character's tab is on
    private boolean bodyOn;                                              // a finger (on the body or on a tab) is walking the one in hand
    private int bodyPid = -1;                                            // the finger that has the body (-1: a tab's finger, or none)
    private float bodyX;                                                 // that finger across the glass, px
    private double bodyHave;                                             // how far the edge of the glass has pushed it
    private boolean bodyTab;                                             // that finger came down on a tab: it starts at the edge and must leave it first
    private cc.joycreator.avatar.solve.Signals handSig;
    private final ScenePlayers players = new ScenePlayers(new ScenePlayers.Env() {
        @Override
        public Scene scene() {
            return scene;
        }

        @Override
        public Map<String, CharacterDoc> docs() {
            return docs;
        }

        @Override
        public Map<String, Take> takes() {
            return takes;
        }

        @Override
        public Map<String, JSONObject> voices() {
            return voices;
        }

        @Override
        public String hand() {
            return hand;
        }

        @Override
        public TakeRecorder handRecorder() {
            return host.handRecorder();
        }

        @Override
        public double[] boxOf(String id) {
            return boxes.get(id);
        }
    });

    public SceneRoom(Host host, SceneStage gl) {
        this.host = host;
        this.c = host.ctx();
        this.dp = c.getResources().getDisplayMetrics().density;
        this.gl = gl;
        view = new FrameLayout(c);
        touch = new Touch(c);
        view.addView(gl, new FrameLayout.LayoutParams(-1, -1));
        view.addView(touch, new FrameLayout.LayoutParams(-1, -1));
        tabs = new SceneTabs(c, tabOwner());
        view.addView(tabs, new FrameLayout.LayoutParams(-1, -1));
        view.setVisibility(View.GONE);
        cardScroll = new ScrollView(c);
        card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(12), px(8), px(12), px(14));
        cardScroll.addView(card);
        cardScroll.setVisibility(View.GONE);
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    public View stageView() {
        return view;
    }

    public View cardView() {
        return cardScroll;
    }

    /** The scene's own views are up: a scene is in use and no character of it is being worked on alone (AVA-e). */
    public boolean isOpen() {
        return scene != null && dive == null;
    }

    /** A scene is in use, its own views up or one of its characters worked on alone. */
    public boolean inUse() {
        return scene != null;
    }

    /** The cast item worked on alone (AVA-e), or null. */
    public String dive() {
        return dive;
    }

    /** The scene has this cast member's file in (it can be shown, and worked on alone). */
    boolean hasDoc(String id) {
        return id != null && docs.containsKey(id);
    }

    public Scene scene() {
        return scene;
    }

    public SceneClock clock() {
        return clock;
    }

    public int stage() {
        return stage;
    }

    public boolean alive() {
        return stage >= 2;
    }

    // ── opening, making, leaving ──
    private static final Map<String, JSONObject> NONE = java.util.Collections.emptyMap();

    /** A new scene on a set ({@code setKey}: meadow, room, night, studio, or "plain"), with a name, kept in the folder at once. */
    public void create(String setKey, String name) {
        host.handLeaving();                                         // (a pass in progress is the character's before a copy of it walks in)
        Scene s = Scene.blank(Long.toString(System.currentTimeMillis(), 36), name, setKey);
        Map<String, CharacterDoc> carried = new HashMap<>();
        CharacterDoc on = scene == null ? host.walkIn() : null;     // from the empty scene the character you are on walks in with you
        CharacterDoc ch = on == null ? null : cc.joycreator.avatar.file.CharacterOpen.read(on.json.toString());   // its own copy, as a scene opened from the folder
        JSONObject it = ch == null ? null : walkIn(s, ch);
        if (it != null) carried.put(it.optString("id"), ch);         // as it is this minute: the scene carries it (and finds the kept one by uid)
        show(s, null, carried, new HashMap<>(), new HashMap<>(), NONE, new HashMap<>(), new HashMap<>());
        if (it != null) {
            sel = it.optString("id");                               // show() forgets the selection: take the one who walked in in hand
            pushCast();
        }
        final cc.joycreator.avatar.scene.SceneKeep k = keep;
        main.postDelayed(() -> {
            if (k == keep) keepPicture(k.path());                   // (its save can be done before the scene is drawn for the first time)
        }, 2000);
    }

    /**
     * The pilot's scene.create: a character with at least one drawing stands in the middle of the new scene's floor, by its uid
     * (or as the built-in it is). Put straight into the new document, not as an undo step: the scene is born with it. Null when it
     * has nothing to show.
     */
    static JSONObject walkIn(Scene s, CharacterDoc ch) {
        final boolean[] art = {false};
        ch.walk((n, depth, p) -> {
            if ("art".equals(n.type)) art[0] = true;
        });
        if (!art[0]) return null;
        try {
            String uid = ch.json.optString("uid", "");
            JSONObject it = new JSONObject().put("id", s.newId("k")).put("kind", "cast").put("name", ch.name.isEmpty() ? "Character" : ch.name)
                    .put("x", Math.round(SceneGeometry.W * 0.5)).put("y", Math.round(SceneGeometry.H * 0.9)).put("s", 1);
            if (!uid.isEmpty()) it.put("uid", uid);
            else it.put("stock", ch.json.optString("demo", "topps"));
            s.doc.getJSONArray("items").put(it);
            return it;
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /** Opens one scene of the folder by its path (read off the main thread). */
    public void open(String p) {
        open(p, null);
    }

    /** As above; {@code after} (if any) runs once the scene is on the stage, or could not be opened. */
    public void open(String asked, final Runnable after) {
        flush();                                                    // (the same scene again: read as it is now)
        payOwed();
        JoyFolderHome.io().execute(() -> {
            final String p = cc.joycreator.avatar.file.RenamedFiles.now(c, asked);
            SceneFile.Parsed r = SceneStore.read(c, p);
            main.post(() -> {
                if (r == null || !r.ok()) {
                    host.toast(c.getString(r != null && r.why == cc.joycreator.avatar.file.CharacterFile.Why.NEWER ? com.fadcam.R.string.avatar_sc_newer
                            : r != null && r.why == cc.joycreator.avatar.file.CharacterFile.Why.CUT ? com.fadcam.R.string.avatar_sc_cut_off
                            : com.fadcam.R.string.avatar_sc_not_opened));
                    if (after != null) after.run();
                    return;
                }
                Map<String, CharacterDoc> carried = new HashMap<>();
                for (Map.Entry<String, JSONObject> e : r.characters.entrySet()) {
                    CharacterDoc d = cc.joycreator.avatar.file.CharacterOpen.read(e.getValue().toString());
                    if (d != null) carried.put(e.getKey(), d);
                }
                Map<String, Bitmap> pics = new HashMap<>();
                for (Map.Entry<String, String> e : r.pictures.entrySet()) {
                    Bitmap b = decodeData(e.getValue());
                    if (b != null) pics.put(e.getKey(), b);         // (one this phone cannot draw stays in the file all the same)
                }
                show(r.scene, p, carried, r.takes, r.voices, r.characters, r.pictures, pics);
                if (after != null) after.run();
            });
        });
    }

    /** {@code raw}, {@code data}: the characters and pictures as the scene's file holds them; {@code pics}: the pictures to draw. The last scene's go once it is kept. */
    private void show(Scene s, String p, Map<String, CharacterDoc> carried, Map<String, Take> tk, Map<String, JSONObject> vo,
                      Map<String, JSONObject> raw, Map<String, String> data, Map<String, Bitmap> pics) {
        host.handLeaving();
        close(false);
        carriedRaw.clear();
        carriedRaw.putAll(raw);
        pictureData.clear();
        pictureData.putAll(data);
        pictures.keySet().removeIf(k -> !k.startsWith("set:"));
        pictures.putAll(pics);
        takes.clear();
        loading.clear();
        voices.clear();
        voices.putAll(vo);
        takes.putAll(tk);
        hand = null;
        scene = s;
        keep = new cc.joycreator.avatar.scene.SceneKeep(p, p == null ? null : s.name());
        carriedOnly.clear();
        carriedOnly.addAll(carried.keySet());
        clock = new SceneClock(s);
        sel = null;
        boxes.clear();
        docs.clear();
        docs.putAll(carried);
        for (org.json.JSONObject it : s.items().length() > 0 ? items() : new ArrayList<org.json.JSONObject>()) {
            if (it.has("made")) {
                String img = "set:" + it.optString("made");
                try {
                    it.put("img", img);
                } catch (org.json.JSONException ignored) {
                }
                if (!pictures.containsKey(img)) pictures.put(img, SetPaint.paint(it.optString("made")));
            }
        }
        gl.addPictures(pictures);
        if (p == null) saveNow();                                   // a new scene has its file before the shelf is searched for its characters (that can take seconds)
        loadCast();
        view.setVisibility(View.VISIBLE);
        cardScroll.setVisibility(View.VISIBLE);
        host.sceneShown(true);
        stage = 3;
        host.stageChosen(stage);
        rebuild();
    }

    private List<JSONObject> items() {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < scene.items().length(); i++) l.add(scene.items().optJSONObject(i));
        return l;
    }

    /** Leave the scene (it is kept) and be back on the empty scene. */
    public void close(boolean tell) {
        if (scene == null) return;
        host.handLeaving();
        diveAsk++;
        if (dive != null) undive();                                    // the character worked on alone goes back into the scene first, kept with it
        endBody();
        main.removeCallbacks(saveLater);
        saveNow();
        players.releaseVoices();
        scene = null;
        keep = null;
        view.setVisibility(View.GONE);
        cardScroll.setVisibility(View.GONE);
        if (tell) host.sceneShown(false);
    }

    // ── the cast: each character's file, found by its uid or as a built-in one ──
    private void loadCast() {
        final Scene s = scene;
        final java.util.Set<String> ask = new java.util.HashSet<>(carriedOnly);     // carried copies of your own characters: is the shelf's newer? (S3)
        final Map<String, Long> have = new HashMap<>();                              // what is shown already, and when that copy was last saved
        for (Map.Entry<String, CharacterDoc> e : docs.entrySet()) have.put(e.getKey(), e.getValue().json.optLong("edited", 0));
        carriedOnly.clear();
        // A file already on its way is not fetched again: a second load that started before the first came back used to fetch the same
        // character a second time, swap its picture under the performer and take the hand back, which ended a pass that was recording.
        final java.util.Set<String> skip = new java.util.HashSet<>(), mineIds = new java.util.HashSet<>();
        for (JSONObject it : s.cast()) {
            String id = it.optString("id");
            if (loading.contains(id)) skip.add(id);
            else if (loading.add(id)) mineIds.add(id);
        }
        final long asked = android.os.SystemClock.uptimeMillis();
        JoyFolderHome.io().execute(() -> {
            final long began = android.os.SystemClock.uptimeMillis();
            List<CharacterStore.Entry> mine = null;
            Map<String, CharacterDoc> got = new HashMap<>();
            for (JSONObject it : s.cast()) {
                String id = it.optString("id");
                if (skip.contains(id)) continue;                           // an earlier load has it in hand
                boolean carried = have.containsKey(id);
                if (carried && !(ask.contains(id) && it.has("uid"))) continue;
                CharacterDoc d = null;
                try {
                    String stock = it.optString("stock", "");
                    cc.joycreator.avatar.file.StarterSet.Entry built = CharacterAssets.set(c).character(stock);
                    if (!carried && built != null) d = CharacterAssets.load(c, built.asset);
                    else if (it.has("uid")) {
                        if (mine == null) mine = CharacterStore.list(c);
                        for (CharacterStore.Entry e : mine) {
                            if (CharacterStore.isAnother(e, it.optString("uid"))) continue;
                            CharacterDoc x = CharacterStore.read(c, e.path);
                            if (x != null && it.optString("uid").equals(x.json.optString("uid"))) {
                                host.found(it.optString("uid"), e.path, x.name);           // a change made to it here is saved there
                                if (cc.joycreator.avatar.scene.SceneCast.pick(carried, carried ? have.get(id) : 0, true, x.json.optLong("edited", 0)) == cc.joycreator.avatar.scene.SceneCast.Pick.SHELF) d = x;
                                break;
                            }
                        }
                    }
                } catch (java.io.IOException | org.json.JSONException ignored) {
                }
                if (d != null) got.put(id, d);
            }
            android.util.Log.i("SceneHand", "cast loaded " + got.keySet() + ": waited " + (began - asked) + " ms for the worker, loaded in " + (android.os.SystemClock.uptimeMillis() - began) + " ms");
            main.post(() -> {
                if (scene != s) {
                    android.util.Log.i("SceneHand", "cast loaded for a scene that is gone: dropped");
                    return;
                }
                loading.removeAll(mineIds);
                docs.putAll(got);
                // Whoever asked for a picture before its file was in (the strip's card, a row in "In this scene") hears now.
                for (String id : got.keySet()) if (picWaiters.containsKey(id)) castPic(id, null);
                if (hand != null && got.containsKey(hand)) {          // the one in hand changed to the shelf's newer copy: the performer takes that one
                    String h = hand;
                    host.handLeaving();
                    hand = null;
                    setHand(h);
                }
                pushCast();
            });
        });
    }

    private void pushCast() {
        Map<String, JSONObject> m = new LinkedHashMap<>();
        for (Map.Entry<String, CharacterDoc> e : docs.entrySet()) m.put(e.getKey(), e.getValue().json);
        gl.setCast(m);
        if (scene != null && sel != null && docs.containsKey(sel) && scene.item(sel) != null && "cast".equals(scene.item(sel).optString("kind"))) setHand(sel);   // the one just brought in
        else if (hand == null && scene != null) for (JSONObject it : scene.cast()) if (docs.containsKey(it.optString("id"))) {
            setHand(it.optString("id"));
            break;
        }
        dirtyCard = true;
    }

    // ── keeping it ──
    private boolean waiting;                                          // a change waits for its save
    private boolean away;                                             // the room is behind another screen, or going

    private void scheduleSave(long ms) {
        waiting = true;
        main.removeCallbacks(saveLater);
        main.postDelayed(saveLater, ms == 0 ? 400 : ms);
    }

    private void saveNow() {
        saveThen(null);
    }

    /** Keep the scene now; {@code after} (if any) is given the file's path on the folder thread. */
    private void saveThen(final java.util.function.Consumer<String> after) {
        final Scene s = scene;
        waiting = false;
        if (s == null) return;
        final cc.joycreator.avatar.scene.SceneKeep k = keep;
        final Map<String, JSONObject> read = new LinkedHashMap<>();
        for (Map.Entry<String, CharacterDoc> e : docs.entrySet()) read.put(e.getKey(), e.getValue().json);
        final Map<String, JSONObject> chars = SceneFile.mergeCharacters(read, carriedRaw);
        final Map<String, Take> tk = new HashMap<>(takes);
        final Map<String, JSONObject> vo = new HashMap<>(voices);
        final Map<String, String> pd = new LinkedHashMap<>(pictureData);
        final String name = s.name();
        final Context app = c.getApplicationContext();                               // (a save still owed outlives the room)
        write(new Owed(k, name, () -> k.save(name, (at, renamed) -> SceneStore.save(app, s, tk, vo, chars, pd, at, renamed))), after);      // over the file this scene has by now, even if it was made after this save was asked for
    }

    /** One scene as it was when its save was asked for. */
    private static final class Owed {
        final cc.joycreator.avatar.scene.SceneKeep keep;
        final String name;
        final java.util.function.Supplier<String> save;

        Owed(cc.joycreator.avatar.scene.SceneKeep keep, String name, java.util.function.Supplier<String> save) {
            this.keep = keep;
            this.name = name;
            this.save = save;
        }
    }

    private static final Map<cc.joycreator.avatar.scene.SceneKeep, Owed> OWED = new LinkedHashMap<>();   // scenes the folder could not take yet (the main thread's), tried again until it does
    private static boolean toldNotSaved;                              // once per outage: a save that works ends it
    private static final long AGAIN_MS = 10_000;
    private final Runnable again = this::payOwed;

    private void write(final Owed o, final java.util.function.Consumer<String> after) {
        JoyFolderHome.io().execute(() -> {
            final String was = o.keep.path(), np = o.save.get();
            final boolean listed = np != null && !np.equals(was);                   // a new file, or an old one under its new name
            if (listed && was != null) SceneThumbs.moved(c, was, np);
            main.post(() -> {
                if (listed) host.saved();
                if (np != null) {
                    OWED.remove(o.keep);
                    toldNotSaved = false;
                    keepPicture(np);
                    return;
                }
                OWED.put(o.keep, o);
                main.removeCallbacks(again);
                if (!away) main.postDelayed(again, AGAIN_MS);
                if (toldNotSaved) return;
                toldNotSaved = true;
                host.notSaved(o.name);
            });
            if (after != null) after.accept(np);
        });
    }

    /** The saves that did not work, once more. */
    private void payOwed() {
        for (Owed o : new ArrayList<>(OWED.values())) write(o, null);
    }

    /** A change still waiting for its save is saved now. True when there was one. */
    private boolean flush() {
        if (!waiting || scene == null) return false;
        main.removeCallbacks(saveLater);
        saveNow();
        return true;
    }

    /** The room goes behind another screen: what is waiting is saved now. True when something was. */
    public boolean pause() {
        away = true;
        main.removeCallbacks(again);
        return flush();
    }

    /** The room is in front again: what could not be saved is tried again. */
    public void resume() {
        away = false;
        main.removeCallbacks(again);
        if (!OWED.isEmpty()) main.postDelayed(again, 500);
    }

    /** One of your characters got another name in the Menu: the copy this scene shows has it too. */
    public void characterRenamed(String uid, String name) {
        if (scene == null) return;
        for (Map.Entry<String, CharacterDoc> e : docs.entrySet()) {
            JSONObject j = e.getValue().json;
            if (!uid.equals(j.optString("uid"))) continue;
            try {
                j.put("name", name);
                if (j.optJSONObject("root") != null) j.optJSONObject("root").put("name", name);
                e.setValue(e.getValue().reread());
            } catch (org.json.JSONException ignored) {
            }
        }
    }

    /** Called after every change to the scene's document. */
    private void changed() {
        host.historyChanged();
        scheduleSave(1400);
        dirtyCard = true;
    }

    // ── what the stage shows: called once a frame by SceneUi, which knows where the frame is ──
    /**
     * @param glassW the stage's width and height in px
     * @param frame the picture's rectangle in px when the frame is on and the scene is alive; null otherwise
     * @param area the room the picture has in px (the stage less its tools), for a scene held still
     * @param place where the frame would be in px (the strip's and round buttons' push included), shown or not: an alive scene
     *              sits there either way, so the buttons stand below the picture, never on it (the pilot's al-scene-draw F0,
     *              "it stays put whether the frame line is shown or not"); null = no such room (fall back to {@code area})
     */
    public void tick(double dt, int glassW, int glassH, float[] frame, float[] area, float[] picture, float[] place) {
        if (scene == null) return;
        t += dt;
        frameDt = dt;
        if (alive()) clock.tick(players, hand, dt);
        double[] fr = scene.frame();
        boolean live = alive();
        frameRect = frame;
        areaRect = area;
        float[] at = frame != null ? frame : place;
        if (live && at != null) {
            f = (at[2] - at[0]) / fr[2];
            cx = (at[0] + at[2]) / 2;
            cy = (at[1] + at[3]) / 2;
        } else {
            f = Math.min((area[2] - area[0]) / (SceneGeometry.W + 150.0), (area[3] - area[1]) / (SceneGeometry.H + 110.0));
            cx = (area[0] + area[2]) / 2;
            cy = (area[1] + area[3]) / 2;
        }
        picRect = live && frame != null ? frame : new float[]{(float) (cx - SceneGeometry.W * f / 2), (float) (cy - SceneGeometry.H * f / 2), (float) (cx + SceneGeometry.W * f / 2), (float) (cy + SceneGeometry.H * f / 2)};
        cam = live && frame != null ? clock.camNow(players, fr, dt) : new SceneClock.Cam();      // a shot's camera, only where the frame is
        double[] V = SceneDraw.view(f, cx, cy, cam);
        List<SceneStage.Layer> out = new ArrayList<>();
        SceneDraw.Layers L = SceneDraw.layers(scene);
        for (JSONObject it : L.backs) pane(out, it, 0.22, V, true);
        Map<String, double[]> rest = gl.boxes();
        for (JSONObject it : L.stand) {
            if ("cast".equals(it.optString("kind"))) actor(out, it, V, rest);
            else obj(out, it, V);
        }
        for (JSONObject it : L.fronts) pane(out, it, -0.15, V, false);
        // the picture area (the pilot's R.clip): the frame when it is on and the scene alive, otherwise the scene's own stage; Studio's
        // doodle backdrop round it either way (checklist 11: with no picture the scene floated on black)
        float[] clip = picture != null ? picture : new float[]{(float) V[1], (float) V[2], (float) (V[1] + SceneGeometry.W * V[0]), (float) (V[2] + SceneGeometry.H * V[0])};
        gl.frame(out, clip, (float) V[0], (float) V[1], (float) V[2], dt);
        pushAtEdge(dt, glassW);
        waitingTabs(glassW, glassH, V);
        if (dirtyCard && stage != 3) {
            dirtyCard = false;
            rebuild();
        }
        touch.v = V;
        gl.setRingsFor(live ? hand : null);      // Motion and Perform: the pilot's quiet rings on the one in hand, drawn on the GPU stage (item 43)
        if (touchLook.changed(touchNow(V))) touch.invalidate();     // item 43: only when the selection box it draws moved
    }

    private final Changes touchLook = new Changes();

    /** What the overlay draws (the box round the one picked and where it stands), as numbers. */
    private double[] touchNow(double[] V) {
        double[] b = sel == null || stage == 3 ? null : boxes.get(sel);
        JSONObject it = b == null ? null : scene.item(sel);
        return new double[]{V[0], V[1], V[2], stage, sel == null ? 0 : sel.hashCode(),
                b == null ? 0 : b[0], b == null ? 0 : b[1], b == null ? 0 : b[2], b == null ? 0 : b[3],
                it == null ? 0 : it.optDouble("x"), it == null ? 0 : it.optDouble("y")};
    }

    private void pane(List<SceneStage.Layer> out, JSONObject it, double dpar, double[] V, boolean back) {
        String img = it.optString("img", "");
        Bitmap b = pictures.get(img);
        if (b == null) return;
        SceneDraw.Quad q = SceneDraw.pane(it, b.getWidth(), b.getHeight());
        double par = it.has("par") ? it.optDouble("par") : dpar;
        double[] Vp = SceneDraw.view(f, cx, cy, SceneDraw.paneCam(cam, par));
        SceneStage.Layer l = new SceneStage.Layer();
        l.img = img;
        l.idx = q.idx;
        l.uv = q.uv;
        l.v = new float[q.v.length];
        for (int i = 0; i < q.v.length; i += 2) {
            l.v[i] = (float) ((q.v[i] * Vp[0] + Vp[1] - V[1]) / V[0]);
            l.v[i + 1] = (float) ((q.v[i + 1] * Vp[0] + Vp[2] - V[2]) / V[0]);
        }
        boxes.put(it.optString("id"), q.box);
        out.add(l);
    }

    private void obj(List<SceneStage.Layer> out, JSONObject it, double[] V) {
        String img = it.optString("img", "");
        org.json.JSONArray loop = it.optJSONArray("frames");                 // several pictures as one object are a loop
        if (loop != null && loop.length() > 0) img = loop.optString((int) (t * Math.max(1, it.optDouble("fps", 8))) % loop.length(), img);
        Bitmap b = pictures.get(img);
        if (b == null) return;
        SceneDraw.Quad q = SceneDraw.object(scene, it, b.getWidth(), b.getHeight(), t);
        SceneStage.Layer l = new SceneStage.Layer();
        l.img = img;
        l.v = q.v;
        l.uv = q.uv;
        l.idx = q.idx;
        l.tint = SceneDraw.haze(scene, it.optDouble("y"));
        boxes.put(it.optString("id"), q.box);
        out.add(l);
    }

    private void actor(List<SceneStage.Layer> out, JSONObject it, double[] V, Map<String, double[]> rest) {
        String id = it.optString("id");
        CharacterDoc d = docs.get(id);
        if (d == null) return;
        SceneStage.Layer l = new SceneStage.Layer();
        l.actor = id;
        l.live = alive();
        boolean mine = id.equals(hand);
        java.util.Map<String, Object> m = mine || !alive() ? null : players.signalsFor(id, frameDt, it.optDouble("x"), it.optBoolean("flip"), hand == null ? null : leadX);   // alive by itself, watching the one in hand (S8)
        cc.joycreator.avatar.perform.Inputs own = m == null ? null : players.lifeOf(id);
        l.signals = mine && handSig != null ? handSig : m != null ? SignalMap.toSignals(m, own.time(), own.breath()) : new Signals();
        double[] box = rest.get(id);
        if (box != null) {
            SceneGeometry.Place p = SceneDraw.place(scene, it, box, d.json.optJSONObject("settings"));
            if (mine) {
                handReach = cc.joycreator.avatar.scene.StageWalk.reach(it.optDouble("x"), p.k);
                leadX = it.optDouble("x") + (handSig != null ? handSig.rootX * p.k : 0);          // where the one in hand is now: its place and its walk
            }
            l.view = new float[]{(float) (V[0] * p.k), (float) (V[1] + V[0] * p.tx), (float) (V[2] + V[0] * p.ty)};
            l.tint = SceneDraw.haze(scene, it.optDouble("y"));
            boxes.put(id, new double[]{box[0] * p.k + p.tx, box[1] * p.k + p.ty, box[2] * p.k + p.tx, box[3] * p.k + p.ty});
            standX.put(id, it.optDouble("x") + (l.signals == null ? 0 : l.signals.rootX * p.k));
        }
        out.add(l);
    }

    // ── the stages ──
    public void setStage(int i) {
        stage = i;
        endBody();
        if (stage != 1) touch.drag = null;
        rebuild();
    }

    // ── fingers ──
    private final class Touch extends View {
        double[] v;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String drag;
        private float x0, y0;
        private double ix, iy;
        private boolean moved, camDrag, scaling;
        private int moves;
        private boolean panning;
        private String tapPick;
        private String lastTap;                                       // the character the last tap was on, and when (two taps dive: AVA-e)
        private long lastTapAt;
        private float lx, ly;
        private final android.view.ScaleGestureDetector pinch;

        Touch(Context c) {
            super(c);
            pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScaleBegin(android.view.ScaleGestureDetector d) {
                    return cameraByHand();
                }

                @Override
                public boolean onScale(android.view.ScaleGestureDetector d) {
                    if (cameraByHand()) clock.freeCam(scene.frame(), 0, 0, d.getScaleFactor());     // pinch: the camera goes in or out
                    return true;
                }
            });
        }

        private double ux(float px) {
            return (px - v[1]) / v[0];
        }

        private double uy(float py) {
            return (py - v[2]) / v[0];
        }

        private String pick(float px, float py) {
            double wx = ux(px), wy = uy(py);
            String best = null;
            double by = -1e9;
            for (JSONObject it : items()) {
                String k = it.optString("kind");
                if (!(k.equals("cast") || k.equals("obj"))) continue;
                double[] b = boxes.get(it.optString("id"));
                if (b == null) continue;
                Double sx = k.equals("cast") ? standX.get(it.optString("id")) : null;       // a character that has walked is where it is drawn
                double sh = sx == null ? 0 : sx - it.optDouble("x");
                if (wx < b[0] + sh || wx > b[2] + sh || wy < b[1] || wy > b[3]) continue;
                if (it.optDouble("y") > by) {
                    by = it.optDouble("y");
                    best = it.optString("id");
                }
            }
            return best;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (scene == null || v == null) return false;
            pinch.onTouchEvent(e);
            if (pinch.isInProgress()) {
                endBody();
                scaling = true;
                return true;
            }
            if (scaling) {                                   // fingers coming up after a pinch do not drag the camera
                if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) scaling = false;
                return true;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    String id = pick(e.getX(), e.getY());
                    if (stage == 3 && id != null && id.equals(hand) && startBody(e)) {      // a finger on the body of the one in hand walks it (Perform), camera or not
                        camDrag = false;
                        drag = null;
                        return true;
                    }
                    if (cameraByHand()) {                           // Perform with the frame: a drag pans the camera wherever it starts; a tap on someone picks them
                        camDrag = true;
                        panning = false;
                        tapPick = id;
                        drag = null;
                        moved = false;
                        lx = x0 = e.getX();
                        ly = y0 = e.getY();
                        moves = 0;
                        android.util.Log.i("SceneTouch", "down " + (int) e.getX() + "," + (int) e.getY() + " picked=" + id + " camera=true");
                        return true;
                    }
                    long now = e.getEventTime();
                    boolean twice = id != null && id.equals(lastTap) && now - lastTapAt < android.view.ViewConfiguration.getDoubleTapTimeout();
                    lastTap = null;
                    JSONObject twiceIt = twice ? scene.item(id) : null;
                    if (twiceIt != null && cc.joycreator.avatar.scene.ScenePath.divesOnTwoTaps(twiceIt.optString("kind"), stage)) {   // AVA-e: two taps on a character: it is worked on alone, on this stage
                        drag = null;
                        camDrag = false;
                        diveIn(id, stage);
                        return true;
                    }
                    if (id != null && !id.equals(sel)) {
                        select(id);
                        dirtyCard = true;
                    } else if (id == null && sel != null) {
                        sel = null;
                        dirtyCard = true;
                    }
                    drag = id != null && stage == 1 ? id : null;
                    moved = false;
                    camDrag = false;
                    lx = e.getX();
                    ly = e.getY();
                    moves = 0;
                    android.util.Log.i("SceneTouch", "down " + (int) e.getX() + "," + (int) e.getY() + " picked=" + id + " camera=" + camDrag + " stage=" + stage + " frame=" + (frameRect != null));
                    if (drag != null) {
                        JSONObject it = scene.item(drag);
                        x0 = e.getX();
                        y0 = e.getY();
                        ix = it.optDouble("x");
                        iy = it.optDouble("y");
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    if (bodyOn && bodyPid >= 0) {
                        moveBody(e);
                        return true;
                    }
                    if (camDrag) {                                   // drag: the camera follows the finger once it has moved past a tap
                        moves++;
                        if (!panning) {
                            if (Math.hypot(e.getX() - x0, e.getY() - y0) < 8 * dp) return true;
                            panning = true;                          // (and this move pans too: lx, ly are still where the finger went down, so the picture stays under the finger; a flick that hands over one move used to move nothing)
                        }
                        clock.freeCam(scene.frame(), -(e.getX() - lx) / v[0], -(e.getY() - ly) / v[0], 1);
                        lx = e.getX();
                        ly = e.getY();
                        return true;
                    }
                    if (drag != null) {
                        JSONObject it = scene.item(drag);
                        if (it == null) return true;
                        if (!moved) {
                            if (Math.hypot(e.getX() - x0, e.getY() - y0) < 4 * dp) return true;
                            moved = true;
                            scene.snap("Move " + it.optString("name"));            // the drag is one undo step
                        }
                        try {
                            boolean stands = it.optString("kind").equals("cast") || it.optString("kind").equals("obj");
                            double nx = ix + (e.getX() - x0) / v[0], ny = iy + (e.getY() - y0) / v[0];
                            it.put("x", Math.round(stands ? SceneGeometry.clamp(nx, -500, SceneGeometry.W + 500) : nx));
                            it.put("y", Math.round(stands ? SceneGeometry.clamp(ny, scene.far() * SceneGeometry.H - 70, SceneGeometry.H * 1.14) : ny));
                        } catch (org.json.JSONException ignored) {
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (bodyOn && bodyPid >= 0) {
                        endBody();
                        return true;
                    }
                    android.util.Log.i("SceneTouch", "up camera=" + camDrag + " moves=" + moves + " panned=" + panning + " shot=" + shotKey());
                    if (camDrag && !panning && e.getActionMasked() == MotionEvent.ACTION_UP) {      // a tap: pick whoever is under the finger (or nobody)
                        if (tapPick != null) select(tapPick);
                        else if (sel != null) {
                            sel = null;
                            dirtyCard = true;
                        }
                    }
                    if (drag != null && moved) changed();
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && !moved && !panning) {      // (a tap, for the second of two)
                        lastTap = pick(e.getX(), e.getY());
                        lastTapAt = e.getEventTime();
                    }
                    drag = null;
                    camDrag = false;
                    return true;
                default:
                    return true;
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            if (scene == null || sel == null || v == null || stage == 3) return;
            double[] b = boxes.get(sel);
            if (b == null) return;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * dp);
            p.setColor(Studio.ARMED);
            p.setPathEffect(new android.graphics.DashPathEffect(new float[]{6 * dp, 4 * dp}, 0));
            cv.drawRect((float) (b[0] * v[0] + v[1]), (float) (b[1] * v[0] + v[2]), (float) (b[2] * v[0] + v[1]), (float) (b[3] * v[0] + v[2]), p);
            JSONObject it = scene.item(sel);
            if (it != null && !it.optString("kind").equals("back")) {
                p.setPathEffect(null);
                p.setStyle(Paint.Style.FILL);
                float fx = (float) (it.optDouble("x") * v[0] + v[1]), fy = (float) (it.optDouble("y") * v[0] + v[2]);
                cv.drawCircle(fx, fy, 3.5f * dp, p);                    // where it stands
            }
        }

    }


    // ── the finger at the edge of the glass and the tabs of those waiting out of sight (the pilot's al-stage-walk.js) ──

    /** The one in hand's drawing space on the glass: {pixels per drawing unit, x, y of its origin, its middle line}; null until it can be placed. */
    private double[] bodyView(String id) {
        double[] V = touch.v;
        JSONObject it = scene == null || id == null ? null : scene.item(id);
        CharacterDoc d = id == null ? null : docs.get(id);
        double[] box = id == null ? null : gl.boxes().get(id);
        if (V == null || it == null || d == null || box == null) return null;
        SceneGeometry.Place p = SceneDraw.place(scene, it, box, d.json.optJSONObject("settings"));
        return new double[]{V[0] * p.k, V[1] + V[0] * p.tx, V[2] + V[0] * p.ty, p.ax};
    }

    /** A finger came down on the body of the one in hand: it takes the body, and the walker follows it. False when it cannot walk. */
    private boolean startBody(MotionEvent e) {
        cc.joycreator.avatar.perform.Walker w = host.walker();
        double[] bv = bodyView(hand);
        if (w == null || !w.travels() || bv == null) return false;
        w.grab((e.getX() - bv[1]) / bv[0], (e.getY() - bv[2]) / bv[0]);
        bodyOn = true;
        bodyPid = e.getPointerId(0);
        bodyX = e.getX();
        bodyHave = 0;
        bodyTab = false;
        return true;
    }

    private void moveBody(MotionEvent e) {
        int i = e.findPointerIndex(bodyPid);
        cc.joycreator.avatar.perform.Walker w = host.walker();
        double[] bv = bodyView(hand);
        if (i < 0 || w == null || bv == null || w.grabbed() == null) return;
        bodyX = e.getX(i);
        w.drag((e.getX(i) - bv[1]) / bv[0], (e.getY(i) - bv[2]) / bv[0]);
    }

    /** Let go of the body (a finger came up, a pinch began, the stage or the scene changed). */
    private void endBody() {
        if (!bodyOn) return;
        cc.joycreator.avatar.perform.Walker w = host.walker();
        if (w != null && w.grabbed() != null) w.release();
        bodyOn = false;
        bodyPid = -1;
        bodyHave = 0;
        bodyTab = false;
    }

    /**
     * Once a frame: a finger that holds the body at the side edge of the glass means "keep going", so the character walks on, out of the
     * picture, up to the walker's limit; with the finger back inside it comes back to the finger.
     */
    private void pushAtEdge(double dt, int glassW) {
        if (!bodyOn || glassW <= 0) return;
        cc.joycreator.avatar.perform.Walker w = host.walker();
        double[] g = w == null ? null : w.grabbed();
        if (g == null || w.lim == null || !w.travels()) return;
        double[] sd = cc.joycreator.avatar.scene.StageEdge.side(bodyX / dp, glassW / dp);
        int side = (int) sd[0];
        if (bodyTab) {                                       // a finger that came down on a tab starts at the edge: it must leave it before the edge means "keep going"
            if (side == 0) bodyTab = false;
            side = 0;
        }
        double[] rest = gl.boxes().get(hand);
        double unit = cc.joycreator.avatar.scene.StageEdge.unit(w.stride(), rest == null ? 80 : rest[2] - rest[0]);
        double d = cc.joycreator.avatar.scene.StageEdge.push(side, sd[1], unit, dt, bodyHave, w.tx, w.lim);
        if (d != 0) {
            g[2] += d;
            w.tx += d;
            bodyHave += d;
        }
    }

    /** Once a frame: a tab for every cast member that cannot be seen on the glass, at its side and the height of its floor. */
    private void waitingTabs(int glassW, int glassH, double[] V) {
        List<SceneTabs.Want> want = new ArrayList<>();
        tabSide.clear();
        if (scene != null && alive() && glassW > 0) {
            double s = V[0] / dp, ox = V[1] / dp, oy = V[2] / dp, gw = glassW / dp, gh = glassH / dp, top = areaRect == null ? 0 : areaRect[1] / dp;
            double[][] used = {new double[8], new double[8]};
            int[] n = {0, 0};
            for (JSONObject it : scene.cast()) {
                String id = it.optString("id");
                double[] b = boxes.get(id);
                CharacterDoc d = docs.get(id);
                if (b == null || d == null) continue;
                Double sx = standX.get(id);
                double sh = sx == null ? 0 : sx - it.optDouble("x");
                char side = cc.joycreator.avatar.scene.StageEdge.waiting(new double[]{b[0] + sh, b[1], b[2] + sh, b[3]}, s, ox, gw);
                if (side == 0) continue;
                int si = side == 'l' ? 0 : 1;
                double y = cc.joycreator.avatar.scene.StageEdge.tabTop(it.optDouble("y"), s, oy, top, gh);
                y = cc.joycreator.avatar.scene.StageEdge.apart(y, used[si], n[si]);
                if (n[si] < used[si].length) used[si][n[si]++] = y;
                tabSide.put(id, side);
                Bitmap pic = castPic(id, null);
                JSONObject st = d.json.optJSONObject("settings");
                JSONObject wk = st == null ? null : st.optJSONObject("walk"), hv = st == null ? null : st.optJSONObject("hover");
                boolean walks = (wk != null && wk.optBoolean("on", true)) || (hv != null && hv.optBoolean("on", true));
                String name = it.optString("name", "");
                want.add(new SceneTabs.Want(id, side, (float) (y * dp), c.getString(walks ? com.fadcam.R.string.avatar_sc_wait_walks : com.fadcam.R.string.avatar_sc_wait_stands, name), pic,
                        name.isEmpty() ? "" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT)));
            }
        }
        tabs.update(want);
    }

    /** What a finger on a tab does: that character comes into hand; a drag walks it in after the finger, a tap brings it to the edge. */
    private SceneTabs.Owner tabOwner() {
        return new SceneTabs.Owner() {
            @Override
            public void tabDown(String id, float x, float y) {
                if (scene == null || stage < 2 || id == null) return;
                if (!id.equals(hand)) select(id);                     // in hand at once: the room builds its walker before this returns
                cc.joycreator.avatar.perform.Walker w = host.walker();
                double[] bv = bodyView(id);
                if (w == null || !w.travels() || bv == null) return;   // a character that cannot walk is only taken in hand
                double cxc = (x - bv[1]) / bv[0];
                w.grab(cxc, (y - bv[2]) / bv[0]);
                w.tx = cc.joycreator.avatar.scene.StageEdge.dragTarget(cxc, bv[3]);
                w.grabbed()[2] = w.tx;
                bodyOn = true;
                bodyPid = -1;
                bodyX = x;
                bodyHave = 0;
                bodyTab = true;
            }

            @Override
            public void tabMove(float x) {
                cc.joycreator.avatar.perform.Walker w = host.walker();
                double[] bv = bodyView(hand);
                double[] g = w == null ? null : w.grabbed();
                if (!bodyOn || bodyPid >= 0 || g == null || bv == null) return;
                bodyX = x;
                w.drag((x - bv[1]) / bv[0], g[1]);                    // a tab only walks: up and down are the body's own to ask for
            }

            @Override
            public void tabUp(String id, boolean moved) {
                cc.joycreator.avatar.perform.Walker w = host.walker();
                Character side = tabSide.get(id);
                boolean mine = bodyOn && bodyPid < 0 && id != null && id.equals(hand);
                if (mine) endBody();
                double[] bv = bodyView(id);
                JSONObject it = scene == null ? null : scene.item(id);
                if (!moved && mine && side != null && w != null && bv != null && it != null && touch.v != null) {
                    double k = bv[0] / touch.v[0];
                    w.tx = cc.joycreator.avatar.scene.StageEdge.tapTarget(side, touch.getWidth() / dp, touch.v[0] / dp, touch.v[1] / dp, k, it.optDouble("x"));
                }
            }
        };
    }

    // ── the scene's cards ──
    private void rebuild() {
        card.removeAllViews();
        if (scene == null) return;
        new SceneCards(this, c).fill(card, stage);
        if (!java.util.Objects.equals(sel, selShown)) {
            selShown = sel;
            host.selectionChanged();                                // (the path tabs: Meadow, then what is taken)
        }
    }

    private String selShown;

    /** The path tabs' way back: put down what is taken, the scene in hand. */
    public void putDown() {
        select(null);
    }

    /**
     * AVA-e, the pilot's scene.diveIn: the character {@code id} of the scene is worked on alone on stage {@code st} (0 Set up, 1
     * Arrange, 2 Motion; Perform is always the whole scene). The scene's views go away and the room shows the character as when it is
     * opened by itself; the path's first tab is the scene's, with the director's chair, the way back ({@link #toScene}). One of your
     * own is worked on in its own file (found by its uid off the main thread); a built-in one gets a uid now, so that a change saves
     * it as yours and the scene follows that copy.
     */
    public void diveIn(final String id, final int st) {
        if (scene == null || st < 0 || st > 2 || id == null || !docs.containsKey(id)) return;
        JSONObject it = scene.item(id);
        if (it == null || !"cast".equals(it.optString("kind"))) return;
        if (dive != null) {
            if (dive.equals(id)) return;
            undive();
        }
        endBody();
        players.releaseVoices();
        final CharacterDoc d = docs.get(id);
        final String uid = d.json.optString("uid", "");
        final Scene s = scene;
        final int ask = ++diveAsk;
        if (uid.isEmpty() || it.has("stock")) {
            if (uid.isEmpty()) {
                try {
                    d.json.put("uid", java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12));
                } catch (org.json.JSONException ignored) {
                }
            }
            diveNow(id, null, st);
            return;
        }
        JoyFolderHome.io().execute(() -> {                              // one of yours: its own file, by its uid
            CharacterStore.Entry kept = CharacterStore.byUid(c, uid);
            final String found = kept == null ? null : kept.path;
            main.post(() -> {
                if (scene == s && ask == diveAsk && dive == null && docs.containsKey(id)) diveNow(id, found, st);
            });
        });
    }

    private void diveNow(String id, String path, int st) {
        sel = id;
        if (!id.equals(hand)) setHand(id);                            // the room's performer (and the scene's take) on this one
        dive = id;
        stage = st;
        touch.drag = null;
        view.setVisibility(View.GONE);
        cardScroll.setVisibility(View.GONE);
        android.util.Log.i("SceneHand", "dive -> " + id + " on stage " + st + (path == null ? " (no file of its own yet)" : " (" + path + ")"));
        host.divedIn(docs.get(id), path, st);
    }

    /**
     * Back to the scene from a dive (the path's scene tab, or Perform), on stage {@code st}: the character as it is now goes back into
     * the scene, with what was changed on it. Without a dive this is the scene tab's old way back: what is taken is put down.
     */
    public void toScene(int st) {
        if (scene == null) return;
        if (dive == null) {
            select(null);
            return;
        }
        String id = undive();
        sel = st == 3 ? null : id;                                    // (alive, only an object is taken: the character is in hand instead)
        view.setVisibility(View.VISIBLE);
        cardScroll.setVisibility(View.VISIBLE);
        host.sceneShown(true);
        stage = st;
        host.stageChosen(st);
        rebuild();
    }

    /** The room hands the dived character back; it is the scene's again (the one in hand, with the scene's take). Returns its id. */
    private String undive() {
        String id = dive;
        host.handLeaving();
        diveAsk++;
        Back b = host.diveOut();
        dive = null;
        JSONObject it = scene.item(id);
        if (b != null && b.doc != null && b.changed && it != null) {
            CharacterDoc copy = cc.joycreator.avatar.file.CharacterOpen.read(b.doc.json.toString());   // a copy of its own: the scene's stage draws it afresh
            if (copy != null) {
                try {
                    copy.json.put("edited", System.currentTimeMillis());            // the newer copy: the scene keeps it over an older shelf file (SceneCast)
                    it.put("name", copy.name.isEmpty() ? it.optString("name") : copy.name);
                    String uid = copy.json.optString("uid", "");
                    if (it.has("stock") && !uid.isEmpty()) {                       // a built-in one that was changed is yours now: the scene follows your copy
                        it.remove("stock");
                        it.put("uid", uid);
                    }
                } catch (org.json.JSONException ignored) {
                }
                docs.put(id, copy);
                thumbs.remove(id);                                    // (its small picture is drawn again)
                thumbing.remove(id);
                scheduleSave(0);
            }
        }
        hand = null;                                                  // the performer takes the scene's copy again, with its take
        setHand(id);
        pushCast();
        return id;
    }

    /** The name of the thing taken on the stage, or null. */
    public String selectedName() {
        JSONObject it = sel == null || scene == null ? null : scene.item(sel);
        return it == null ? null : it.optString("name");
    }

    void refresh() {
        rebuild();
    }

    /** The id of the thing taken on the stage, or null (the room's hint pill says its name on Set up). */
    public String selected() {
        return sel;
    }

    void select(String id) {
        sel = id;
        JSONObject it = id == null ? null : scene.item(id);
        if (it != null && "cast".equals(it.optString("kind"))) setHand(id);
        rebuild();
    }

    /** Who was in hand before each one was taken. */
    private final java.util.Map<String, String> heldBefore = new java.util.HashMap<>();

    /** The room's performer takes this character: Perform's controls (record, play, the joystick) work on it. */
    void setHand(String id) {
        if (id == null || id.equals(hand) || !docs.containsKey(id)) return;
        android.util.Log.i("SceneHand", "hand -> " + id + " (was " + hand + ")");
        host.handLeaving();
        if (hand != null) heldBefore.put(id, hand);
        hand = id;
        handChanges++;
        host.handChanged(docs.get(id), takes.get(id));
        dirtyCard = true;
    }

    public int handChanges() {
        return handChanges;
    }

    public String hand() {
        return hand;
    }

    private volatile double[] handReach;

    /** How far the one in hand may walk each side of its place (the stage's width and a third past either side), or null until it has been placed. */
    public double[] handReach() {
        return hand == null ? null : handReach;
    }

    /** Where the one in hand's limbs grow from and where its hands are, from the scene's own drawing of it (what the walker needs). */
    public java.util.Map<String, double[]> handAnchors() {
        return hand == null ? null : gl.anchors(hand);
    }

    public java.util.Map<String, double[]> handTips() {
        return hand == null ? null : gl.tips(hand);
    }

    /** The one in hand is being carried by the scene's clock (Play the whole scene): its voice plays with it, though its own Play is not pressed. */
    public boolean handFollowed() {
        return hand != null && players.followed(hand);
    }

    /** Do other characters of the scene speak now? */
    public boolean sounding() {
        return players.sounding();
    }

    /** The room paused or closed: the other characters' voices stop and their sound is let go. */
    public void releaseVoices() {
        players.releaseVoices();
    }

    /** The voice the one in hand's take carries ({rate, n, wav}), or null: what a new pass lays its sound over, and what plays with the take. */
    public JSONObject handVoice() {
        return hand == null ? null : voices.get(hand);
    }

    /** Called by the room each frame with what the performer reads for the one in hand. */
    public void handSignals(cc.joycreator.avatar.solve.Signals s) {
        handSig = s;
    }

    /** A pass ended or a take was taken back or cleared: the one in hand's take is the scene's, kept with it. */
    public void takeKept(Take tk, JSONObject voice) {
        if (hand == null) return;
        if (tk == null || tk.n == 0) {
            takes.remove(hand);
            voices.remove(hand);
        } else {
            takes.put(hand, tk.copy());
            if (voice == null) voices.remove(hand);
            else voices.put(hand, voice);
        }
        players.forget(hand);
        changed();
    }

    // ── pictures from a file ──
    private static Bitmap decodeData(String text) {
        try {
            int comma = text.indexOf(',');
            byte[] raw = android.util.Base64.decode(text.substring(comma + 1), android.util.Base64.DEFAULT);
            return android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** The system picker answered ({@code kind}: back, obj or front): read them down to a size the phone can hold, then put them in the scene. */
    public void picturesChosen(final String kind, final List<android.net.Uri> uris) {
        final Scene s = scene;
        if (s == null || uris.isEmpty()) return;
        JoyFolderHome.io().execute(() -> {
            final Map<String, Bitmap> got = new LinkedHashMap<>();
            final Map<String, String> data = new LinkedHashMap<>();
            for (android.net.Uri u : uris) {
                try {
                    Bitmap b = readSampled(u, 1600);
                    if (b == null) continue;
                    String id = "i" + Long.toString(System.nanoTime(), 36);
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    boolean alpha = b.hasAlpha();
                    b.compress(alpha ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 88, o);
                    data.put(id, "data:" + (alpha ? "image/png" : "image/jpeg") + ";base64," + android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP));
                    got.put(id, b);
                } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
                    android.util.Log.w("AvatarRoom", "picture not read", e);
                }
            }
            main.post(() -> {
                if (scene != s) return;
                if (got.isEmpty()) {
                    host.toast(c.getString(com.fadcam.R.string.avatar_sc_pic_failed));
                    return;
                }
                pictures.putAll(got);
                pictureData.putAll(data);
                gl.addPictures(got);
                List<String> ids = new ArrayList<>(got.keySet());
                Bitmap first = got.get(ids.get(0));
                JSONObject it = s.addPictures(kind, "obj".equals(kind) ? ids : ids.subList(0, 1), first.getHeight(), null, 0.5);
                if (it != null) {
                    select(it.optString("id"));
                    edited();
                }
            });
        });
    }

    private Bitmap readSampled(android.net.Uri u, int longSide) throws java.io.IOException {
        try (java.io.InputStream in = c.getContentResolver().openInputStream(u)) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            for (int n; in != null && (n = in.read(buf)) > 0; ) all.write(buf, 0, n);
            return com.fadcam.ui.faditor.util.ArtReader.read(all.toByteArray(), longSide);
        }
    }

    void pick(String kind) {
        host.pickPictures(kind);
    }

    /** Play everyone from the start, together on the one clock. */
    public void playAll() {
        if (clock == null) return;
        host.handRecorder().stop();
        clock.forgetCamPass();
        clock.playAll(players);
    }

    public void stopAll() {
        if (clock != null) clock.stop(players, hand);
        host.handRecorder().stop();
    }

    /** The room's Undo and Redo while a scene is open: the scene's own history, one step each. */
    public void undo(boolean redo) {
        if (scene == null) return;
        String what = scene.undo(redo);
        if (what == null) return;
        if (sel != null && scene.item(sel) == null) sel = null;
        // Whoever was in hand went with the step: the one held before is in hand again.
        String back = hand;
        for (int i = 0; back != null && scene.item(back) == null && i < 100; i++) back = heldBefore.get(back);
        if (back != null) setHand(back);
        castChanged();
        edited();
    }

    /** The scene's step Undo (or Redo) would take now, to tell it from another; null when there is none. */
    public Object topStep(boolean redo) {
        return scene == null ? null : scene.topStep(redo);
    }

    public String undoLabel() {
        return scene == null ? null : scene.undoLabel();
    }

    public String redoLabel() {
        return scene == null ? null : scene.redoLabel();
    }

    // ── export (the room's export button, with a scene open) ──
    public void exportSheet() {
        if (scene == null) return;
        List<String[]> cast = new ArrayList<>();
        for (JSONObject it : scene.cast()) cast.add(new String[]{it.optString("id"), it.optString("name", "Character")});
        SceneExportSheet.show(c, scene.name(), cast, new ExportPics(this), new SceneExportSheet.Go() {
            @Override public void file(Set<String> out, boolean noSet) { shareFile(out, noSet); }

            @Override public void frame() { shareFrame(); }

            @Override public void studio(Set<String> out, boolean noSet) { sendToStudio(false, out, noSet); }

            @Override public void video(Set<String> out, boolean noSet) { sendToStudio(true, out, noSet); }
        });
    }

    public void sendToStudio(final boolean video) {
        sendToStudio(video, null, false);
    }

    /**
     * Send to Studio, not flattened: the scene as it is now (no folder needed) is kept as a file Studio's characters can read again, and
     * Studio opens a new project at the frame's shape with every thing of the scene as its own layer. {@code video} also opens Studio's
     * export sheet, so a scene's video is Studio's own exporter on that project.
     */
    public void sendToStudio(final boolean video, final Set<String> leaveOut, final boolean noSet) {
        final java.util.concurrent.Callable<String> text = studioText(leaveOut, noSet);
        if (text == null) return;
        JoyFolderHome.io().execute(() -> {
            try {
                final java.io.File f = cc.joycreator.avatar.studio.StudioScene.stash(c, text.call());
                main.post(() -> {
                    android.content.Intent it = new android.content.Intent(c, com.fadcam.ui.faditor.FaditorEditorActivity.class);
                    it.putExtra(cc.joycreator.avatar.studio.RoomExportSheet.EXTRA_DROP_SCENE, f.getAbsolutePath());
                    it.putExtra(cc.joycreator.avatar.studio.RoomExportSheet.EXTRA_OPEN_EXPORT, video);
                    c.startActivity(it);
                });
            } catch (Exception | OutOfMemoryError e) {
                notMade(e);
            }
        });
    }

    /** Nothing was sent, and why when the phone says. */
    private void notMade(Throwable e) {
        cc.joycreator.avatar.file.PhoneFull.note(c, e);
        main.post(() -> host.toast(c.getString(cc.joycreator.avatar.file.PhoneFull.was() ? com.fadcam.R.string.avatar_sc_export_full : com.fadcam.R.string.avatar_sc_export_failed)));
    }

    /** The scene's own file (it carries its characters, takes and pictures), saved first so it is current, then handed to the share sheet. */
    private void shareFile(Set<String> leaveOut, boolean noSet) {
        final String name = SceneFile.fileName(scene.name());
        if (!leaveOut.isEmpty() || noSet) {              // the What goes ticks: written from the scene as it is, minus what was ticked off
            final Scene whole = scene;
            final Map<String, JSONObject> read = new LinkedHashMap<>();
            for (Map.Entry<String, CharacterDoc> e : docs.entrySet()) read.put(e.getKey(), e.getValue().json);
            final Map<String, JSONObject> chars = SceneFile.mergeCharacters(read, carriedRaw);
            final Map<String, Take> tk = new HashMap<>(takes);
            final Map<String, JSONObject> vo = new HashMap<>(voices);
            final Map<String, String> pd = new LinkedHashMap<>(pictureData);
            JoyFolderHome.io().execute(() -> {
                try {
                    String text = SceneFile.write(SceneFile.leaving(whole, leaveOut, noSet), tk, vo, chars, pd).toString();
                    java.io.File dir = new java.io.File(c.getCacheDir(), "avatar-share");
                    dir.mkdirs();
                    java.io.File f = new java.io.File(dir, name);
                    com.fadcam.joyfolder.WholeFile.write(f, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    main.post(() -> share(f, "application/json"));
                } catch (Exception | OutOfMemoryError e) {
                    notMade(e);
                }
            });
            return;
        }
        saveThen(np -> {
            try {
                com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(c);
                if (np == null || jf == null) throw new java.io.IOException("not kept");
                java.io.File dir = new java.io.File(c.getCacheDir(), "avatar-share");
                dir.mkdirs();
                java.io.File f = new java.io.File(dir, name);
                com.fadcam.joyfolder.WholeFile.write(f, jf.readAll(np));
                main.post(() -> share(f, "application/json"));
            } catch (java.io.IOException | RuntimeException e) {
                notMade(e);
            }
        });
    }

    /** One picture of what the frame shows now (the whole picture area when the frame is off). */
    private void shareFrame() {
        float[] r = frameRect != null ? frameRect : areaRect;
        if (r == null) return;
        final String name = (scene.name().isEmpty() ? "scene" : scene.name().replaceAll("[^\\w\\- ]+", "")) + ".png";
        gl.grab(Math.round(r[0]), Math.round(r[1]), Math.round(r[2] - r[0]), Math.round(r[3] - r[1]), bm -> {
            if (bm == null) {
                host.toast(c.getString(com.fadcam.R.string.avatar_sc_export_failed));
                return;
            }
            JoyFolderHome.io().execute(() -> {
                try {
                    java.io.File dir = new java.io.File(c.getCacheDir(), "avatar-share");
                    dir.mkdirs();
                    java.io.File f = new java.io.File(dir, name);
                    com.fadcam.joyfolder.android.WholePicture.png(bm, f);
                    main.post(() -> share(f, "image/png"));
                } catch (java.io.IOException | OutOfMemoryError e) {
                    notMade(e);
                }
            });
        });
    }

    private void share(java.io.File f, String type) {
        try {
            android.net.Uri u = androidx.core.content.FileProvider.getUriForFile(c, c.getPackageName() + ".provider", f);
            android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND).setType(type)
                    .putExtra(android.content.Intent.EXTRA_STREAM, u).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(android.content.Intent.createChooser(send, c.getString(com.fadcam.R.string.avatar_sc_export_title)));
        } catch (RuntimeException e) {
            host.toast(c.getString(com.fadcam.R.string.avatar_sc_export_failed));
        }
    }

    // ── shots ──
    public List<SceneClock.ShotInfo> shots() {
        return clock == null ? new ArrayList<SceneClock.ShotInfo>() : clock.shots(players);
    }

    /** The camera can be taken by hand: Perform, with the frame on. */
    boolean cameraByHand() {
        return scene != null && clock != null && stage == 3 && frameRect != null;
    }

    public String shotLabel() {
        return clock == null ? "" : clock.shotName(players, clock.shot);
    }

    /** Keep the view the camera has now as a shot of this scene. */
    public void keepShot() {
        if (clock == null) return;
        JSONObject s = clock.keepShot("View " + (scene.shots().length() + 1));
        if (s != null) {
            changed();
            host.toast(c.getString(com.fadcam.R.string.avatar_sc_kept, s.optString("name")));
        }
    }

    public void dropShot(String id) {
        if (clock == null) return;
        clock.dropShot(id);
        changed();
    }

    public String shotKey() {
        return clock == null ? "wide" : clock.shot;
    }

    /** Go to a shot (while the one in hand records, the cut is written on the scene's camera lane). */
    public void goShot(String key, double ease) {
        if (clock == null) return;
        TakeRecorder r = host.handRecorder();
        if (clock.goShot(players, key, ease, r.recording() ? r.clock() : Double.NaN)) changed();
    }

    public boolean playingAll() {
        return clock != null && clock.runPlay;
    }

    public boolean anyTake() {
        return !takes.isEmpty() || (host.handRecorder().take() != null && hand != null);
    }

    Map<String, CharacterDoc> docs() {
        return docs;
    }

    void edited() {
        changed();
        rebuild();
    }

    Map<String, Bitmap> pictures() {
        return pictures;
    }

    void setPicture(String id, Bitmap b) {
        pictures.put(id, b);
        gl.addPictures(pictures);
    }

    public void castChanged() {
        loadCast();
    }

    /** The open scene's place in the folder, itself: its path is known once its first save is done, and follows a new name. Null without a scene. */
    public cc.joycreator.avatar.scene.SceneKeep place() {
        return keep;
    }

    /** The open scene's own uid, or null: finds its file when it was left before its first save was done. */
    public String uidNow() {
        return scene == null ? null : scene.doc.optString("uid", null);
    }

    /** Where this scene is kept in the folder (null until its first save); the lobby's door reopens it. */
    public String pathNow() {
        return keep == null ? null : keep.path();
    }

    /** The scene as it is this minute, as the text Studio reads (written when called, off the main thread); null with no scene. */
    public java.util.concurrent.Callable<String> studioText() {
        return studioText(null, false);
    }

    private java.util.concurrent.Callable<String> studioText(Set<String> leaveOut, boolean noSet) {
        final Scene whole = scene;
        if (whole == null) return null;
        final Map<String, JSONObject> read = new LinkedHashMap<>();
        for (Map.Entry<String, CharacterDoc> e : docs.entrySet()) read.put(e.getKey(), e.getValue().json);
        final Map<String, JSONObject> chars = SceneFile.mergeCharacters(read, carriedRaw);
        final Map<String, Take> tk = new HashMap<>(takes);
        final Map<String, JSONObject> vo = new HashMap<>(voices);
        final Map<String, String> pd = new LinkedHashMap<>(pictureData);
        return () -> SceneFile.write(SceneFile.leaving(whole, leaveOut, noSet), tk, vo, chars, pd).toString();
    }

    /** The scene he made is taken back: to the Trash. */
    public void joybotDelete() {
        deleteScene();
    }

    void deleteScene() {
        final cc.joycreator.avatar.scene.SceneKeep k = keep;
        close(true);
        if (k != null) JoyFolderHome.io().execute(() -> {                        // after the save close() asked for: its file, even one made just now
            if (k.path() != null) SceneStore.delete(c, k.path());
            main.post(() -> OWED.remove(k));                                     // (never written: not to be written later)
        });
    }

    /** What the strip shows of the scene: changes when who is in it, who is in hand or its name changes. */
    public String signature() {
        if (scene == null) return "";
        StringBuilder b = new StringBuilder(scene.name()).append('|').append(sel).append('|').append(pathNow()).append('|').append(shotKey());
        for (JSONObject it : scene.cast()) b.append('|').append(it.optString("id")).append(it.optString("name"));
        return b.toString();
    }

    public void setTexture(Bitmap b) {
        gl.setTexture(b);
    }

    /**
     * A small picture of a cast member standing (its tab, its strip card, its row in "In this scene"), or null while it is drawn
     * (off the main thread; {@code ready} runs when it is there) or when the character has none yet.
     */
    Bitmap castPic(String id, Runnable ready) {
        Bitmap pic = thumbs.get(id);
        if (pic != null) return pic;
        final CharacterDoc d = docs.get(id);
        if (ready != null) {                                             // every asker hears when it is there (the tabs ask each frame with none)
            java.util.List<Runnable> w = picWaiters.get(id);
            if (w == null) picWaiters.put(id, w = new ArrayList<>());
            if (!w.contains(ready)) w.add(ready);
        }
        if (d != null && thumbing.add(id)) {
            final String tid = id;
            final long asked = android.os.SystemClock.uptimeMillis();
            ScenePickers.PAINT.execute(() -> {                          // (not the folder thread: a new scene's first save would hold it up)
                final long began = android.os.SystemClock.uptimeMillis();
                final Bitmap bm = SceneTabs.thumb(d, 96);
                main.post(() -> {
                    java.util.List<Runnable> w = picWaiters.remove(tid);
                    android.util.Log.i("SceneHand", "cast picture " + tid + (bm == null ? ": none" : ": drawn") + " (waited " + (began - asked) + " ms, drew in "
                            + (android.os.SystemClock.uptimeMillis() - began) + " ms), telling " + (w == null ? 0 : w.size()));
                    if (bm == null) return;                                 // (none: asked once, as the tabs always did)
                    thumbs.put(tid, bm);
                    if (w != null) for (Runnable r : w) r.run();
                });
            });
        } else if (d == null && ready != null) android.util.Log.i("SceneHand", "cast picture " + id + " asked before its file is in");
        return null;
    }

    private final Map<String, java.util.List<Runnable>> picWaiters = new HashMap<>();

    private Runnable pictureKept;
    private long grabbedAt;
    private float[] picRect;                                           // px: the scene's picture on the glass this frame (the frame, or the whole stage)

    /** {@code r} runs (main thread) when the scene's own picture was kept again (the strip's card and the Set up card show it). */
    public void onPictureKept(Runnable r) {
        pictureKept = r;
    }

    /** After a save: the scene's picture, grabbed off the glass and kept by the file's path (the pilot's scene.thumb). At most every 1.5 s. */
    private void keepPicture(final String path) {
        final float[] r = picRect;
        long now = android.os.SystemClock.uptimeMillis();
        if (path == null || r == null || now - grabbedAt < 1500 || view.getWidth() <= 0) return;
        grabbedAt = now;
        gl.grab(Math.round(r[0]), Math.round(r[1]), Math.round(r[2] - r[0]), Math.round(r[3] - r[1]), b -> {
            if (b == null) return;
            JoyFolderHome.io().execute(() -> {
                SceneThumbs.keep(c, path, b);
                main.post(() -> {
                    if (pictureKept != null) pictureKept.run();
                });
            });
        });
    }

    private Runnable scenesSheet;

    /** The Scenes sheet (the scene's own card in Set up opens it); SceneUi, which knows the folder's scenes, hands it over. */
    public void onScenesSheet(Runnable r) {
        scenesSheet = r;
    }

    void scenesSheet() {
        if (scenesSheet != null) scenesSheet.run();
    }

    public void addCharacterSheet() {
        if (scene != null) new SceneCards(this, c).addCharacter(scene);
    }

    Host host() {
        return host;
    }

    /** A thing's box on the stage, for the cards. */
    double[] boxOf(String id) {
        return boxes.get(id);
    }

    RectF frameRect() {
        return frameRect == null ? null : new RectF(frameRect[0], frameRect[1], frameRect[2], frameRect[3]);
    }
}
