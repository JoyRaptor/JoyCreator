package com.fadcam.joyfolder.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;

import cc.joycreator.foldergone.PresetShelf;
import cc.joycreator.foldergone.android.GoneHome;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.PresetFiles;
import com.fadcam.joyfolder.SettingsFile;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * P084: keeps the person's presets and settings in the Joy Creator folder ({@link PresetFiles}, {@link SettingsFile}).
 * The preset stores call {@link #saved}/{@link #deleted}; the app calls {@link #onAppStart} (presets in the folder win,
 * missing settings come back) and {@link #onAppBackground} (settings written). All folder work runs on
 * {@link JoyFolderHome#io()}; with no folder chosen, or one that can't be reached, nothing happens.
 */
public final class PresetMirror {

    private PresetMirror() {}

    private static final String TAG = "PresetMirror";
    /** What an app from before there were notes wrote down: the names that were in the folder too. Read once, never written. */
    private static final String BEFORE_PREFS = "joy_preset_mirror";
    /** The app's main settings ({@code Constants.PREFS_NAME}). */
    private static final String APP_PREFS = "app_prefs";

    /** Where each kind's store keeps its text (prefs file, key). */
    private static SharedPreferences storePrefs(Context c, PresetFiles.Kind k) {
        switch (k) {
            case GRADE: return c.getSharedPreferences("faditor_grade_presets", Context.MODE_PRIVATE);
            case FX: return c.getSharedPreferences("faditor_fx_presets", Context.MODE_PRIVATE);
            default: return c.getSharedPreferences("studio_user_presets", Context.MODE_PRIVATE);
        }
    }

    private static String storeKey(PresetFiles.Kind k) {
        return k == PresetFiles.Kind.TEXT_LOOK ? "textlook" : "presets";
    }

    /** The kind a {@code UserPresets} tool name is kept as, or null when that tool's presets aren't kept yet. */
    public static PresetFiles.Kind userKind(@NonNull String tool) {
        return "textlook".equals(tool) ? PresetFiles.Kind.TEXT_LOOK : null;
    }

    /** A preset was saved in the app: write its file. {@code settingsJson} is its settings as JSON text. */
    public static void saved(@NonNull Context ctx, @NonNull PresetFiles.Kind kind, @NonNull String name,
                             @NonNull String settingsJson) {
        final Context app = ctx.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            try {
                JsonElement e = JsonParser.parseString(settingsJson);
                if (!e.isJsonObject()) return;
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;
                PresetFiles.save(jf, kind, name, e.getAsJsonObject());
                jf.saveIndex();
            } catch (Exception ex) {
                Log.w(TAG, "could not copy a preset to the folder", ex);
            }
        });
    }

    /** A preset was deleted in the app: its file goes to Trash. */
    public static void deleted(@NonNull Context ctx, @NonNull PresetFiles.Kind kind, @NonNull String name) {
        final Context app = ctx.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;
                PresetFiles.remove(jf, kind, name, System.currentTimeMillis());
                jf.saveIndex();
            } catch (Exception ex) {
                Log.w(TAG, "could not trash a preset's file", ex);
            }
        });
    }

    /** The app's own presets, as {@link cc.joycreator.foldergone.PresetShelf} reads and changes them. */
    public static PresetShelf.Store store(@NonNull Context ctx) {
        final Context app = ctx.getApplicationContext();
        return new PresetShelf.Store() {
            @Override public String read(PresetFiles.Kind k) {
                return storePrefs(app, k).getString(storeKey(k), null);
            }

            @Override public void write(PresetFiles.Kind k, String blob) {
                storePrefs(app, k).edit().putString(storeKey(k), blob).apply();
            }

            @Override public Set<String> mirroredOnce(PresetFiles.Kind k) {
                return app.getSharedPreferences(BEFORE_PREFS, Context.MODE_PRIVATE).getStringSet(k.id, new HashSet<>());
            }
        };
    }

    /**
     * Presets come together with the folder's (the folder's copy wins). One that was seen in this folder and is gone from it is
     * left as it is, for {@code GonePass}: this phone's own notes say which, so another folder never empties the app (they used
     * to be names only). Folder thread.
     */
    public static void meet(@NonNull Context ctx, @NonNull JoyFolder jf) {
        PresetShelf.Store store = store(ctx);
        GoneHome.notes(ctx).first(jf, new PresetShelf(store));
        Set<String> here = GoneHome.notes(ctx).here(jf, PresetShelf.KIND);
        for (PresetFiles.Kind k : PresetFiles.Kind.values()) {
            try {
                Set<String> names = new HashSet<>();
                for (String key : here) if (key.startsWith(k.id + "/")) names.add(key.substring(k.id.length() + 1));
                PresetFiles.Sync s = PresetFiles.sync(jf, k, store.read(k), names);
                if (s.changed) store.write(k, s.blob);
            } catch (Exception ex) {
                Log.w(TAG, "could not sync " + k.id + " presets", ex);
            }
        }
    }

    /** At start: presets come together with the folder's (the folder's copy wins), and missing settings come back. */
    public static void onAppStart(@NonNull Context ctx) {
        final Context app = ctx.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return;
            meet(app, jf);
            try {
                SharedPreferences main = app.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE);
                Map<String, Object> back = SettingsFile.missing(jf, main.getAll().keySet());
                if (!back.isEmpty()) {
                    SharedPreferences.Editor ed = main.edit();
                    for (Map.Entry<String, Object> e : back.entrySet()) {
                        Object v = e.getValue();
                        if (v instanceof Boolean) ed.putBoolean(e.getKey(), (Boolean) v);
                        else if (v instanceof Integer) ed.putInt(e.getKey(), (Integer) v);
                        else if (v instanceof Long) ed.putLong(e.getKey(), (Long) v);
                        else if (v instanceof Float) ed.putFloat(e.getKey(), (Float) v);
                        else if (v instanceof String) ed.putString(e.getKey(), (String) v);
                    }
                    ed.apply();
                }
                jf.saveIndex();
            } catch (Exception ex) {
                Log.w(TAG, "could not bring settings back", ex);
            }
        });
    }

    /** When the app goes to the background: the allowed settings are written to the folder (only if they changed). */
    public static void onAppBackground(@NonNull Context ctx) {
        final Context app = ctx.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;
                SettingsFile.write(jf, app.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE).getAll());
            } catch (Exception ex) {
                Log.w(TAG, "could not write settings to the folder", ex);
            }
        });
    }
}
