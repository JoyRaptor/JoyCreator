package cc.joycreator.portal;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The omnibar on its own over the wall and a made-up screen, no computer: what it would send is in logcat OmnibarLook.
 * adb shell am start -n com.fadcam.beta/cc.joycreator.portal.OmnibarLookActivity -e profile blender -e name Blender
 */
public final class OmnibarLookActivity extends Activity {
    private PortalOmnibar bar;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PortalSkin.wall(this));
        setContentView(root);
        String profile = extra("profile", "blender"), name = extra("name", "Blender");
        try (InputStream in = getAssets().open("portalui/keybar-profiles.json")) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] piece = new byte[16384];
            for (int n; (n = in.read(piece)) > 0; ) all.write(piece, 0, n);
            PortalKeys keys = new PortalKeys(new PortalProfiles(all.toString("UTF-8"), ""), new PortalKeys.Out() {
                @Override public void carry(List<JSONObject> events) {
                    Log.i("OmnibarLook", "sends " + events);
                }

                @Override public void changed() {
                    if (bar != null) bar.show();
                }
            });
            bar = new PortalOmnibar(this, keys, new PortalOmnibar.Host() {
                @Override public void keyboard(boolean out) {
                    InputMethodManager m = getSystemService(InputMethodManager.class);
                    bar.box.requestFocus();
                    if (out) m.showSoftInput(bar.box, 0);
                    else m.hideSoftInputFromWindow(bar.box.getWindowToken(), 0);
                }

                @Override public void more(PortalKeys.Key key) {
                    Log.i("OmnibarLook", "more " + key.label);
                }

                @Override public void addKey() {
                    PortalOmniSheet.key(OmnibarLookActivity.this, "Add a key", "", "", (a, b) -> !a.isEmpty() && !b.isEmpty());
                }

                @Override public void addFavorite() {
                    keys.favor(keys.windows().get(0));
                }

                @Override public void pick() {
                    Log.i("OmnibarLook", "pick");
                }

                @Override public void keep() { }
            });
            List<PortalKeys.Window> open = new ArrayList<>();
            String[] apps = {"blender", "Blender", "krita", "Krita", "chrome", "Google Chrome", "explorer", "File Explorer",
                    "code", "Visual Studio Code", "discord", "Discord", "spotify", "Spotify", "obs64", "OBS Studio"};
            for (int i = 0; i < apps.length; i += 2) open.add(new PortalKeys.Window("w" + i, apps[i], apps[i + 1], ""));
            keys.front("w0", profile, name, profile, open, SystemClock.uptimeMillis());
            String page = extra("page", "");
            if (!page.isEmpty()) keys.go(PortalKeys.Page.valueOf(page));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        View screen = new View(this);
        screen.setBackgroundColor(0xFF6B7078);          // a program's grey, the hard case for keys lying over it
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addView(bar, new FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && b - t == ob - ot) return;
            root.post(() -> {
                boolean lying = root.getWidth() > getResources().getDisplayMetrics().heightPixels * 1.2;
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
                p.width = lying ? PortalSkin.dp(this, 420) : -1;
                p.gravity = Gravity.BOTTOM | Gravity.START;
                bar.setLayoutParams(p);
                FrameLayout.LayoutParams s = (FrameLayout.LayoutParams) screen.getLayoutParams();
                s.height = lying ? -1 : root.getWidth() * 9 / 16;
                s.width = lying ? root.getHeight() * 16 / 9 : -1;
                screen.setLayoutParams(s);
            });
        });
    }

    private String extra(String name, String otherwise) {
        String v = getIntent().getStringExtra(name);
        return v == null ? otherwise : v;
    }

    @Override protected void onDestroy() {
        bar.close();
        super.onDestroy();
    }
}
