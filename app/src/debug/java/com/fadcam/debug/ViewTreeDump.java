package com.fadcam.debug;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Checkable;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;

/**
 * DEBUG BUILDS ONLY (DUMP-1a). Writes the resumed window's view tree to a file in uiautomator's own XML shape, so the same
 * parsers read it, WITHOUT waiting for the screen to go idle: `uiautomator dump` needs a quiet screen, and an animated one
 * (Joybot's chat avatar, a playing preview) never gives it. Nothing here touches animation; users see no difference.
 *
 * Use (tools/phone-queue/lib/ui-lib.ps1 does this for you when a normal dump comes back empty):
 *   adb shell am broadcast -n com.fadcam.beta/com.fadcam.debug.ViewTreeDumpReceiver --es out dump1.xml
 *   adb shell run-as com.fadcam.beta cat files/viewtree/dump1.xml
 * The receiver's result data is "ok" or "failed: ...". Each call first deletes the older dumps so none can be read by mistake.
 * "--ez access true" adds what a screen reader is told of each view and whether its words are cut off (access.py reads it).
 * Limits: the activity's own views only, or with "--ez all true" every window of the app (no system dialogs); a Compose screen shows as one node.
 */
public final class ViewTreeDump {
    private static WeakReference<Activity> resumed = new WeakReference<>(null);

    private ViewTreeDump() {}

    /** Called once from {@link ViewTreeDumpProvider} at process start. */
    static void track(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { resumed = new WeakReference<>(a); }
            @Override public void onActivityPaused(Activity a) { if (resumed.get() == a) resumed = new WeakReference<>(null); }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    /** Must run on the main thread (a broadcast receiver does). Returns "ok" or "failed: why". */
    static String dumpTo(Context ctx, String name, boolean allWindows, boolean access) {
        Activity a = resumed.get();
        if (a == null) return "failed: no activity in front";
        if (name == null || !name.matches("[A-Za-z0-9_.-]{1,60}\\.xml")) return "failed: bad file name";
        try {
            File dir = new File(ctx.getFilesDir(), "viewtree");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
                f.delete();
            StringBuilder sb = new StringBuilder(8192);
            sb.append("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n<hierarchy rotation=\"0\">\n");
            if (allWindows && android.os.Build.VERSION.SDK_INT >= 29) {
                for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) walk(w, sb, 0, access);
            } else walk(a.getWindow().getDecorView(), sb, 0, access);
            sb.append("</hierarchy>\n");
            File tmp = new File(dir, name + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(sb.toString().getBytes(StandardCharsets.UTF_8)); }
            if (!tmp.renameTo(new File(dir, name))) return "failed: rename";
            return "ok";
        } catch (Throwable t) {
            return "failed: " + t;
        }
    }

