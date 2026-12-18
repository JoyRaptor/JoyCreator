package com.fadcam.ui.faditor.ai.joybot;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything but one view steps aside, then comes back (PTK-chat, owner 12-17: "while you drag it the chat goes
 * invisible except the slider, so you see the video"). From the view up to {@code root}, every sibling fades out and
 * every background is cleared; the window's blur behind (Frost) is lifted too. {@link #restore} puts it all back.
 */
public final class SoloView {

    private final List<Runnable> undo = new ArrayList<>();
    private boolean on;

    public boolean isOn() { return on; }

    public void solo(@NonNull View keep, @NonNull View root) {
        if (on) return;
        on = true;
        View child = keep;
        ViewParent p = keep.getParent();
        while (p instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) p;
            for (int i = 0; i < g.getChildCount(); i++) {
                final View s = g.getChildAt(i);
                if (s == child || s.getVisibility() != View.VISIBLE) continue;
                final float was = s.getAlpha();
                s.animate().cancel();
                s.animate().alpha(0f).setDuration(120).start();
                undo.add(() -> { s.animate().cancel(); s.animate().alpha(was).setDuration(160).start(); });
            }
            clearBackground(g);
            if (g == root) break;
            child = g;
            p = g.getParent();
        }
        liftBlur(keep.getContext());
        com.fadcam.FLog.i("SoloView", "stepped aside: " + undo.size() + " views and backgrounds");
    }

    public void restore() {
        if (!on) return;
        on = false;
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        com.fadcam.FLog.i("SoloView", "back: " + undo.size() + " views and backgrounds");
        undo.clear();
    }

    private void clearBackground(@NonNull View v) {
        final Drawable bg = v.getBackground();
        if (bg == null) return;
        v.setBackground(null);
        undo.add(() -> v.setBackground(bg));
    }

    private void liftBlur(@NonNull Context c) {
        Activity a = activity(c);
        if (a == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        final WindowManager.LayoutParams lp = a.getWindow().getAttributes();
        final int flags = lp.flags, radius = lp.getBlurBehindRadius();
        final float dim = lp.dimAmount;
        if ((flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) == 0 && (flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) == 0) return;
        lp.flags = flags & ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND & ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        a.getWindow().setAttributes(lp);
        undo.add(() -> {
            WindowManager.LayoutParams back = a.getWindow().getAttributes();
            back.flags = flags;
            back.setBlurBehindRadius(radius);
            back.dimAmount = dim;
            a.getWindow().setAttributes(back);
        });
    }

    @Nullable
    private static Activity activity(@NonNull Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
