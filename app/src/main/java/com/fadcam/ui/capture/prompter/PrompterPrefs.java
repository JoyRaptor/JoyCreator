package com.fadcam.ui.capture.prompter;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.DocLooks;

/**
 * DOC-1d: what the teleprompter remembers: open or not, the script, its look, size, column width, mirror, the speed,
 * where the speed strip was put, and the place in each script (by its path in the Joy Creator folder).
 */
final class PrompterPrefs {

    private static final String FILE = "capture_prompter";
    private final SharedPreferences p;

    PrompterPrefs(@NonNull Context c) {
        p = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    boolean open() { return p.getBoolean("open", false); }
    void open(boolean on) { p.edit().putBoolean("open", on).apply(); }

    @Nullable String script() { return p.getString("script", null); }
    void script(@Nullable String rel) { p.edit().putString("script", rel).apply(); }

    @NonNull String look() {
        String id = p.getString("look", DocLooks.CLEAN_DARK);
        return DocLooks.IDS.contains(id) ? id : DocLooks.CLEAN_DARK;
    }
    void look(@NonNull String id) { p.edit().putString("look", id).apply(); }

    float size() { return PrompterPlace.clampSize(p.getFloat("size", 1f)); }
    void size(float k) { p.edit().putFloat("size", k).apply(); }

    float width() { return PrompterPlace.clampWidth(p.getFloat("width", PrompterPlace.DEFAULT_WIDTH)); }
    void width(float share) { p.edit().putFloat("width", share).apply(); }

    boolean mirror() { return p.getBoolean("mirror", false); }
    void mirror(boolean on) { p.edit().putBoolean("mirror", on).apply(); }

    float speed() { return PrompterSpeed.clamp(p.getFloat("speed", PrompterSpeed.START_LPS)); }
    void speed(float lps) { p.edit().putFloat("speed", lps).apply(); }

    /** The strip's middle as shares of the picture; negative: never moved (the right edge). */
    float[] strip() { return new float[]{p.getFloat("strip_x", -1f), p.getFloat("strip_y", -1f)}; }
    void strip(float fx, float fy) { p.edit().putFloat("strip_x", fx).putFloat("strip_y", fy).apply(); }

    /** The place in a script, 0..1 of the way through. */
    float place(@NonNull String rel) { return p.getFloat("place:" + rel, 0f); }
    void place(@NonNull String rel, float progress) { p.edit().putFloat("place:" + rel, progress).apply(); }
}
