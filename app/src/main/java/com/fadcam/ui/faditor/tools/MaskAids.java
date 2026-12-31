package com.fadcam.ui.faditor.tools;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.MaskPathBuilder;

import java.util.WeakHashMap;

/**
 * The two editing aids of a mask (the owner, 2026-12-30), alive only while a Mask tab is on screen:
 * <ul>
 * <li><b>Outline</b>: a thin line along the mask's shape, white edged in black, so it shows on anything (also on a
 *     duplicated layer over its twin).</li>
 * <li><b>Hidden part, faint</b>: what the mask hides is still seen at {@link #FAINT} of its strength, so a mask can be
 *     steered onto a thing that would otherwise have vanished.</li>
 * </ul>
 * Both are tick boxes in the tab, on from the start and remembered across projects. Neither is ever in the film: the
 * export never reads this class, and with no Mask tab on screen every question here answers "no".
 *
 * <p>One Mask tab is on screen at a time, so this is one static state. The preview reads it from its drawing thread.</p>
 */
public final class MaskAids {

    /** How much of the hidden part still shows: about a third. */
    public static final float FAINT = 1f / 3f;

    private static final String PREFS = "faditor_ui", KEY_OUTLINE = "mask_outline", KEY_FAINT = "mask_faint";

    private static final WeakHashMap<View, String> OWNERS = new WeakHashMap<>();
    /** Read through {@link #spec()} only: a tab built into a closed drawer is attached too, and is not on screen. */
    @Nullable private static volatile CompositingSpec spec;
    @Nullable private static volatile java.lang.ref.WeakReference<View> tabView;
    @Nullable private static volatile String owner;
    @Nullable private static volatile PipDrawerTabs.LinkSource link;
    private static volatile boolean outline = true, faint = true;
    @Nullable private static Runnable listener;
    @Nullable private static Paint line;

    private MaskAids() {}

    /** The editor's "draw the picture again": run whenever an aid comes, goes or is ticked. */
    public static void listen(@Nullable Runnable redraw) { listener = redraw; }

    /** The editor leaving: only its own listener is taken away, a newer editor's stays. */
    public static void unlisten(@NonNull Runnable redraw) { if (listener == redraw) listener = null; }

    /** Names the object a Mask tab belongs to, so the preview's GPU side can find its picture. Returns the tab. */
    @NonNull
    public static View own(@NonNull View tab, @Nullable String objectId) {
        OWNERS.put(tab, objectId);
        if (tab.isAttachedToWindow() && spec != null) { owner = objectId; changed(); }
        return tab;
    }

    /** Called by the Mask tab on its own root: the aids live exactly as long as that view is on screen. */
    static void watch(@NonNull View tab, @NonNull CompositingSpec s, @Nullable PipDrawerTabs.LinkSource from) {
        tab.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) {
                SharedPreferences p = prefs(v.getContext());
                outline = p.getBoolean(KEY_OUTLINE, true);
                faint = p.getBoolean(KEY_FAINT, true);
                spec = s;
                tabView = new java.lang.ref.WeakReference<>(v);
                link = from;
                owner = OWNERS.get(v);
                changed();
            }

            @Override public void onViewDetachedFromWindow(@NonNull View v) {
                java.lang.ref.WeakReference<View> t = tabView;
                if (t == null || t.get() != v) return;      // a newer tab took over before this one left
                spec = null;
                tabView = null;
                link = null;
                owner = null;
                changed();
            }
        });
    }

    static boolean outlineTicked(@NonNull Context c) { return prefs(c).getBoolean(KEY_OUTLINE, true); }

    static boolean faintTicked(@NonNull Context c) { return prefs(c).getBoolean(KEY_FAINT, true); }

    static void tickOutline(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_OUTLINE, on).apply();
        outline = on;
        changed();
    }

    static void tickFaint(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_FAINT, on).apply();
        faint = on;
        changed();
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * The mask whose tab is ON SCREEN, or null. Attached is not enough: closing a drawer runs its "on close" work
     * after its views are gone, and that work may build the tab again into the drawer that is no longer shown
     * (a title's drawer did, 12-31: its outline stayed on the picture after Close).
     */
    @Nullable
    private static CompositingSpec spec() {
        CompositingSpec s = spec;
        java.lang.ref.WeakReference<View> t = tabView;
        View v = t == null ? null : t.get();
        return s != null && v != null && v.isAttachedToWindow() && v.isShown() ? s : null;
    }

    private static void changed() {
        Runnable r = listener;
        if (r != null) r.run();
    }

    /** Whether any aid is showing now: the editor redraws the aids as the playhead moves only then. */
    public static boolean showing() { return (outline || faint) && spec() != null; }

    /** For the GPU side: the least this object's mask may hide it to, 0 when its Mask tab is not open. */
    public static float faintOf(@Nullable String objectId) {
        String o = owner;
        return faint && o != null && o.equals(objectId) && spec() != null ? FAINT : 0f;
    }

    /** For a Canvas drawing: whether this mask's hidden part is to be drawn faintly first. */
    public static boolean faint(@Nullable CompositingSpec s) {
        return faint && s != null && s == spec() && s.hasMasks();
    }

    /**
     * Draws the outline of the open Mask tab's mask, if it is ticked. The canvas is the film's frame as it lies on
     * screen: {@code left, top} its corner, {@code w, h} its size; {@code px} is the line's width.
     */
    public static void drawOutline(@NonNull Canvas canvas, long timelineMs, float left, float top, float w, float h, float px) {
        CompositingSpec s = spec();
        if (!outline || s == null || !s.hasMasks() || w <= 0 || h <= 0) return;
        PipDrawerTabs.LinkSource from = link;
        CompositingSpec now = MaskPathBuilder.resolve(s, from == null ? null : from.transform(), timelineMs, w, h);
        if (now == null) return;
        if (!now.invertMasks) {                 // the shape itself, not the frame with the shape cut out of it
            now = now.copy();
            now.invertMasks = true;
        }
        Path shape = MaskPathBuilder.buildVisiblePath(now, w, h);
        if (shape == null) return;
        Paint p = line;
        if (p == null) {
            p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            line = p;
        }
        int save = canvas.save();
        canvas.clipRect(left, top, left + w, top + h);
        canvas.translate(left, top);
        // A white hairline edged in black: one of the two shows on anything. The owner's idea was a "difference" line
        // (the opposite of what lies under it); a Canvas blend cannot do that here, because the picture under this
        // layer is drawn by the GPU view in a surface of its own, and the blend then sees nothing to oppose (tried
        // 12-31: it came out as a dim line on a blue clip).
        p.setColor(0xFF000000);
        p.setStrokeWidth(px * 3f);
        canvas.drawPath(shape, p);
        p.setColor(0xFFFFFFFF);
        p.setStrokeWidth(px);
        canvas.drawPath(shape, p);
        canvas.restoreToCount(save);
    }
}