    private static void walk(View v, StringBuilder sb, int depth, boolean access) {
        if (v.getVisibility() != View.VISIBLE) return;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        Rect r = new Rect(loc[0], loc[1], loc[0] + v.getWidth(), loc[1] + v.getHeight());
        String id = "";
        if (v.getId() != View.NO_ID) {
            try { id = v.getResources().getResourceName(v.getId()); } catch (Exception ignored) { id = "id/" + v.getId(); }
        }
        CharSequence text = v instanceof TextView ? ((TextView) v).getText() : null;
        CharSequence desc = v.getContentDescription();
        for (int i = 0; i < depth; i++) sb.append(' ');
        sb.append("<node class=\"").append(esc(v.getClass().getName()))
                .append("\" resource-id=\"").append(esc(id))
                .append("\" text=\"").append(esc(text == null ? "" : text.toString()))
                .append("\" content-desc=\"").append(esc(desc == null ? "" : desc.toString()))
                .append("\" checkable=\"").append(v instanceof Checkable)
                .append("\" checked=\"").append(v instanceof Checkable && ((Checkable) v).isChecked())
                .append("\" clickable=\"").append(v.isClickable())
                .append("\" enabled=\"").append(v.isEnabled())
                .append("\" selected=\"").append(v.isSelected())
                .append("\" bounds=\"[").append(r.left).append(',').append(r.top).append("][").append(r.right).append(',').append(r.bottom).append("]\"");
        if (access) forAccess(v, sb);
        if (v instanceof ViewGroup && ((ViewGroup) v).getChildCount() > 0) {
            sb.append(">\n");
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), sb, depth + 1, access);
            for (int i = 0; i < depth; i++) sb.append(' ');
            sb.append("</node>\n");
        } else {
            sb.append(" />\n");
        }
    }

    /** What a screen reader is told (told, state, role, heading, hidden), whether only a touch works it, and any words cut off. */
    private static void forAccess(View v, StringBuilder sb) {
        android.view.accessibility.AccessibilityNodeInfo i = v.createAccessibilityNodeInfo();
        if (i != null) {
            CharSequence told = i.getContentDescription() != null ? i.getContentDescription() : i.getText();
            put(sb, "told", told);
            put(sb, "role", i.getClassName());
            if (android.os.Build.VERSION.SDK_INT >= 30) put(sb, "state", i.getStateDescription());
            if (android.os.Build.VERSION.SDK_INT >= 28 && i.isHeading()) put(sb, "heading", "true");
            if (i.isSelected() || i.isChecked()) put(sb, "on", "true");
            if (i.isClickable()) put(sb, "press", "true");
            if (i.isLongClickable()) put(sb, "hold", "true");
        }
        if (!v.isImportantForAccessibility()) put(sb, "quiet", "true");
        if (v.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) put(sb, "hidden", "true");
        if (v.getAccessibilityNodeProvider() != null) put(sb, "parts", "true");
        if (v.getAlpha() < 0.05f) put(sb, "unseen", "true");
        if (v.getTouchDelegate() != null) put(sb, "delegate", "true");
        if (takesTouch(v)) put(sb, "touch", "true");
        if (v instanceof TextView) cut((TextView) v, sb);
    }

    /** The view has a touch listener of its own, or its class handles touches. */
    private static boolean takesTouch(View v) {
        try {
            java.lang.reflect.Field f = View.class.getDeclaredField("mListenerInfo");
            f.setAccessible(true);
            Object info = f.get(v);
            if (info != null) {
                java.lang.reflect.Field t = info.getClass().getDeclaredField("mOnTouchListener");
                t.setAccessible(true);
                if (t.get(info) != null) return true;
            }
        } catch (Throwable ignored) { /* this Android doesn't let us look */ }
        for (Class<?> c = v.getClass(); c != null && !c.getName().startsWith("android"); c = c.getSuperclass()) {
            try {
                c.getDeclaredMethod("onTouchEvent", android.view.MotionEvent.class);
                return true;
            } catch (NoSuchMethodException ignored) { /* look further up */ }
        }
        return false;
    }

    /** cut="end" (three dots), "below" (lines that don't fit), "side" (a line wider than its room); sp = the size of the words. */
    private static void cut(TextView t, StringBuilder sb) {
        android.text.Layout l = t.getLayout();
        if (l == null || t.getText().length() == 0) return;
        put(sb, "px", String.valueOf(Math.round(t.getTextSize())));
        put(sb, "ink", String.format("%08x", t.getCurrentTextColor()));
        if (t instanceof android.widget.EditText) return;     // a box to type in scrolls
        String how = "";
        for (int n = 0; n < l.getLineCount(); n++) if (l.getEllipsisCount(n) > 0) how = "end";
        int high = t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom();
        int wide = t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight();
        int shown = t.getMaxLines() > 0 ? Math.min(t.getMaxLines(), l.getLineCount()) : l.getLineCount();
        if (how.isEmpty() && t.getHeight() > 0) {
            // a line's room for tails and accents may be cut with nothing lost: count from the first baseline's top to the last's foot
            int foot = l.getLineBaseline(shown - 1) + Math.round(t.getPaint().getFontMetrics().descent * 0.6f);
            if (shown < l.getLineCount() || foot > high + 2) how = "below";
            else for (int n = 0; n < shown; n++) if (l.getLineWidth(n) > wide + 3) how = "side";
        }
        if (!how.isEmpty()) put(sb, "cut", t.getEllipsize() == android.text.TextUtils.TruncateAt.MARQUEE ? "marquee" : how);
    }

    private static void put(StringBuilder sb, String key, CharSequence value) {
        if (value != null && value.length() > 0) sb.append(' ').append(key).append("=\"").append(esc(value.toString())).append('"');
    }

    private static String esc(String s) {
        StringBuilder o = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') o.append("&amp;"); else if (c == '<') o.append("&lt;"); else if (c == '>') o.append("&gt;");
            else if (c == '"') o.append("&quot;"); else if (c < 0x20 && c != '\t') o.append(' '); else o.append(c);
        }
        return o.toString();
    }
}
