package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * A small window for {@link JoyBanner} above a screen's open sheets, dialogs and pop-ups (12-25: "Copied" was said behind
 * the sheet it was copied from). It belongs to the activity, not to the sheet, so it outlives a sheet that closes at once;
 * Android stacks an activity's windows in the order they came, so the last one added is on top.
 *
 * <p>It never takes the focus or the keyboard, and lets every touch through unless the banner has buttons.</p>
 *
 * <p>What is open comes from Android itself from version 10 ({@link WindowInspector}). Before that it comes from the
 * sheets and dialogs {@code HoverLabels} has seen open; one it has not seen counts as not there, and the banner is drawn
 * in the activity as ever.</p>
 */
final class BannerWindow {

    private BannerWindow() { }

    /** The window's name in Android's own lists and logs; nobody sees it. */
    private static final String NAME = "JoyBanner";

    /** Room round the card inside its window: his head rises over the card, and the pop overshoots a little. */
    private static final float ROOM = 14f, ROOM_TOP = 34f;
    /** How near the top of the screen a field may be before a banner up there would lie on it. */
    private static final float TOP_BAND = 170f;

    /** Views of the sheets and dialogs that opened, oldest first (weak: a closed one is let go). */
    private static final List<WeakReference<View>> OPENED = new ArrayList<>();
    /** How many of {@link #OPENED} there had been when the banner's window was last put up. */
    private static int opens, opensAtAdd;

    /** A check may ask for the way of Android 9 and older on a newer one. */
    static boolean byRegisterOnly;

    static void opened(@NonNull View content) {
        opens++;
        for (int i = OPENED.size() - 1; i >= 0; i--) {
            View v = OPENED.get(i).get();
            if (v == null || v == content) OPENED.remove(i);
        }
        OPENED.add(new WeakReference<>(content));
    }

    /** Whether a sheet, dialog or pop-up lies over this screen now. */
    static boolean covered(@NonNull Activity a) { return !over(a).isEmpty(); }

    /** Whether nothing has opened above the banner's own window. */
    static boolean isTop(@NonNull Activity a, @NonNull View banner) {
        if (!inspects()) return opens == opensAtAdd;
        List<View> all = WindowInspector.getGlobalWindowViews();
        List<View> over = over(a);
        return over.isEmpty() || all.indexOf(over.get(over.size() - 1)) < all.indexOf(banner);
    }

    private static boolean inspects() { return Build.VERSION.SDK_INT >= 29 && !byRegisterOnly; }

