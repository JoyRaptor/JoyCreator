package com.fadcam.ui.window;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fadcam.R;

/**
 * A POP-UP LEAVES THE PHONE'S BARS AS THE SCREEN UNDER IT HAS THEM. A pop-up is a window of its own, and Android asks the
 * window in front whether its clock and buttons show; one that says nothing brings them back, and over a room that fills the
 * screen they lay on the room's own top bar and tools. So it hides what the screen under it hides. Over any other screen
 * nothing is asked.
 *
 * <p>Such a pop-up also lays itself out as if there were no bars. Android's older way of telling keeps their room free though they
 * are hidden (a sheet then floats above an empty strip), and a list opened from the pop-up is one more window, which brings them
 * back for as long as it is open: the card shrank under it, the list's row slid out of sight, and Android closed the list.</p>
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
        // The window's own size too: Android fits a pop-up between the bars that show, and made it shorter when they came back.
        WindowManager.LayoutParams size = popup.getAttributes();
        if (Build.VERSION.SDK_INT >= 30) {
            int fit = size.getFitInsetsTypes();
            if ((hide & WindowInsetsCompat.Type.statusBars()) != 0) fit &= ~android.view.WindowInsets.Type.statusBars();
            if ((hide & WindowInsetsCompat.Type.navigationBars()) != 0) fit &= ~android.view.WindowInsets.Type.navigationBars();
            size.setFitInsetsTypes(fit);
        } else size.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR;
        popup.setAttributes(size);
        final int gone = hide;
        ViewCompat.setOnApplyWindowInsetsListener(popup.getDecorView(), (v, told) -> ViewCompat.onApplyWindowInsets(v,
                new WindowInsetsCompat.Builder(told).setInsets(gone, Insets.NONE).setInsetsIgnoringVisibility(gone, Insets.NONE).build()));
        popup.getDecorView().setTag(R.id.window_same_bars, gone);
        ViewCompat.requestApplyInsets(popup.getDecorView());
    }

    /** Of {@code px} measured as covered at the bottom of a pop-up: none when that is only the buttons, back for a moment. */
    public static int covered(@NonNull View in, int px) {
        Object gone = in.getRootView().getTag(R.id.window_same_bars);
        if (!(gone instanceof Integer) || ((Integer) gone & WindowInsetsCompat.Type.navigationBars()) == 0) return px;
        WindowInsetsCompat all = ViewCompat.getRootWindowInsets(in);
        return all != null && px <= all.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom ? 0 : px;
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
