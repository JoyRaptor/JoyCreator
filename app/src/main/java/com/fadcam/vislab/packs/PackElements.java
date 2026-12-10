package com.fadcam.vislab.packs;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.PackShelf;
import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.gl.ShaderLib;
import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * VisLab elements from Joy packs (W1-P038, socket {@code vis-element}): every installed one, on or off, and the
 * turned-on ones put into the shared registry ({@link VisTypes#putPackType}) and shader library
 * ({@link ShaderLib#putPack}), where every renderer (room, Studio preview and export, recorder) finds them.
 *
 * <p>Every element starts OFF. Turning one on runs its test first ({@link ElementTester}); only a pass turns it on.
 * The switch is kept in this app's preferences under pack, element and fingerprint ({@link ElementSwitches}), so a
 * changed shader is off again. Read by {@code VisLabSession} before it reads any look, so a look that uses an element
 * that is on draws from its first frame, in the room and in an export alike.</p>
 */
public final class PackElements {

    private static final String TAG = "VisPackElements";
    private static final String PREFS = "vislab_pack_elements";
    private static final String KEY_ON = "on";
    public static final String SOCKET = "vis-element";

    private static volatile PackElements instance;

    private final Context app;
    private final ElementSwitches switches;
    private volatile List<PackElement> all = Collections.emptyList();
    /** Main thread: elements being tested now, and the last failed test's outcome (by switch key). */
    private final Set<String> testing = new HashSet<>();
    private final Map<String, TestVerdict.Outcome> failed = new HashMap<>();

    private PackElements(@NonNull Context app) {
        this.app = app;
        SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        switches = new ElementSwitches(new ElementSwitches.Store() {
            @NonNull
            @Override
            public Set<String> load() {
                return new HashSet<>(p.getStringSet(KEY_ON, Collections.emptySet()));
            }

            @Override
            public void save(@NonNull Set<String> keys) {
                p.edit().putStringSet(KEY_ON, keys).apply();
            }
        });
    }

    @NonNull
    public static PackElements get(@NonNull Context c) {
        PackElements p = instance;
        if (p != null) return p;
        synchronized (PackElements.class) {
            if (instance == null) instance = new PackElements(c.getApplicationContext());
            return instance;
        }
    }

    /**
     * Read every installed pack's elements and bring the registry in line: the ones that are on (and unchanged) are
     * added, the rest taken out. Folder thread ({@code JoyFolderHome.io()}).
     */
    @WorkerThread
    public void reload(@NonNull JoyFs fs) {
        List<PackElement> found = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (PackShelf.Found f : PackShelf.installed(fs, SOCKET)) {
            ElementReader.Result r;
            try {
                String text = new String(PackShelf.readAll(fs, f.rel), StandardCharsets.UTF_8);
                r = ElementReader.read(f.pack.id, f.pack.name, f.label(), text, path -> {
                    String rel = com.fadcam.joyfolder.PackFolders.entryPath(f.packDir, path);
                    if (rel == null) throw new java.io.IOException("outside the pack");
                    return new String(PackShelf.readAll(fs, rel), StandardCharsets.UTF_8);
                });
            } catch (java.io.IOException | RuntimeException e) {
                FLog.w(TAG, "Skipped " + f.rel + ": not readable");
                continue;
            }
            if (r.element == null) {
                FLog.w(TAG, "Skipped " + f.rel + ": " + r.reason);
                continue;
            }
            if (!ids.add(r.element.typeId)) {
                FLog.w(TAG, "Skipped " + f.rel + ": another pack already brings " + r.element.typeId);
                continue;
            }
            found.add(r.element);
        }
        all = Collections.unmodifiableList(found);
        sync();
        FLog.i(TAG, found.size() + " pack element(s), " + VisLab.get(app).types().packTypes().size() + " on");
    }

    /** Every installed element, on or off, in pack order. */
    @NonNull
    public List<PackElement> all() {
        return all;
    }

    public boolean isOn(@NonNull PackElement e) {
        return switches.isOn(e);
    }

    /** The installed element a layer type names, on or off; null when its pack is not installed. */
    @Nullable
    public PackElement find(@Nullable String typeId) {
        if (typeId == null) return null;
        for (PackElement e : all) if (e.typeId.equals(typeId)) return e;
        return null;
    }

    @MainThread
    public boolean isTesting(@NonNull PackElement e) {
        return testing.contains(e.switchKey());
    }

    /** Why the last test of this element failed, or null. Main thread. */
    @MainThread
    @Nullable
    public TestVerdict.Outcome lastFailure(@NonNull PackElement e) {
        return failed.get(e.switchKey());
    }

    /** Test, and turn on only if it passes. {@code done} runs on the main thread with the verdict. */
    @MainThread
    public void turnOn(@NonNull PackElement e, @NonNull Consumer<TestVerdict> done) {
        String key = e.switchKey();
        if (!testing.add(key)) return;
        failed.remove(key);
        ElementTester.run(app, e, v -> {
            testing.remove(key);
            if (v.passed()) {
                switches.turnOn(e);
                register(e);
            } else {
                failed.put(key, v.outcome);
            }
            done.accept(v);
        });
    }

    /** Off: looks that use it keep the layer, unshown, until it is on again. */
    @MainThread
    public void turnOff(@NonNull PackElement e) {
        switches.turnOff(e);
        VisLab.get(app).types().removePackType(e.typeId);
    }

    private void register(@NonNull PackElement e) {
        VisLab v = VisLab.get(app);
        v.shaders().putPack(e.fragName, e.fragSource);
        v.types().putPackType(e.type);
    }

    private void sync() {
        VisTypes types = VisLab.get(app).types();
        Set<String> want = new HashSet<>();
        for (PackElement e : all) {
            if (!switches.isOn(e)) continue;
            want.add(e.typeId);
            register(e);
        }
        for (VisType t : types.packTypes()) if (!want.contains(t.id)) types.removePackType(t.id);
    }
}