    /** The windows over this screen's own, lowest first. None for a screen that is itself away. */
    @NonNull
    private static List<View> over(@NonNull Activity a) {
        List<View> out = new ArrayList<>();
        if (a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return out;
        View own = a.getWindow().getDecorView();
        if (!own.isAttachedToWindow() || own.getWindowVisibility() != View.VISIBLE) return out;
        if (inspects()) {
            for (View root : WindowInspector.getGlobalWindowViews()) if (lies(root, own, a)) out.add(root);
        } else {
            for (WeakReference<View> r : OPENED) {
                View v = r.get();
                View root = v == null ? null : v.getRootView();
                if (root != null && lies(root, own, a)) out.add(root);
            }
        }
        return out;
    }

    private static boolean lies(@NonNull View root, @NonNull View own, @NonNull Activity a) {
        if (root == own || root.getId() == com.fadcam.R.id.dialogkit_banner) return false;
        if (!root.isAttachedToWindow() || root.getVisibility() != View.VISIBLE || root.getWindowVisibility() != View.VISIBLE) return false;
        if (JoyDialog.activity(root.getContext()) != a) return false;
        ViewGroup.LayoutParams lp = root.getLayoutParams();
        if (!(lp instanceof WindowManager.LayoutParams)) return false;
        if (lp.width == 0 || lp.height == 0) return false;                       // one that only measures the keyboard (KeyboardLift)
        switch (((WindowManager.LayoutParams) lp).type) {
            case WindowManager.LayoutParams.TYPE_APPLICATION:                    // a sheet, a dialog
            case WindowManager.LayoutParams.TYPE_APPLICATION_PANEL:              // a pop-up
            case WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL:          // a pop-up from a pop-up
            case WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG:
                return true;
            default:
                return false;                                                    // (a hover label is no cover)
        }
    }

    /**
     * Puts {@code layer} (holding the card, laid out by {@code card}) in the window. False when Android refuses, a screen
     * just going away for one: a message never ends the app, the caller then draws it as ever.
     */
    static boolean add(@NonNull Activity a, @NonNull View layer, @NonNull FrameLayout.LayoutParams card, int raised, boolean buttons) {
        List<View> over = over(a);
        if (over.isEmpty()) return false;
        float d = a.getResources().getDisplayMetrics().density;
        int room = Math.round(ROOM * d), top = Math.round(ROOM_TOP * d);
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM              // (with the one above: it makes way for the keyboard)
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                | secret(a, over);
        if (!buttons) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams w = new WindowManager.LayoutParams(card.width + 2 * room, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION, flags, PixelFormat.TRANSLUCENT);
        w.setTitle(NAME);
        w.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        // Buttons take touches, and a sheet's own are at the bottom; a field being typed in stands just above the keyboard.
        // A question's own buttons are at the bottom too: "Preparing animated slides" lay on Cancel and Try again (12-29).
        View under = over.get(over.size() - 1);
        boolean high = high(under, buttons || asks(under), d);
        w.gravity = (high ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        w.y = high ? 0 : Math.max(0, raised - room);

        card.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        card.bottomMargin = 0;
        card.topMargin = 0;                                                     // (the window has its own room round it)
        layer.setPadding(room, top, room, room);
        layer.setElevation(0f);
        layer.setTranslationZ(0f);
        layer.setLayoutDirection(a.getWindow().getDecorView().getLayoutDirection());
        try {
            a.getWindowManager().addView(layer, w);
        } catch (RuntimeException e) {
            android.util.Log.w("JoyBanner", "no window over the sheet; drawn on the screen itself", e);
            return false;
        }
        opensAtAdd = opens;
        return true;
    }

    /** FLAG_SECURE when the screen or anything open over it is private: what is said over it is as private as that. */
    private static int secret(@NonNull Activity a, @NonNull List<View> over) {
        int flags = a.getWindow().getAttributes().flags;
        for (View v : over) flags |= ((WindowManager.LayoutParams) v.getLayoutParams()).flags;
        return flags & WindowManager.LayoutParams.FLAG_SECURE;
    }

    /** Whether that window is a question of the kit's, with its row of buttons. */
    private static boolean asks(@NonNull View over) {
        if (over.getVisibility() != View.VISIBLE) return false;
        if (over instanceof SlantRow) return ((SlantRow) over).getChildCount() > 0;
        if (!(over instanceof ViewGroup)) return false;
        ViewGroup g = (ViewGroup) over;
        for (int i = 0; i < g.getChildCount(); i++) if (asks(g.getChildAt(i))) return true;
        return false;
    }

    private static boolean high(@NonNull View over, boolean buttons, float d) {
        View field = typing(over);
        if (field == null) return buttons;
        Rect at = new Rect();
        int[] xy = new int[2];
        field.getLocationOnScreen(xy);
        if (!field.getLocalVisibleRect(at)) return true;
        return xy[1] + at.top > TOP_BAND * d;
    }

    /** The field in that window the keyboard is up for, or null. */
    @Nullable
    private static View typing(@NonNull View over) {
        View f = over.findFocus();
        if (f == null || !f.onCheckIsTextEditor()) return null;
        if (Build.VERSION.SDK_INT < 30) {                                       // older Android only tells how much of the screen is left
            Rect seen = new Rect();
            over.getWindowVisibleDisplayFrame(seen);
            android.util.DisplayMetrics m = over.getResources().getDisplayMetrics();
            return m.heightPixels - seen.bottom > 100 * m.density ? f : null;
        }
        WindowInsetsCompat i = ViewCompat.getRootWindowInsets(over);
        return i == null || i.isVisible(WindowInsetsCompat.Type.ime()) ? f : null;
    }

    static void remove(@NonNull View layer) {
        Activity a = JoyDialog.activity(layer.getContext());
        if (a == null || layer.getParent() == null) return;
        try {
            a.getWindowManager().removeViewImmediate(layer);
        } catch (RuntimeException e) {
            android.util.Log.w("JoyBanner", "its window was gone already", e);
        }
    }
}
