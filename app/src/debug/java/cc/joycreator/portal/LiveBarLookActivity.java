package cc.joycreator.portal;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.List;

/**
 * The live screen's top bar on its own, no computer: the names under the name, and the ear with its volume. "hint" yes: the
 * light comes by itself with its words, as the first time. Upright the bar stands at the foot, over room for the omnibar. The
 * volume buttons turn a pretended computer.
 */
public final class LiveBarLookActivity extends Activity {
    private static final String DEVICES = "[{'id':'a','name':'Studio','mine':true,'kind':'computer','state':'online','color':{'stops':['#ff4f9a','#b14dff']}},"
            + "{'id':'b','name':'Bedroom Laptop','mine':true,'kind':'computer','state':'online','color':{'stops':['#1fd6a5','#22b8d8','#38c8ff']}},"
            + "{'id':'c','name':'Old Desktop','mine':true,'kind':'computer','state':'offline','color':{'stops':['#ffb14d','#ff6a4d']}},"
            + "{'id':'d','name':'Tablet','mine':true,'kind':'phone','state':'online','color':{'stops':['#ffd34d','#ff8a4d']}},"
            + "{'id':'e','name':'Not his','mine':false,'kind':'computer','state':'online'}]";
    private boolean hears;
    private PortalFarVolume loud;
    private int far = 46;

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        return loud.key(e, hears) || super.dispatchKeyEvent(e);
    }

    @Override protected void onCreate(Bundle saved) {
        setTheme(R.style.Theme_FadCam_JoyCreator);
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        PortalSkin.night(getWindow());
        FrameLayout stage = new FrameLayout(this);
        stage.setFitsSystemWindows(true);
        stage.setBackground(PortalSkin.wall(this));
        setContentView(stage);
        View screen = new View(this);
        screen.setBackgroundColor(0xFF6B7078);
        stage.addView(screen, new FrameLayout.LayoutParams(-1, PortalSkin.dp(this, 210), Gravity.CENTER));

        PortalBarView.Top top = new PortalBarView.Top(this, () -> { });
        PortalJump jump = new PortalJump(this, o -> Log.i("LiveBarLook", "to " + o.name));
        jump.setVisibility(View.GONE);
        top.sign(R.drawable.ic_portal_back, R.string.portal_live_back, v -> finish());
        top.title();
        top.name.setText("Studio");
        top.name.setTextColor(Color.parseColor("#ff4f9a"));
        ImageButton[] ear = {null};
        ear[0] = top.sign(R.drawable.ic_portal_ear_off, R.string.portal_live_sound_off, v -> hear(ear[0], !hears));
        PortalVolume volume = new PortalVolume(this, new PortalVolume.Ear() {
            @Override public boolean hears() {
                return hears;
            }

            @Override public void hear() {
                LiveBarLookActivity.this.hear(ear[0], true);
            }
        });
        volume.on(ear[0]);
        top.sign(R.drawable.ic_portal_touch, R.string.portal_omni_touch, v -> { });
        top.sign(R.drawable.ic_portal_keys, R.string.portal_live_type, v -> { });
        top.sign(R.drawable.ic_portal_frame, R.string.portal_live_full, v -> { });
        top.sign(R.drawable.ic_portal_more, R.string.portal_live_more, v -> { });
        boolean low = getResources().getConfiguration().screenHeightDp > getResources().getConfiguration().screenWidthDp;
        int foot = PortalSkin.dp(this, 190);
        FrameLayout.LayoutParams b = new FrameLayout.LayoutParams(-1, PortalSkin.dp(this, 48), low ? Gravity.BOTTOM : Gravity.TOP);
        b.bottomMargin = low ? foot : 0;
        top.ground(getIntent().hasExtra("over") ? PortalBarView.Top.Ground.BAND : low ? PortalBarView.Top.Ground.NONE : PortalBarView.Top.Ground.CLOCK);
        if (getIntent().hasExtra("over")) ((FrameLayout.LayoutParams) screen.getLayoutParams()).height = -1;
        stage.addView(top, b);
        loud = new PortalFarVolume(this, (command, then) -> {
            Log.i("LiveBarLook", command);
            try {
                org.json.JSONObject args = new org.json.JSONObject(command).getJSONObject("args");
                far = args.optInt("volume", far);
                org.json.JSONObject data = new org.json.JSONObject().put("volume", far);
                stage.postDelayed(() -> then.with(data), 60);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        });
        loud.to("a", "Studio");
        stage.addView(volume, new FrameLayout.LayoutParams(PortalSkin.dp(this, PortalVolume.WIDE + 2 * PortalVolume.SIDE),
                PortalSkin.dp(this, PortalVolume.TALL), Gravity.TOP | Gravity.START));
        FrameLayout.LayoutParams j = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, (low ? Gravity.BOTTOM : Gravity.TOP) | Gravity.START);
        j.setMargins(PortalSkin.dp(this, low ? 8 : 40), PortalSkin.dp(this, low ? 8 : 48), PortalSkin.dp(this, 8), low ? foot + PortalSkin.dp(this, 48) : 0);
        stage.addView(jump, j);
        try {
            List<PortalJump.Other> others = PortalJump.others(new JSONArray(DEVICES.replace('\'', '"')), "a");
            top.named(getString(R.string.portal_jump, "Studio"), v -> {
                boolean open = jump.getVisibility() != View.VISIBLE;
                jump.show(others);
                jump.setVisibility(open ? View.VISIBLE : View.GONE);
                if (open) jump.drop(low);
            });
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        if (getIntent().hasExtra("hint")) stage.postDelayed(() -> {
            hear(ear[0], true);
            volume.hint(ear[0]);
        }, 2500);
    }

    private void hear(ImageButton ear, boolean on) {
        hears = on;
        ear.setImageResource(on ? R.drawable.ic_portal_ear : R.drawable.ic_portal_ear_off);
        ear.setContentDescription(getString(on ? R.string.portal_live_sound_on : R.string.portal_live_sound_off));
    }
}
