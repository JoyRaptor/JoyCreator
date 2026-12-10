package com.fadcam.joyfolder.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;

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
    private static final String MIRROR_PREFS = "joy_preset_mirror";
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
                remember(app, kind, name, true);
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
                remember(app, kind, name, false);
            } catch (Exception ex) {
                Log.w(TAG, "could not trash a preset's file", ex);
            }
        });
    }

    private static synchronized void remember(Context app, PresetFiles.Kind kind, String name, boolean in) {
        SharedPreferences m = app.getSharedPreferences(MIRROR_PREFS, Context.MODE_PRIVATE);
        Set<String> names = new HashSet<>(m.getStringSet(kind.id, new HashSet<>()));
        if (in) names.add(name); else names.remove(name);
        m.edit().putStringSet(kind.id, names).apply();
    }

    /** At start: presets come together with the folder's (the folder's copy wins), and missing settings come back. */
    public static void onAppStart(@NonNull Context ctx) {
        final Context app = ctx.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return;
            SharedPreferences m = app.getSharedPreferences(MIRROR_PREFS, Context.MODE_PRIVATE);
            for (PresetFiles.Kind k : PresetFiles.Kind.values()) {
                try {
                    SharedPreferences store = storePrefs(app, k);
                    PresetFiles.Sync s = PresetFiles.sync(jf, k, store.getString(storeKey(k), null),
                            m.getStringSet(k.id, new HashSet<>()));
                    if (s.changed) store.edit().putString(storeKey(k), s.blob).apply();
                    m.edit().putStringSet(k.id, s.mirrored).apply();
                } catch (Exception ex) {
                    Log.w(TAG, "could not sync " + k.id + " presets", ex);
                }
            }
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
