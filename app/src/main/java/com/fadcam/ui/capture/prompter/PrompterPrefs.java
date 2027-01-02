package com.fadcam.ui.capture.prompter;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.DocLooks;

/**
 * DOC-1d: what the teleprompter remembers: open or not, the script, its look, size, column width, mirror, the speed,
 * where the speed strip was put, the shape (DOC-1f), the countdown (DOC-1g), and the place in each script (by its path in
 * the Joy Creator folder).
 */
final class PrompterPrefs {

    static final String FILE = "capture_prompter";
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

    float width() { return PrompterPlace.clampWidth(p.getFloat("width_share", PrompterPlace.DEFAULT_WIDTH)); }
    void width(float share) { p.edit().putFloat("width_share", share).apply(); }

    /** How solid the page behind the words is. */
    float backing() { return PrompterPlace.clampBacking(p.getFloat("backing", PrompterPlace.DEFAULT_BACKING)); }
    void backing(float k) { p.edit().putFloat("backing", k).apply(); }

    boolean mirror() { return p.getBoolean("mirror", false); }
    void mirror(boolean on) { p.edit().putBoolean("mirror", on).apply(); }

    float speed() { return PrompterSpeed.clamp(p.getFloat("speed", PrompterSpeed.START_LPS)); }
    void speed(float lps) { p.edit().putFloat("speed", lps).apply(); }

    /** The strip's middle as shares of the Capture screen's frame (owner: anywhere on screen); negative: never moved. */
    float[] strip() { return new float[]{p.getFloat("strip_hx", -1f), p.getFloat("strip_hy", -1f)}; }
    void strip(float fx, float fy) { p.edit().putFloat("strip_hx", fx).putFloat("strip_hy", fy).apply(); }

    /** DOC-1f: the column (the default, owner pick B3) or the top ticker. */
    boolean ticker() { return "ticker".equals(p.getString("shape", "column")); }
    void ticker(boolean on) { p.edit().putString("shape", on ? "ticker" : "column").apply(); }

    /** DOC-1g: a 3-2-1 before the words roll when a take begins (on unless turned off). */
    boolean countdown() { return p.getBoolean("countdown", true); }
    void countdown(boolean on) { p.edit().putBoolean("countdown", on).apply(); }

    /** The place in a script, 0..1 of the way through. */
    float place(@NonNull String rel) { return p.getFloat("place:" + rel, 0f); }
    void place(@NonNull String rel, float progress) { p.edit().putFloat("place:" + rel, progress).apply(); }
}
