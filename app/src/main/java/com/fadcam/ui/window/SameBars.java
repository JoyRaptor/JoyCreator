package com.fadcam.ui.window;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;
import android.view.Window;

import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * A POP-UP LEAVES THE PHONE'S BARS AS THE SCREEN UNDER IT HAS THEM. A pop-up is a window of its own, and Android asks the
 * window in front whether its clock and buttons show; one that says nothing brings them back, and over a room that fills the
 * screen they lay on the room's own top bar and tools. So it hides what the screen under it hides. Over any other screen
 * nothing is asked.
 */
public final class SameBars {

    private SameBars() { }

    /** Call once the pop-up's window has its content. {@code from}: the pop-up's context, which leads to the screen under it. */
    public static void asUnder(@Nullable Window popup, @Nullable Context from) {
        Activity under = screen(from);
        if (popup == null || under == null || under.getWindow() == null || under.isInMultiWindowMode()) return;
        View room = under.getWindow().peekDecorView();
        if (room == null) return;
        int asked = room.getSystemUiVisibility();   // the older way to hide them; the newer one shows only in the insets
        WindowInsetsCompat in = ViewCompat.getRootWindowInsets(room);
        int hide = 0;
        if ((asked & View.SYSTEM_UI_FLAG_FULLSCREEN) != 0 || in != null && !in.isVisible(WindowInsetsCompat.Type.statusBars())) {
            hide |= WindowInsetsCompat.Type.statusBars();
        }
        if ((asked & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) != 0 || in != null && !in.isVisible(WindowInsetsCompat.Type.navigationBars())) {
            hide |= WindowInsetsCompat.Type.navigationBars();
        }
        if (hide == 0) return;
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(popup, popup.getDecorView());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(hide);
    }

    @Nullable
    private static Activity screen(@Nullable Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
