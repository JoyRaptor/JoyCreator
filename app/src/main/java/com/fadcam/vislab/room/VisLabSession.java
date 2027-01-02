package com.fadcam.vislab.room;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.gl.ShaderLib;
import com.fadcam.vislab.model.LookValidator;
import com.fadcam.vislab.model.VisScene;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * The looks VisLab is showing, owned once for the whole app, so the room, Joybot and (later)
 * Studio all change the same thing. Joybot's chat sits on top of the room while he works: the
 * session keeps his change and the room shows it the moment it is back in front.
 *
 * <p>Every public method may be called from any thread; work is done on the main thread (a
 * call from elsewhere waits for it, up to 3 s).</p>
 *
 * <p><b>Undo.</b> One request, one undo (the owner's rule). Each change records a snapshot of
 * what it is about to touch: the looks it changes, which look was on screen, the brand colours
 * and how many looks there were. Changes passed the same non-null {@code group} as the newest
 * snapshot merge into it (the oldest before-state wins), so a Joybot request that picks a look,
 * turns three knobs and sets brand colours undoes in one step. The room's own edits use no
 * group: one gesture, one step.</p>
 *
 * <p><b>Kept.</b> Every look is a plain {@code <Name>.vis.json} in the Joy Creator folder's
 * {@code Supplies/Looks/} (the owner's supplies ruling, 10-16): the built-in looks are copied out
 * on first use; from then on the person's copy is the one used and changed, and the app's original
 * stays as the factory version for "Revert to default". A copy nobody touched follows app
 * updates. Changes are written a moment after they happen (and at once when the room pauses);
 * a look an undo removes goes to the folder's Trash. Nothing is lost to a forgotten save.</p>
 */
public final class VisLabSession {

    /** What a change did, in words Joybot can repeat. */
    public static final class ApplyResult {
        public final boolean ok;
        /** Display name of the look now on screen (null when nothing changed). */
        @Nullable public final String name;
        /** Plain-language notes: what was clamped, dropped or could not be read. */
        @NonNull public final List<String> warnings;

        ApplyResult(boolean ok, @Nullable String name, @NonNull List<String> warnings) {
            this.ok = ok;
            this.name = name;
            this.warnings = Collections.unmodifiableList(warnings);
        }
    }

    /** The room listens while it exists (open, or paused under Joybot's chat). */
    interface Listener {
        void onLook(@NonNull VisScene look, int index);

        /** The list of looks changed (added, removed, renamed, or read from the folder). */
        void onLooks();

        /** Changes reached the folder (a new look now has a file to name). */
        void onKept();

        void onBrand(@Nullable String[] stops);
    }

    /** One undo step: the state of everything a change (or a group of changes) touched. */
    private static final class Snap {
        @Nullable final String group;
        @NonNull final String label;
        final int current;
        @Nullable final String[] brand;
        final int count;
        /** Look index -> its JSON before the change (only the looks touched). */
        final TreeMap<Integer, String> looks = new TreeMap<>();

        Snap(@Nullable String group, @NonNull String label, int current, @Nullable String[] brand, int count) {
            this.group = group;
            this.label = label;
            this.current = current;
            this.brand = brand;
            this.count = count;
        }
    }

    private static final String TAG = "VisLabSession";
    private static final String PREFS = "vislab";
    private static final String PREF_LAST = "last_look";
    private static final String PREF_BRAND = "brand";
    /** + look id: a fingerprint of the factory text last copied out (the "untouched copy" check). */
    private static final String PREF_FACTORY = "factory_";
    private static final long SYNC_DELAY_MS = 800;
    /** A write that failed is tried again after this, doubling up to a minute (audit 10-18 V1). */
    private static final long RETRY_FIRST_MS = 2000, RETRY_MAX_MS = 60_000;
    private long retryMs = RETRY_FIRST_MS;
    private boolean toldFailure;
    /** The damaged look files the person has been told of: path|fingerprint. */
    private static final String PREF_UNREAD = "unread_told";
    private static final int MAX_UNDO = 60;
    private static volatile VisLabSession instance;

    private final Context app;
    private final List<VisScene> looks = new ArrayList<>();
    private int current;
    @Nullable private String[] brand;
    @Nullable private Listener room;
    /** Waiting for the folder's looks (main thread). */
    private final List<Runnable> onLoaded = new ArrayList<>();
    private final ArrayList<Snap> undo = new ArrayList<>(), redo = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Built-in id -> its factory text, exactly as a file holds it. */
    private final Map<String, String> factory = new HashMap<>();
    /** Look id -> the text sent to its file (the main thread's view of what the file holds). */
    private final Map<String, String> sent = new HashMap<>();
    /** Look id -> the name it was last written under (a rename moves the file along). */
    private final Map<String, String> sentName = new HashMap<>();
    /** Look id -> its file. Changed on the folder thread only. */
    private final Map<String, String> files = new ConcurrentHashMap<>();
    /** Look id -> its file, read before the rest of the folder ({@link #readAheadFile}); empty once that is read. */
    private final Map<String, LooksTakeIn.Ahead> ahead = new ConcurrentHashMap<>();
    @Nullable private volatile LookFiles.Home home;
    /** The person's own parts (layers saved out of looks), newest first. Main thread. */
    private final List<com.fadcam.vislab.model.VisPart> parts = new ArrayList<>();
    /** Looks that came in Joy packs: id -> their text as the pack has it (PACK-1). Main thread. */
    private final Map<String, String> packText = new HashMap<>();
    /** Pack look id -> its pack's name. Main thread. */
    private final Map<String, String> packOf = new HashMap<>();
    /** Parts that came in Joy packs, in pack order. Main thread. */
    private List<PackLooks.Part> packParts = new ArrayList<>();
    private boolean loaded;
    /**
     * False in an export's process: it reads the looks and leaves the folder to the app. The first export on a new phone
     * had both copy the built-in looks out at once, and the Library filled with "Living Veins 2" and 43 more.
     */
    private final boolean writes;
    private final Runnable syncSoon = this::sync;

    private VisLabSession(@NonNull Context c) {
        app = c.getApplicationContext();
        writes = com.fadcam.utils.AppProcess.isMain(app);
        for (VisScene s : VisLab.get(app).builtInLooks()) {
            looks.add(s.copy());
            factory.put(s.id(), fileText(s));
        }
        String last = prefs().getString(PREF_LAST, null);
        for (int i = 0; i < looks.size(); i++) if (looks.get(i).id().equals(last)) current = i;
        String b = prefs().getString(PREF_BRAND, null);
        if (b != null) {
            String[] stops = b.split(",");
            if (stops.length == 5) brand = stops;
        }
        load();
    }

    @NonNull
    public static VisLabSession get(@NonNull Context c) {
        VisLabSession s = instance;
        if (s != null) return s;
        synchronized (VisLabSession.class) {
            if (instance == null) instance = onMain(() -> new VisLabSession(c));
            return instance;
        }
    }

    // ------------------------------------------------------------------ reading

    /** A copy of the look on screen (joy.vis/1 JSON), or null when there are no looks. */
    @Nullable
    public String currentLookJson() {
        return onMain(() -> looks.isEmpty() ? null : looks.get(current).toJson());
    }

    @NonNull
    public List<String> lookIds() {
        return onMain(() -> {
            List<String> ids = new ArrayList<>();
            for (VisScene s : looks) ids.add(s.id());
            return ids;
        });
    }

    /** Display names in the same order as {@link #lookIds()}. */
    @NonNull
    public List<String> lookNames() {
        return onMain(() -> {
            List<String> n = new ArrayList<>();
            for (VisScene s : looks) n.add(s.name());
            return n;
        });
    }

    /**
     * The looks a film's hand-over file brought (the export process): id to JSON, null for one that was gone. That process
     * read the folder once and may live on through many films, so its own list is as old as its first one.
     */
    private volatile Map<String, String> carried = Collections.emptyMap();

    /** Until the next film, these looks are drawn as given here ({@link com.fadcam.vislab.studio.LooksCarried}). */
    public void carry(@NonNull Map<String, String> looks) {
        carried = looks;
    }

    @Nullable
    public String lookJson(@NonNull String id) {
        Map<String, String> c = carried;
        if (c.containsKey(id)) return c.get(id);
        return onMain(() -> {
            int i = indexOf(id);
            return i < 0 ? null : looks.get(i).toJson();
        });
    }

    /** True once the person's folder has been read (their own looks are in the list). */
    public boolean isLoaded() {
        return onMain(() -> loaded);
    }

    /** The knob registry (types.json) as shipped. */
    @NonNull
    public String typesJson() {
        try {
            return ShaderLib.readAll(app.getAssets().open("vislab/types.json"));
        } catch (IOException e) {
            return "{}";
        }
    }

    /** True while the VisLab room exists (on screen, or under Joybot's chat). */
    public boolean isRoomOpen() {
        return onMain(() -> room != null);
    }

    @Nullable
    public String[] brand() {
        return onMain(() -> brand);
    }

    /**
     * True for a look that ships with the app or came in a Joy pack: it has an original to go back to, and is
     * reverted, never deleted.
     */
    public boolean isBuiltIn(@NonNull String id) {
        return onMain(() -> factory.containsKey(id) || packText.containsKey(id));
    }

    /** The name of the Joy pack look {@code id} came in, or null for the app's own looks and the person's. */
    @Nullable
    public String packOf(@NonNull String id) {
        return onMain(() -> packOf.get(id));
    }

    /** True for a built-in look that has been changed from its factory version. */
    public boolean isCustomised(@NonNull String id) {
        return onMain(() -> {
            int i = indexOf(id);
            String f = factory.containsKey(id) ? factory.get(id) : packText.get(id);
            return i >= 0 && f != null && !f.equals(fileText(looks.get(i)));
        });
    }

    /**
     * Where the look is kept, as the person would find it: "Supplies/Looks/Sound City.vis.json"
     * inside the Joy Creator folder. Null until it has been written (a moment after a change).
     */
    @Nullable
    public String lookFile(@NonNull String id) {
        LooksTakeIn.Ahead a = ahead.get(id);
        return a != null ? a.rel : files.get(id);
    }

    // ------------------------------------------------------------------ changing

    @NonNull
    public ApplyResult pickLook(@NonNull String id, @NonNull String undoLabel) {
        return pickLook(id, undoLabel, null);
    }

    /** Show look {@code id}. Changes sharing a non-null {@code group} undo as one step. */
    @NonNull
    public ApplyResult pickLook(@NonNull String id, @NonNull String undoLabel, @Nullable String group) {
        return onMain(() -> {
            int i = indexOf(id);
            if (i < 0) return new ApplyResult(false, null, Collections.singletonList("There is no look called \"" + id + "\"."));
            remember(group, undoLabel);
            show(i);
            return new ApplyResult(true, looks.get(i).name(), new ArrayList<>());
        });
    }

    @NonNull
    public ApplyResult apply(@NonNull String lookJson, @NonNull String undoLabel) {
        return apply(lookJson, undoLabel, null);
    }

    /**
     * Put a whole look on screen. A look whose id matches one in the list replaces it; a new id
     * is added. The look is validated first; the warnings say what was fixed. Changes sharing
     * a non-null {@code group} undo as one step.
     */
    @NonNull
    public ApplyResult apply(@NonNull String lookJson, @NonNull String undoLabel, @Nullable String group) {
        return onMain(() -> {
            JsonObject o;
            try {
                o = JsonParser.parseString(lookJson).getAsJsonObject();
            } catch (RuntimeException e) {
                return new ApplyResult(false, null, Collections.singletonList("That look is not readable JSON."));
            }
            List<String> warnings = LookValidator.fix(o, VisLab.get(app).types());
            VisScene s = new VisScene(o);
            int i = indexOf(s.id());
            if (i >= 0) {
                remember(group, undoLabel, i);
                looks.set(i, s);
            } else {
                remember(group, undoLabel);
                looks.add(s);
                i = looks.size() - 1;
            }
            changedList();
            show(i);
            return new ApplyResult(true, s.name(), warnings);
        });
    }

    public void setBrand(@Nullable String[] fiveHex) {
        setBrand(fiveHex, "Brand colours", null);
    }

    /** Brand lock: every look in these five colours (null = each look's own). An undo step. */
    public void setBrand(@Nullable String[] fiveHex, @NonNull String undoLabel, @Nullable String group) {
        onMain(() -> {
            String[] ok = null;
            if (fiveHex != null && fiveHex.length >= 5) {
                ok = new String[5];
                for (int i = 0; i < 5; i++) ok[i] = LookValidator.isColour(fiveHex[i]) ? fiveHex[i] : "#808080";
            }
            remember(group, undoLabel);
            brand = ok;
            keepBrand();
            if (room != null) room.onBrand(brand);
            return null;
        });
    }

    /**
     * Put the factory version of built-in look {@code id} back, replacing every change made to it.
     * An undo step, so the way back has a way back.
     */
    @NonNull
    public ApplyResult revertToDefault(@NonNull String id, @NonNull String undoLabel, @Nullable String group) {
        return onMain(() -> {
            int i = indexOf(id);
            VisScene f = VisLab.get(app).builtIn(id);
            if (f == null && packText.containsKey(id)) {
                f = new VisScene(JsonParser.parseString(packText.get(id)).getAsJsonObject());   // the pack's own version
            }
            if (i < 0 || f == null) return fail("\"" + id + "\" has no factory version: it was made here.");
            remember(group, undoLabel, i);
            looks.set(i, f.copy());
            changedList();
            show(i);
            return new ApplyResult(true, f.name(), new ArrayList<>());
        });
    }

    /**
     * A new, empty look to build from nothing (owner, 10-18: "build a scene from the ground up"):
     * no layers, black, the Joy colours, named "My look", "My look 2"... Shown. An undo step.
     */
    @NonNull
    public ApplyResult newLook(@NonNull String undoLabel, @Nullable String group) {
        return onMain(() -> {
            // One that nothing was put in yet is still the empty look asked for: no "My look 2" beside it.
            for (int k = 0; k < looks.size(); k++) if (BlankLook.is(looks.get(k).json())) {
                show(k);
                return new ApplyResult(true, looks.get(k).name(), new ArrayList<>());
            }
            String name = BlankLook.NAME;
            for (int n = 2; hasName(name); n++) name = BlankLook.NAME + " " + n;
            JsonObject o = BlankLook.make(freeId(name), name);
            remember(group, undoLabel);
            looks.add(new VisScene(o));
            changedList();
            show(looks.size() - 1);
            return new ApplyResult(true, name, new ArrayList<>());
        });
    }

    private boolean hasName(@NonNull String name) {
        for (VisScene s : looks) if (s.name().equalsIgnoreCase(name)) return true;
        return false;
    }

    /** The person's own parts, newest first (empty until the folder has been read). */
    @NonNull
    List<com.fadcam.vislab.model.VisPart> parts() {
        return parts;
    }

    /** Parts that came in Joy packs, each with its pack's name (empty until the folder has been read). */
    @NonNull
    List<PackLooks.Part> packParts() {
        return packParts;
    }

    /**
     * Save {@code layer} as one of the person's parts: a file beside the looks, offered first on
     * every look's parts shelf. Its colours go with it (the look's, when it has none of its own).
     */
    public void savePart(@NonNull JsonObject layer, @NonNull String name, @NonNull VisScene from) {
        JsonObject l = layer.deepCopy();
        String[] pal = from.palette();
        if (!l.has("palette") && pal != null) {
            JsonArray a = new JsonArray();
            for (String hex : pal) a.add(hex);
            l.add("palette", a);
        }
        com.fadcam.vislab.model.VisPart part = new com.fadcam.vislab.model.VisPart(name, from.name(), l);
        parts.add(0, part);
        writePartWithRetry(name, part.toJson(), 0);
    }

    /** The names on the parts shelf: the person's own, then their packs'. Any thread. */
    @NonNull
    public List<com.fadcam.vislab.model.VisPart> shelf() {
        return onMain(() -> {
            List<com.fadcam.vislab.model.VisPart> l = new ArrayList<>(parts);
            for (PackLooks.Part p : packParts) l.add(p.part);
            return l;
        });
    }

    /** Joybot saves a part (R-MS1): the file it is kept in. Off the main thread. */
    @NonNull
    public String keepPart(@NonNull JsonObject layer, @NonNull String name, @NonNull String from) throws Exception {
        com.fadcam.vislab.model.VisPart part = new com.fadcam.vislab.model.VisPart(name, from, layer.deepCopy());
        String rel = JoyFolderHome.io().submit(() -> {
            LookFiles.Home h = keptHome();
            String at = LookFiles.writePart(h, name, part.toJson());
            LookFiles.saveIndex(h);
            return at;
        }).get();
        onMain(() -> {
            parts.add(0, part);
            if (room != null) room.onLooks();
            return null;
        });
        return rel;
    }

    /** Whether the part's file is there still. Off the main thread. */
    public boolean hasPart(@NonNull String rel) throws Exception {
        return JoyFolderHome.io().submit(() -> keptHome().fs.stat(rel) != null).get();
    }

    /** The part he saved goes again. Off the main thread. */
    public void dropPart(@NonNull String rel, @NonNull String name) throws Exception {
        JoyFolderHome.io().submit(() -> {
            LookFiles.Home h = keptHome();
            if (h.folder != null) h.folder.trash(rel, System.currentTimeMillis());
            else h.fs.delete(rel);
            LookFiles.saveIndex(h);
            return null;
        }).get();
        onMain(() -> {
            for (int i = 0; i < parts.size(); i++) if (parts.get(i).name.equals(name)) { parts.remove(i); break; }
            if (room != null) room.onLooks();
            return null;
        });
    }

    /** A part that would not write is tried again a few times and the person is told once. */
    private void writePartWithRetry(@NonNull String name, @NonNull String text, int attempt) {
        JoyFolderHome.io().execute(() -> {
            LookFiles.Home h = keptHome();
            try {
                LookFiles.writePart(h, name, text);
                LookFiles.saveIndex(h);
            } catch (IOException | RuntimeException e) {
                // Used to be log-only: the part showed on the shelf this session and was gone
                // after a restart, with no word to the person (SAFE-1 second pass).
                FLog.w(TAG, "Couldn't save the part " + name + " (try " + (attempt + 1) + ")", e);
                if (attempt == 0) {
                    main.post(() -> android.widget.Toast.makeText(app,
                            app.getString(com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e, app.getFilesDir()) ? com.fadcam.R.string.vl_save_failed_full : com.fadcam.R.string.vl_save_failed),
                            android.widget.Toast.LENGTH_LONG).show());
                }
                if (attempt < PART_RETRIES) {
                    long wait = Math.min(RETRY_MAX_MS, RETRY_FIRST_MS << attempt);
                    main.postDelayed(() -> writePartWithRetry(name, text, attempt + 1), wait);
                }
            }
        });
    }

    /** How many times a part that would not write is tried again (2 s, 4 s, ... up to a minute). */
    private static final int PART_RETRIES = 6;

    /** Copy the look on screen under a new name, and show the copy. An undo step. */
    @NonNull
    public ApplyResult duplicate(@NonNull String newName, @NonNull String undoLabel, @Nullable String group) {
        return onMain(() -> {
            if (looks.isEmpty()) return fail("There is no look to copy.");
            VisScene c = looks.get(current).copy();
            String name = newName.trim().isEmpty() ? looks.get(current).name() + " copy" : newName.trim();
            c.json().addProperty("id", freeId(name));
            c.json().addProperty("name", name);
            remember(group, undoLabel);
            looks.add(c);
            changedList();
            show(looks.size() - 1);
            return new ApplyResult(true, name, new ArrayList<>());
        });
    }

    /** Give look {@code id} a new name (its file follows). An undo step. */
    @NonNull
    public ApplyResult rename(@NonNull String id, @NonNull String newName, @NonNull String undoLabel, @Nullable String group) {
        return onMain(() -> {
            int i = indexOf(id);
            String name = newName.trim();
            if (i < 0) return fail("There is no look called \"" + id + "\".");
            if (name.isEmpty()) return fail("A look needs a name.");
            remember(group, undoLabel, i);
            VisScene s = looks.get(i).copy();
            s.json().addProperty("name", name);
            looks.set(i, s);
            changedList();
            show(i);
            return new ApplyResult(true, name, new ArrayList<>());
        });
    }

    /**
     * Remove a look the person made; its file goes to the folder's Trash. Built-in looks can only
     * be reverted, never removed. An undo step: undo brings it back.
     */
    @NonNull
    public ApplyResult deleteLook(@NonNull String id, @NonNull String undoLabel, @Nullable String group) {
        return onMain(() -> {
            int i = indexOf(id);
            if (i < 0) return fail("There is no look called \"" + id + "\".");
            if (factory.containsKey(id)) return fail("Built-in looks can be reverted to default, not deleted.");
            if (packOf.containsKey(id)) {
                return fail("Looks from the " + packOf.get(id) + " pack can be put back as they came, not deleted. "
                        + "Removing the pack takes them away.");
            }
            if (looks.size() <= 1) return fail("The last look stays.");
            // Snapshot every look from i on: removing shifts them, and undo puts them all back.
            int[] touched = new int[looks.size() - i];
            for (int k = 0; k < touched.length; k++) touched[k] = i + k;
            remember(group, undoLabel, touched);
            String name = looks.get(i).name();
            looks.remove(i);
            changedList();
            show(Math.min(i, looks.size() - 1));
            return new ApplyResult(true, name, new ArrayList<>());
        });
    }

    /**
     * A Joy pack was just installed: offer its looks and parts now, without waiting for the next start. Looks
     * already on the list stay as they are (the person's copy wins); only new ones join, after the rest.
     */
    public static void packsChanged(@NonNull Context c) {
        VisLabSession s = instance;
        if (s == null) return;   // read with everything else when VisLab first opens
        Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            LookFiles.Home h = LookFiles.home(app);
            if (h.folder == null) return;
            com.fadcam.vislab.packs.PackElements.get(app).reload(h.fs);   // W1-P038: its elements (off until turned on)
            java.util.Set<String> taken = new HashSet<>(s.factory.keySet());   // read-only after construction
            PackLooks.Read packs = PackLooks.read(h.fs, taken, VisLab.get(app).types());
            s.main.post(() -> {
                if (!s.loaded) return;   // the first read has not finished: it reads the packs itself
                s.packParts = PackLooks.unmodifiable(packs.parts);
                boolean added = false;
                for (Map.Entry<String, VisScene> e : packs.looks.entrySet()) {
                    String id = e.getKey();
                    if (s.packText.containsKey(id) || s.indexOf(id) >= 0) continue;
                    s.packText.put(id, fileText(e.getValue()));
                    s.packOf.put(id, packs.packOf.get(id));
                    s.sent.put(id, s.packText.get(id));
                    s.sentName.put(id, e.getValue().name());
                    s.looks.add(e.getValue());
                    added = true;
                }
                if (!added) return;
                // Undo steps restore the list's length: start clean, or one would drop the new looks.
                s.undo.clear();
                s.redo.clear();
                if (s.room != null) s.room.onLooks();
            });
        });
    }

    /** Write any pending change now (the room is pausing; the app may be closed). */
    public void flush() {
        onMain(() -> {
            main.removeCallbacks(syncSoon);
            sync();
            return null;
        });
    }

    public boolean undo() {
        return onMain(() -> step(undo, redo));
    }

    public boolean redo() {
        return onMain(() -> step(redo, undo));
    }

    /** Joybot's "undo that": one press of the room's own button; what it took back (or put back), "" when it has no name, null when there was nothing. */
    @Nullable
    public String undoSaying(boolean again, @NonNull com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate) {
        return onMain(() -> {
            ArrayList<Snap> from = again ? redo : undo;
            if (from.isEmpty()) return null;
            Snap top = from.get(from.size() - 1);
            String label = top.label;
            if (!gate.may(top, top.group != null && top.group.startsWith("joybot:"), label)) return null;
            boolean did = again ? step(redo, undo) : step(undo, redo);
            return did ? label == null ? "" : label : null;
        });
    }

    /** What the next undo would undo, for a hover label ("Undo: Height"); null when nothing. */
    @Nullable
    public String undoLabel() {
        return onMain(() -> undo.isEmpty() ? null : undo.get(undo.size() - 1).label);
    }

    // ------------------------------------------------------------------ room side (main thread)

    /**
     * Run {@code r} on the main thread once the person's folder has been read (at once if it has):
     * a host that starts early (the floating visualiser on a cold start) can then pick the look
     * the person chose, which may be one of their own (audit 10-18 V9).
     */
    public void whenLoaded(@NonNull Runnable r) {
        onMain(() -> {
            if (loaded) main.post(r);
            else onLoaded.add(r);
            return null;
        });
    }

    /**
     * DR2-c (12-11): the room was opened for one of the person's look files (a Library or lobby card) before the
     * folder has been read. That read first copies every built-in look out, which on a fresh folder took minutes on
     * an emulator and seconds on a phone, and all that time the room showed the first built-in look instead of the
     * one tapped. So that one file is read now and joins the list at once; the full read later replaces it with the
     * same look (or keeps this one, when it has been changed by then: {@link LooksTakeIn}), and nothing is written
     * before then (sync waits for the full read). {@code then} runs on the main thread either way.
     */
    public void readAheadFile(@NonNull String rel, @NonNull Runnable then) {
        // Its own thread, NOT JoyFolderHome.io(): that one thread is busy with the full read (it queued behind it and
        // gained nothing; emulator run 48875297083). Reading one file beside it is safe: nothing is written yet.
        new Thread(() -> {
            VisScene got = null;
            try {
                LookFiles.Home h = LookFiles.home(app);
                JsonObject o = JsonParser.parseString(LookFiles.readText(h, rel)).getAsJsonObject();
                if (!o.has("id") || !o.get("id").isJsonPrimitive()) {
                    String file = rel.substring(rel.lastIndexOf('/') + 1);
                    o.addProperty("id", slug(file.substring(0, file.length() - LookFiles.ENDING.length())));
                }
                LookValidator.fix(o, VisLab.get(app).types());
                got = new VisScene(o);
            } catch (IOException | RuntimeException e) {
                FLog.w(TAG, "Couldn't read " + rel + " ahead of the folder", e);
            }
            final VisScene look = got;
            main.post(() -> {
                if (look != null && !loaded && indexOf(look.id()) < 0) {
                    looks.add(look);
                    ahead.put(look.id(), new LooksTakeIn.Ahead(rel, fileText(look)));
                    FLog.i(TAG, "read ahead: " + rel + " (the folder is still being read)");
                }
                then.run();
            });
        }, "vislab-read-ahead").start();
    }

    /** A room going away. One opened since keeps its place: the older one may close after the newer is up. */
    void unbind(@NonNull Listener l) {
        if (room == l) room = null;
    }

    /** The room while it exists; on the main thread. */
    @Nullable
    VisLabActivity roomNow() { return room instanceof VisLabActivity ? (VisLabActivity) room : null; }

    void bind(@Nullable Listener l) {
        room = l;
        if (l != null && !looks.isEmpty()) {
            l.onLook(looks.get(current), current);
            l.onBrand(brand);
        }
    }

    @NonNull
    List<VisScene> looks() {
        return looks;
    }

    int current() {
        return current;
    }

    /** The room picked a look (strip or swipe). Browsing is not an undo step. */
    void roomPicked(int i) {
        if (looks.isEmpty()) return;
        current = ((i % looks.size()) + looks.size()) % looks.size();
        prefs().edit().putString(PREF_LAST, looks.get(current).id()).apply();
    }

    /** The room is about to change the current look by hand: one gesture, one undo step. */
    void roomWillEdit(@NonNull String label) {
        if (looks.isEmpty()) return;
        remember(null, label, current);
    }

    void roomBrand(@Nullable String[] stops) {
        remember(null, "Brand colours");
        brand = stops;
        keepBrand();
    }

    /** The room changed the current look's tree in place: keep it. */
    void roomEdited() {
        changed();
    }

    // ------------------------------------------------------------------ internals

    /** Record the before-state of a change that is about to touch {@code touched} looks. */
    private void remember(@Nullable String group, @NonNull String label, int... touched) {
        Snap top = undo.isEmpty() ? null : undo.get(undo.size() - 1);
        Snap s;
        if (group != null && top != null && group.equals(top.group)) {
            s = top;   // same request: keep the oldest before-state, add what is newly touched
        } else {
            s = new Snap(group, label, current, brand, looks.size());
            undo.add(s);
            if (undo.size() > MAX_UNDO) undo.remove(0);
        }
        for (int i : touched) {
            if (i >= 0 && i < looks.size() && !s.looks.containsKey(i)) s.looks.put(i, looks.get(i).toJson());
        }
        redo.clear();
    }

    /** Undo or redo: restore {@code from}'s newest snapshot, pushing the state it replaces onto {@code to}. */
    private boolean step(@NonNull ArrayList<Snap> from, @NonNull ArrayList<Snap> to) {
        if (from.isEmpty()) return false;
        Snap s = from.remove(from.size() - 1);
        Snap back = new Snap(s.group, s.label, current, brand, looks.size());
        for (Integer i : s.looks.keySet()) {
            if (i < looks.size()) back.looks.put(i, looks.get(i).toJson());
        }
        // Looks that the restore drops (added after the snapshot) go into the opposite step,
        // so redo can bring them back.
        for (int i = s.count; i < looks.size(); i++) back.looks.put(i, looks.get(i).toJson());
        while (looks.size() > s.count) looks.remove(looks.size() - 1);
        for (Map.Entry<Integer, String> e : s.looks.entrySet()) {
            int i = e.getKey();
            VisScene restored = VisScene.parse(e.getValue());
            if (i < looks.size()) looks.set(i, restored);
            else if (i == looks.size()) looks.add(restored);
        }
        to.add(back);
        brand = s.brand;
        keepBrand();
        changedList();
        if (room != null) room.onBrand(brand);
        show(Math.max(0, Math.min(s.current, looks.size() - 1)));
        return true;
    }

    private void show(int i) {
        if (looks.isEmpty()) return;
        current = i;
        prefs().edit().putString(PREF_LAST, looks.get(i).id()).apply();
        if (room != null) room.onLook(looks.get(i), i);
    }

    @NonNull
    private static ApplyResult fail(@NonNull String why) {
        return new ApplyResult(false, null, Collections.singletonList(why));
    }

    // ------------------------------------------------------------------ keeping (the folder)

    /** A look as its file holds it: pretty JSON, so it reads and hand-edits well. */
    @NonNull
    static String fileText(@NonNull VisScene s) {
        return LooksTakeIn.text(s);
    }

    /** Something about the looks changed: write it soon. */
    private void changed() {
        main.removeCallbacks(syncSoon);
        main.postDelayed(syncSoon, SYNC_DELAY_MS);
    }

    /** Looks were added, removed or renamed: tell the room, and write soon. */
    private void changedList() {
        changed();
        // A removal (delete, or undoing an add) can leave the position one past the end; the room
        // reads the current look as soon as it hears.
        current = Math.max(0, Math.min(current, looks.size() - 1));
        if (room != null) room.onLooks();
    }

    private void keepBrand() {
        prefs().edit().putString(PREF_BRAND, brand == null ? null : String.join(",", brand)).apply();
    }

    /** An id for a new look from its name: "Calm Ocean" -> "calm-ocean", then "calm-ocean-2"... */
    @NonNull
    private String freeId(@NonNull String name) {
        String base = slug(name);
        String id = base;
        for (int n = 2; indexOf(id) >= 0; n++) id = base + "-" + n;
        return id;
    }

    @NonNull
    private static String slug(@NonNull String s) {
        return LooksTakeIn.slug(s);
    }

    /** One look to write, as the main thread saw it when it asked. */
    private static final class Job {
        final String id, name, text;
        @Nullable final String oldName, factoryText;

        Job(String id, String name, @Nullable String oldName, String text, @Nullable String factoryText) {
            this.id = id;
            this.name = name;
            this.oldName = oldName;
            this.text = text;
            this.factoryText = factoryText;
        }
    }

    /** Send every look whose text differs from its file to be written; trash files of looks gone. */
    private void sync() {
        if (!loaded || !writes) return;   // the read of the folder syncs when it is done
        List<Job> jobs = new ArrayList<>();
        Set<String> alive = new HashSet<>();
        List<String> unkept = new ArrayList<>();   // pack looks back as the pack has them: no copy of the person's
        for (VisScene s : looks) {
            String id = s.id();
            if (!alive.add(id)) continue;
            String text = fileText(s);
            if (text.equals(sent.get(id))) continue;
            String oldName = sentName.get(id);
            sent.put(id, text);
            sentName.put(id, s.name());
            if (text.equals(packText.get(id))) {
                unkept.add(id);
                continue;
            }
            jobs.add(new Job(id, s.name(), oldName, text, factory.get(id)));
        }
        List<String> gone = new ArrayList<>();
        for (String id : new ArrayList<>(sent.keySet())) {
            if (alive.contains(id)) continue;
            gone.add(id);
            sent.remove(id);
            sentName.remove(id);
        }
        if (jobs.isEmpty() && gone.isEmpty() && unkept.isEmpty()) return;
        JoyFolderHome.io().execute(() -> write(jobs, gone, unkept));
    }

    /**
     * Folder thread: where looks are kept RIGHT NOW. The person can change their Joy Creator folder
     * (or lose it for a while and get it back) while the app runs; the place looks were read from at
     * start-up must not stay the place they are written to (work-loss audit F7). When the place has
     * changed: the old files no longer mean anything, looks made while the folder was out of reach
     * come home, and every look is sent again so the new folder holds them all.
     */
    @Nullable
    private LookFiles.Home keptHome() {
        LookFiles.Home now = LookFiles.home(app);
        LookFiles.Home was = home;
        if (was == null) return now;   // not read yet: load() decides
        if (was.same(now)) return was;
        home = now;
        files.clear();
        if (now.folder != null) {
            try {
                int came = LookFiles.bringHome(LookFiles.fallbackHome(app), now,
                        f -> untouchedBuiltIn(f.text, factory, prefs()));
                if (came > 0) FLog.i(TAG, came + " look(s) made while the folder was out of reach are now in it");
            } catch (RuntimeException e) {
                FLog.w(TAG, "Couldn't bring looks into the changed folder yet", e);
            }
        }
        FLog.i(TAG, "The Joy Creator folder changed: keeping looks in the new place");
        main.post(() -> {
            sent.clear();
            sentName.clear();
            for (VisScene s : looks) sentName.put(s.id(), s.name());
            sync();
        });
        return now;
    }

    /**
     * Folder thread: do the writes {@link #sync} asked for, in order. A write or trash that fails
     * is NOT counted as kept: the main thread forgets it was sent (unless a newer edit replaced it)
     * and tries again later, and the person hears once (audit 10-18 V1: it was acknowledged before
     * the disk was touched, so a failed save was never retried and the old file won on restart).
     */
    private void write(@NonNull List<Job> jobs, @NonNull List<String> gone, @NonNull List<String> unkept) {
        LookFiles.Home h = keptHome();
        if (h == null) return;
        SharedPreferences.Editor ed = prefs().edit();
        List<Job> failed = new ArrayList<>();
        boolean[] full = {false};
        Map<String, String> failedGone = new HashMap<>();   // id -> file still to trash
        for (String id : gone) {
            String rel = files.remove(id);
            if (rel != null && !LookFiles.trash(h, rel)) failedGone.put(id, rel);
        }
        // A pack look put back as the pack has it: the person's copy goes to the Trash (restorable there), so the
        // pack's own version, and any update to it, is the one used again.
        Map<String, String> failedUnkept = new HashMap<>();
        java.util.Set<String> builtIn = BuiltInFiles.read(prefs());
        if (builtIn == null) builtIn = new java.util.HashSet<>();
        for (String id : unkept) {
            String rel = files.remove(id);
            if (rel != null && !LookFiles.trash(h, rel)) failedUnkept.put(id, rel);
        }
        for (Job j : jobs) {
            String rel = files.get(j.id);
            try {
                if (rel == null) {
                    // After a change of folder: a look the new folder already holds is adopted, not doubled.
                    String have = LookFiles.fileHolding(h, j.text);
                    if (have != null) {
                        files.put(j.id, have);
                        BuiltInFiles.note(builtIn, have, j.text, j.factoryText);
                        if (j.factoryText != null && j.factoryText.equals(j.text)) ed.putString(PREF_FACTORY + j.id, fingerprint(j.text));
                        continue;
                    }
                }
                if (rel != null && j.oldName != null && !j.oldName.equals(j.name)) {
                    rel = LookFiles.follow(h, rel, j.oldName, j.name);
                }
                // W1-P086: the look's sprite pictures go into the folder beside it, so a new phone brings them back.
                String out = h.folder != null ? LookPictures.carry(h.fs, h.dir, j.name, j.text) : j.text;
                String kept = LookFiles.write(h, rel, j.name, out);
                files.put(j.id, kept);
                BuiltInFiles.note(builtIn, kept, out, j.factoryText);
                // A copy that is exactly the factory text is untouched: it may follow app updates.
                if (j.factoryText != null && j.factoryText.equals(j.text)) ed.putString(PREF_FACTORY + j.id, fingerprint(j.text));
                else ed.remove(PREF_FACTORY + j.id);
            } catch (IOException | RuntimeException e) {
                FLog.w(TAG, "Couldn't keep look " + j.id, e);
                full[0] |= com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e, app.getFilesDir());
                failed.add(j);
            }
        }
        BuiltInFiles.write(ed, builtIn);
        ed.apply();
        LookFiles.saveIndex(h);
        main.post(() -> {
            for (Map.Entry<String, String> u : failedUnkept.entrySet()) {
                files.put(u.getKey(), u.getValue());   // still there: the next sync tries again
                sent.remove(u.getKey());
            }
            if (failed.isEmpty() && failedGone.isEmpty() && failedUnkept.isEmpty()) {
                retryMs = RETRY_FIRST_MS;
                toldFailure = false;
                if (room != null) room.onKept();
                return;
            }
            for (Job j : failed) {
                // Only if no newer edit was sent since: then this text is still what must be kept.
                if (j.text.equals(sent.get(j.id))) {
                    sent.remove(j.id);
                    if (j.oldName != null) sentName.put(j.id, j.oldName);
                    else sentName.remove(j.id);
                }
            }
            for (Map.Entry<String, String> g : failedGone.entrySet()) {
                // Still gone (not brought back by undo): remember it so the next sync trashes it again.
                if (indexOf(g.getKey()) < 0 && !sent.containsKey(g.getKey())) {
                    files.put(g.getKey(), g.getValue());
                    sent.put(g.getKey(), "");
                }
            }
            if (!toldFailure) {
                toldFailure = true;
                JoyToast.error(app, app.getString(full[0] ? com.fadcam.R.string.vl_save_failed_full : com.fadcam.R.string.vl_save_failed),
                        android.widget.Toast.LENGTH_LONG).show();
            }
            main.removeCallbacks(syncSoon);
            main.postDelayed(syncSoon, retryMs);
            retryMs = Math.min(RETRY_MAX_MS, retryMs * 2);
        });
    }

    /**
     * Read the person's looks (folder thread), once. A built-in look with a file uses the file
     * (the person's copy wins) unless that file is an untouched copy of an older factory version,
     * which is refreshed. A built-in with no file is copied out. Any other file is one of the
     * person's own looks. Then the main thread takes it all in.
     */
    private void load() {
        final Map<String, String> factoryCopy = new LinkedHashMap<>(factory);
        final Map<String, String> names = new HashMap<>();
        for (VisScene s : looks) names.put(s.id(), s.name());
        JoyFolderHome.io().execute(() -> {
            LookFiles.Home h = LookFiles.home(app);
            home = h;
            // Pack elements that are on join the registry before any look is read, so a look that uses one keeps
            // and draws it from the first frame, in the room and in a Studio export alike (W1-P038).
            if (h.folder != null) com.fadcam.vislab.packs.PackElements.get(app).reload(h.fs);
            SharedPreferences p = prefs();
            // Looks made on a day the Joy Creator folder was out of reach come home first, so the
            // read below finds them (LookFiles.bringHome).
            if (h.folder != null && writes) {
                int came = LookFiles.bringHome(LookFiles.fallbackHome(app), h,
                        f -> untouchedBuiltIn(f.text, factoryCopy, p));
                if (came > 0) FLog.i(TAG, came + " look(s) made while the folder was out of reach are now in it");
            }
            SharedPreferences.Editor ed = p.edit();
            Map<String, VisScene> mine = new LinkedHashMap<>();   // id -> look read from a file
            Map<String, String> text = new HashMap<>();            // id -> that file's text
            Map<String, String> rels = new HashMap<>();            // id -> that file
            java.util.Set<String> builtIn = new java.util.HashSet<>();   // files that are nobody's own work
            java.util.Set<String> unread = new java.util.HashSet<>();     // damaged files: named to the person, once each
            for (LookFiles.Found f : LookFiles.readAll(h)) {
                try {
                    JsonObject o = JsonParser.parseString(f.text).getAsJsonObject();
                    if (!o.has("id") || !o.get("id").isJsonPrimitive()) {
                        String file = f.rel.substring(f.rel.lastIndexOf('/') + 1);
                        o.addProperty("id", slug(file.substring(0, file.length() - LookFiles.ENDING.length())));
                    }
                    // W1-P086: on a new phone (or after a reinstall) a sheet picture the app no longer holds comes
                    // back from the folder's copy beside the look.
                    if (h.folder != null) {
                        LookPictures.restore(h.fs, h.dir, o, new java.io.File(app.getFilesDir(), SheetCopies.FOLDER));
                    }
                    List<String> notes = LookValidator.fix(o, VisLab.get(app).types());
                    if (!notes.isEmpty()) FLog.w(TAG, f.rel + ": " + String.join("; ", notes));
                    String id = o.get("id").getAsString();
                    String base = id;
                    for (int n = 2; mine.containsKey(id); n++) id = base + "-" + n;   // a copied file
                    o.addProperty("id", id);
                    mine.put(id, new VisScene(o));
                    text.put(id, f.text);
                    files.put(id, f.rel);
                    rels.put(id, f.rel);
                    BuiltInFiles.note(builtIn, f.rel, f.text, factoryCopy.get(id));
                } catch (RuntimeException e) {
                    FLog.w(TAG, "Skipped " + f.rel + ": not a readable look (" + e.getMessage() + ")");
                    unread.add(f.rel + "|" + fingerprint(f.text));
                }
            }
            // An untouched built-in look the app has since renamed: its file follows first, so a look that now has
            // that name gets the file name too ("Northern Lights", 01-02).
            if (writes) for (String id : factoryCopy.keySet()) {
                String had = text.get(id), to = names.get(id);
                if (had == null || to == null || !fingerprint(had).equals(p.getString(PREF_FACTORY + id, null))) continue;
                String was = mine.get(id).name(), rel = rels.get(id);
                if (was.equals(to)) continue;
                String moved = LookFiles.follow(h, rel, was, to);
                if (moved.equals(rel)) continue;
                builtIn.removeIf(k -> k.startsWith(rel + "|"));
                files.put(id, moved);
                rels.put(id, moved);
            }
            for (Map.Entry<String, String> e : factoryCopy.entrySet()) {
                String id = e.getKey(), now = e.getValue();
                String had = text.get(id);
                String copied = p.getString(PREF_FACTORY + id, null);
                boolean untouchedOld = had != null && copied != null && copied.equals(fingerprint(had))
                        && !copied.equals(fingerprint(now));
                if (had != null && !untouchedOld) continue;   // the person's copy wins
                if (!writes) {
                    mine.remove(id);
                    text.remove(id);
                    continue;
                }
                try {
                    String nm = names.get(id);
                    String kept = LookFiles.write(h, files.get(id), nm != null ? nm : id, now);
                    files.put(id, kept);
                    BuiltInFiles.note(builtIn, kept, now, now);
                    ed.putString(PREF_FACTORY + id, fingerprint(now));
                    mine.remove(id);
                    text.remove(id);
                } catch (IOException | RuntimeException ex) {
                    FLog.w(TAG, "Couldn't copy out " + id, ex);
                }
            }
            if (writes) {
                BuiltInFiles.write(ed, builtIn);
                sayUnread(unread, p, ed);
                ed.apply();
                LookFiles.saveIndex(h);
            }
            PackLooks.Read packs = h.folder == null ? PackLooks.none()
                    : PackLooks.read(h.fs, factoryCopy.keySet(), VisLab.get(app).types());
            List<com.fadcam.vislab.model.VisPart> found = new ArrayList<>();
            for (LookFiles.Found f : LookFiles.readParts(h)) {
                String file = f.rel.substring(f.rel.lastIndexOf('/') + 1);
                com.fadcam.vislab.model.VisPart part = com.fadcam.vislab.model.VisPart.parse(f.text,
                        file.substring(0, file.length() - LookFiles.PART_ENDING.length()));
                if (part != null) found.add(part);
                else FLog.w(TAG, "Skipped " + f.rel + ": not a readable part");
            }
            main.post(() -> {
                parts.clear();
                parts.addAll(found);
                packParts = PackLooks.unmodifiable(packs.parts);
                takeIn(mine, text, rels, packs);
            });
        });
    }

    /** A look whose file is damaged (only part of it arrived, say) was left out without a word: it is named, once per file. The file stays. */
    private void sayUnread(@NonNull Set<String> unread, @NonNull SharedPreferences p, @NonNull SharedPreferences.Editor ed) {
        Set<String> told = p.getStringSet(PREF_UNREAD, Collections.emptySet());
        String name = null;
        int more = 0;
        for (String u : unread) {
            if (told.contains(u)) continue;
            String file = u.substring(u.lastIndexOf('/') + 1, u.lastIndexOf('|'));
            if (name == null) name = file.substring(0, Math.max(0, file.length() - LookFiles.ENDING.length()));
            else more++;
        }
        ed.putStringSet(PREF_UNREAD, new HashSet<>(unread));
        if (name == null) return;
        String say = more == 0 ? app.getString(com.fadcam.R.string.vl_look_unread, name) : app.getString(com.fadcam.R.string.vl_looks_unread, name, more);
        main.post(() -> JoyToast.error(app, say, android.widget.Toast.LENGTH_LONG).show());
    }

    /**
     * Folder thread: a look's file was renamed or moved in the Library. The next change is written there; before (12-25)
     * it went to the old name, so the person had two looks, and the one with the new name stayed as it was.
     */
    public static void fileMoved(@NonNull String from, @NonNull String to) {
        VisLabSession s = instance;
        if (s == null) return;   // read from where they are when MusicScape first opens
        for (Map.Entry<String, String> e : s.files.entrySet()) if (e.getValue().equalsIgnoreCase(from)) s.files.put(e.getKey(), to);
    }

    /** A look file that is only the app's own copy of a built-in look, never changed by the person. */
    private static boolean untouchedBuiltIn(@NonNull String text, @NonNull Map<String, String> factoryText,
                                            @NonNull SharedPreferences p) {
        try {
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            if (!o.has("id") || !o.get("id").isJsonPrimitive()) return false;
            String id = o.get("id").getAsString();
            String now = factoryText.get(id);
            if (now == null) return false;
            if (now.equals(text)) return true;
            String copied = p.getString(PREF_FACTORY + id, null);
            return copied != null && copied.equals(fingerprint(text));
        } catch (RuntimeException e) {
            return false;   // not readable as a look: not ours to throw away
        }
    }

    /** Main thread: the folder's looks join the list; what the person made or changed meanwhile stays ({@link LooksTakeIn}). */
    private void takeIn(@NonNull Map<String, VisScene> mine, @NonNull Map<String, String> text,
                        @NonNull Map<String, String> rels, @NonNull PackLooks.Read packs) {
        String showing = looks.isEmpty() ? null : looks.get(current).id();
        int shown = current;
        LooksTakeIn t = new LooksTakeIn(looks, current, factory, ahead, mine, rels, packs.looks);
        ahead.clear();
        looks.clear();
        looks.addAll(t.looks);
        for (Map.Entry<String, VisScene> e : packs.looks.entrySet()) {
            String id = e.getKey();
            packText.put(id, fileText(e.getValue()));
            packOf.put(id, packs.packOf.get(id));
            if (!mine.containsKey(id)) {   // nothing to write until it is changed
                sent.put(id, packText.get(id));
                sentName.put(id, e.getValue().name());
            }
        }
        // What the files hold now, so sync writes only what differs (and a renamed look's file follows its name).
        for (VisScene s : looks) {
            String id = s.id();
            VisScene file = mine.containsKey(id) ? mine.get(id) : factory.containsKey(id) ? VisLab.get(app).builtIn(id) : null;
            String was = text.containsKey(id) ? text.get(id) : factory.get(id);
            if (was != null && files.containsKey(id)) {
                sent.put(id, was);
                sentName.put(id, file != null ? file.name() : s.name());
            }
        }
        for (String id : t.gone) sent.put(id, "");   // no longer on the list: sync sends its file to the Trash
        moveUndo(t);
        loaded = true;
        List<Runnable> waiting = new ArrayList<>(onLoaded);
        onLoaded.clear();
        for (Runnable r : waiting) main.post(r);
        // The last look picked wins (it may be one of the person's own, only known now).
        // Only a look the person made or changed since the room opened comes before it: it stays under their hands.
        String last = prefs().getString(PREF_LAST, null);
        int i = t.stay >= 0 ? t.stay : last == null ? -1 : last.equals(showing) ? t.where[shown] : indexOf(last);
        if (i < 0 && showing != null) i = t.where[shown];
        if (t.stay >= 0) prefs().edit().putString(PREF_LAST, looks.get(t.stay).id()).apply();
        current = Math.max(0, Math.min(i < 0 ? current : i, looks.size() - 1));
        if (room != null) {
            room.onLooks();
            if (!looks.isEmpty()) room.onLook(looks.get(current), current);
        }
        sync();
    }

    /**
     * The undo steps made before the folder was read, moved to where their looks are now. A step (and all before it) that
     * no longer fits the list is dropped: a wrong undo is worse than none.
     */
    private void moveUndo(@NonNull LooksTakeIn t) {
        redo.clear();
        int was = t.where.length, now = looks.size();
        ArrayList<Snap> kept = new ArrayList<>();
        for (int k = undo.size() - 1; k >= 0; k--) {
            Snap s = undo.get(k);
            if (s.count > was || s.current >= was || t.where[s.current] < 0 || !t.tailKept(s.count)) break;
            Snap m = new Snap(s.group, s.label, t.where[s.current], s.brand, now - (was - s.count));
            boolean fits = true;
            for (Map.Entry<Integer, String> e : s.looks.entrySet()) {
                int i = e.getKey();
                fits &= i < was && t.where[i] >= 0 && !t.replaced[i];
                if (fits) m.looks.put(t.where[i], t.follow(e.getValue()));
            }
            if (!fits) break;
            kept.add(0, m);
        }
        undo.clear();
        undo.addAll(kept);
    }

    /** A short fingerprint of a file's text (FNV-1a, 64 bit). */
    @NonNull
    static String fingerprint(@NonNull String t) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < t.length(); i++) {
            h ^= t.charAt(i);
            h *= 0x100000001b3L;
        }
        return Long.toHexString(h);
    }

    private int indexOf(@NonNull String id) {
        for (int i = 0; i < looks.size(); i++) if (looks.get(i).id().equals(id)) return i;
        return -1;
    }

    @NonNull
    private SharedPreferences prefs() {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Run on the main thread and return the result; from another thread, wait. Work not begun after a minute is called off, and only
     * then said not to be done; work that has begun is waited for, so Joybot never says it wasn't done when it was.
     */
    private static <T> T onMain(@NonNull Callable<T> work) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try {
                return work.call();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        final java.util.concurrent.atomic.AtomicInteger state = new java.util.concurrent.atomic.AtomicInteger();   // 1 begun, 2 called off
        FutureTask<T> task = new FutureTask<>(() -> {
            if (!state.compareAndSet(0, 1)) throw new IllegalStateException("called off");
            return work.call();
        });
        new Handler(Looper.getMainLooper()).post(task);
        try {
            try {
                return task.get(60, TimeUnit.SECONDS);
            } catch (java.util.concurrent.TimeoutException late) {
                if (state.compareAndSet(0, 2)) throw late;
                return task.get();
            }
        } catch (Exception e) {
            throw new IllegalStateException("MusicScape did not answer in time", e);
        }
    }
}
