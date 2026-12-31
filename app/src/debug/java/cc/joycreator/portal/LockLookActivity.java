package cc.joycreator.portal;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.fadcam.R;

/** The keys under a locked computer's picture, no computer. "at": OPEN, TAKEN, ASKING, UNTICKED, QUIET or LOST. Tells how many keys, not which. */
public final class LockLookActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        setTheme(R.style.Theme_FadCam_JoyCreator);
        super.onCreate(saved);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        PortalSkin.night(getWindow());
        FrameLayout stage = new FrameLayout(this);
        stage.setFitsSystemWindows(true);
        stage.setBackground(PortalSkin.wall(this));
        setContentView(stage);
        View screen = new View(this);
        screen.setBackgroundColor(0xFF24506E);
        boolean lying = getResources().getConfiguration().screenWidthDp > getResources().getConfiguration().screenHeightDp;
        stage.addView(screen, new FrameLayout.LayoutParams(lying ? PortalSkin.dp(this, 400) : -1, PortalSkin.dp(this, lying ? 225 : 202),
                lying ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.TOP));
        if (!lying) ((FrameLayout.LayoutParams) screen.getLayoutParams()).topMargin = PortalSkin.dp(this, 64);
        PortalLockBox box = new PortalLockBox(this, "Studio", new PortalLockBox.Out() {
            private int n;

            @Override public void typed(String character) {
                Log.i("LockLook", "keys " + ++n);
            }

            @Override public void backspace() {
                Log.i("LockLook", "back");
            }

            @Override public void enter() {
                Log.i("LockLook", "enter");
            }

            @Override public void other() {
                Log.i("LockLook", "other");
            }

            @Override public void help(PortalLockBox.At at) {
                Log.i("LockLook", "help " + at);
            }
        });
        String at = getIntent().getStringExtra("at");
        if (at != null) box.show(PortalLockBox.At.valueOf(at));
        stage.addView(box, new FrameLayout.LayoutParams(lying ? PortalSkin.dp(this, 330) : -1, -2, Gravity.BOTTOM | (lying ? Gravity.END : Gravity.CENTER_HORIZONTAL)));
    }
}
