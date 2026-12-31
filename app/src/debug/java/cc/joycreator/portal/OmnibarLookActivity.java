package cc.joycreator.portal;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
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
import java.util.Arrays;
import java.util.List;

/**
 * The omnibar on its own over the wall and a made-up screen, no computer: what it would send is in logcat OmnibarLook.
 * adb shell am start -n com.fadcam.beta/cc.joycreator.portal.OmnibarLookActivity -e profile blender -e name Blender
 * More: page, press "Ctrl,Ctrl" (keys touched one after another), screen "FFFFFF", side right, open 2 (windows), favs 3,
 * icons yes (the phone's own programs' stand in), tab yes (put away), sheet list|key|change, same yes (five folders open),
 * phone yes (the keys below another phone's screen instead), screen busy (a page of small text with a task bar, white and dark: the worst to read names on).
 */
public final class OmnibarLookActivity extends Activity {
    private PortalOmnibar bar;

    @Override protected void onCreate(Bundle saved) {
        setTheme(com.fadcam.R.style.Theme_FadCam_JoyCreator);      // the live screen's, so that its sheets look as they do there
        super.onCreate(saved);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        wear(extra("look", ""));
        PortalSkin.night(getWindow());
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
                    Log.i("OmnibarLook", out ? "keyboard out" : "put away");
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

                @Override public boolean writing() {
                    androidx.core.view.WindowInsetsCompat w = androidx.core.view.ViewCompat.getRootWindowInsets(root);
                    return w != null && w.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
                }
            });
            List<PortalKeys.Window> open = new ArrayList<>();
            String[] apps = {"blender", "Blender", "krita", "Krita", "chrome", "Google Chrome", "explorer", "File Explorer",
                    "code", "Visual Studio Code", "discord", "Discord", "spotify", "Spotify", "obs64", "OBS Studio"};
            String[] titles = {"* [C:\\Art\\room.blend] - Blender 4.2", "horse.kra - Krita", "Dinosaurs for children - YouTube - Google Chrome",
                    "Downloads - File Explorer", "main.js - portal - Visual Studio Code", "#general | Friends - Discord", "Spotify Premium", "OBS Studio"};
            int many = Integer.parseInt(extra("open", "8"));
            for (int i = 0; i < apps.length && open.size() < many; i += 2) open.add(new PortalKeys.Window("w" + i, apps[i], apps[i + 1], titles[i / 2]));
            if (!extra("same", "").isEmpty()) {
                open.subList(1, open.size()).clear();
                for (String t : new String[]{"Downloads and 1 more tab - File Explorer",
                        "Documents - File Explorer", "Xpadder.v2015.10.01 - File Explorer", "Holiday pictures and 3 more tabs - File Explorer", "Screenshots"}) {
                    open.add(new PortalKeys.Window("f" + t, "explorer", "File Explorer", t));
                }
            }
            keys.front("w0", profile, name, profile, open, SystemClock.uptimeMillis());
            String page = extra("page", "");
            if (!page.isEmpty()) keys.go(PortalKeys.Page.valueOf(page));
            for (int i = 0; i < Integer.parseInt(extra("favs", "0")); i++) keys.favor(open.get(i));
            if (!extra("icons", "").isEmpty()) icons(apps);
            bar.colours(extra("folders", "").isEmpty() ? null : new int[]{0xFFFF4F9A, 0xFFB14DFF, 0xFF38C8FF});
            // An hour ahead: "Sure?" then stays long enough for a picture, and the program in front has settled.
            long later = SystemClock.uptimeMillis() + 3_600_000;
            for (String touch : extra("press", "").split(",")) {
                PortalKeys.Row row = keys.row(later);
                List<PortalKeys.Key> shown = new ArrayList<>(row.pinned);
                shown.addAll(row.keys);
                for (PortalKeys.Key k : shown) {
                    if (touch.isEmpty() || !k.label.equals(touch)) continue;
                    keys.press(k, later);
                    break;
                }
            }
            bar.show();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        // a program's grey, the hard case for keys lying over it; white is harder still, and small text the worst
        String on = extra("screen", "6B7078");
        View screen = on.equals("busy") ? new Busy(this) : new View(this);
        if (!on.equals("busy")) screen.setBackgroundColor(0xFF000000 | Integer.parseInt(on, 16));
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        bar.pinkNames(!extra("pink", "").isEmpty());
        root.addView(bar, new FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        PortalPhoneBar phone = extra("phone", "").isEmpty() ? null : phone(root);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && b - t == ob - ot) return;
            root.post(() -> {
                boolean lying = root.getWidth() > getResources().getDisplayMetrics().heightPixels * 1.2;
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
                p.width = lying ? PortalSkin.dp(this, 420) : -1;
                p.gravity = Gravity.BOTTOM | (lying && extra("side", "").equals("right") ? Gravity.END : Gravity.START);
                bar.setLayoutParams(p);
                if (phone != null) {
                    phone(root, screen, phone, lying);
                    return;
                }
                FrameLayout.LayoutParams s = (FrameLayout.LayoutParams) screen.getLayoutParams();
                s.height = lying ? -1 : root.getWidth() * 9 / 16;
                s.width = lying ? root.getHeight() * 16 / 9 : -1;
                if (!extra("under", "").isEmpty()) s.height = root.getHeight();      // the picture lies under the keys too
                screen.setLayoutParams(s);
                root.post(() -> look(screen));
                root.postDelayed(() -> look(screen), 300);
            });
        });
        if (!extra("tab", "").isEmpty()) tab(root);
        root.post(() -> sheet(extra("sheet", "")));
    }

    /** --es look "shape=slant;finish=outline;horizon=.5;colors=#ffb14a,#ff4f86,#b23cff": a look to try, kept nowhere. */
    private void wear(String said) {
        if (said.isEmpty()) return;
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            for (String one : said.split(";")) {
                String[] w = one.split("=", 2);
                if (w[0].equals("colors")) o.put(w[0], new org.json.JSONArray(java.util.Arrays.asList(w[1].split(","))));
                else o.put(w[0], w[1]);
            }
            PortalLook.tryOut(o);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private PortalPhoneBar phone(FrameLayout root) {
        bar.setVisibility(View.GONE);
        boolean[] out = {false};
        PortalPhoneBar[] made = {null};
        made[0] = new PortalPhoneBar(this, () -> Log.i("OmnibarLook", "back"), () -> Log.i("OmnibarLook", "home"),
                () -> Log.i("OmnibarLook", "recent"), () -> made[0].writing(out[0] = !out[0]));
        root.addView(made[0]);
        return made[0];
    }

    /** As PortalScreenActivity places them: a row below the picture, or a column beside it. */
    private void phone(FrameLayout root, View screen, PortalPhoneBar keys, boolean lying) {
        int tall = PortalSkin.dp(this, PortalPhoneBar.TALL), wide = PortalSkin.dp(this, PortalPhoneBar.WIDE);
        keys.lying(lying);
        keys.setLayoutParams(new FrameLayout.LayoutParams(lying ? wide : -1, lying ? -1 : tall, Gravity.BOTTOM | Gravity.END));
        int h = root.getHeight() - (lying ? 0 : tall), w = Math.min(root.getWidth() - (lying ? wide : 0), h * 9 / 20);
        FrameLayout.LayoutParams s = new FrameLayout.LayoutParams(w, w * 20 / 9, Gravity.CENTER);
        s.setMargins(0, 0, lying ? wide : 0, lying ? 0 : tall);
        screen.setLayoutParams(s);
    }

    /** What lies behind the bar, as the live screen tells it. */
    private void look(View screen) {
        android.graphics.Bitmap small = android.graphics.Bitmap.createBitmap(128, 72, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(small);
        c.scale(128f / screen.getWidth(), 72f / screen.getHeight());
        screen.draw(c);
        int[] at = new int[2];
        screen.getLocationInWindow(at);
        bar.behind(small, new android.graphics.RectF(at[0], at[1], at[0] + screen.getWidth(), at[1] + screen.getHeight()));
    }

    /** A window full of small text, and under it a task bar with signs. */
    private static final class Busy extends View {
        Busy(android.content.Context c) {
            super(c);
        }

        @Override protected void onDraw(Canvas c) {
            float dp = getResources().getDisplayMetrics().density, half = getWidth() / 2f, bar = getHeight() - 26 * dp;
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            for (int side = 0; side < 2; side++) {
                p.setColor(side == 1 ? 0xFF1E1E1E : 0xFFFFFFFF);
                c.drawRect(side * half, 0, (side + 1) * half, bar, p);
                p.setColor(side == 1 ? 0xFFD4D4D4 : 0xFF222222);
                p.setTextSize(9 * dp);
                c.save();
                c.clipRect(side * half, 0, (side + 1) * half, bar);
                for (float y = 10 * dp; y < bar; y += 11 * dp) {
                    c.drawText("The quick brown fox jumps over the lazy dog, and then it goes back to sleep again 0123", side * half + 4 * dp, y, p);
                }
                c.restore();
            }
            p.setColor(0xFFE8EEF7);
            c.drawRect(0, bar, getWidth(), getHeight(), p);
            int[] signs = {0xFF0078D4, 0xFFF2B200, 0xFF2EA043, 0xFFE8710A, 0xFF7B4DFF, 0xFFD93025};
            for (int i = 0; i < 24; i++) {
                p.setColor(signs[i % signs.length]);
                c.drawRoundRect(10 * dp + i * 26 * dp, bar + 5 * dp, 26 * dp + i * 26 * dp, bar + 21 * dp, 3 * dp, 3 * dp, p);
            }
        }
    }

    /** Real icons, of whatever this phone has. */
    private void icons(String[] apps) {
        String[] here = {"com.google.android.youtube", "com.google.android.apps.maps", "com.android.chrome",
                "com.google.android.documentsui", "com.android.settings", "com.google.android.gm",
                "com.google.android.apps.photos", "com.android.vending"};
        for (int i = 0; i < here.length; i++) {
            try {
                Drawable d = getPackageManager().getApplicationIcon(here[i]);
                Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 96, 96);
                d.draw(new Canvas(b));
                bar.icon(apps[i * 2], b);
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                Log.i("OmnibarLook", "no " + here[i]);
            }
        }
    }

    /** As PortalScreenActivity makes it. */
    private void tab(FrameLayout root) {
        PortalOmnibar.Cap mark = new PortalOmnibar.Cap(this);
        mark.set(new PortalKeys.Key(PortalKeys.Do.KEY, "\u2328", "", ""), null);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(PortalSkin.dp(this, 48), PortalSkin.dp(this, 44),
                Gravity.BOTTOM | Gravity.START);
        int m = PortalSkin.dp(this, 8);
        p.setMargins(m, 0, m, m);
        root.addView(mark, p);
        bar.setVisibility(View.GONE);
    }

    private void sheet(String which) {
        if (which.equals("list")) {
            PortalOmniSheet.list(this, "Duplicate   Shift+D", Arrays.asList("Change", "Hide this key"), i -> { });
        } else if (which.equals("programs")) {
            PortalOmniSheet.list(this, "Keys for Blender", Arrays.asList("Let the computer choose", "Bring back the original keys",
                    "Photoshop", "Illustrator", "Clip Studio", "Figma", "Lightroom", "After Effects", "Premiere Pro",
                    "DaVinci Resolve", "CapCut", "Audition", "FL Studio"), i -> { });
        } else if (which.equals("key")) {
            PortalOmniSheet.key(this, "Add a key for Blender", "", "", (a, b) -> !a.isEmpty() && !b.isEmpty());
        } else if (which.equals("change")) {
            PortalOmniSheet.key(this, "Change this key", "Copy", "Ctrl+Shift+D", (a, b) -> !a.isEmpty() && !b.isEmpty());
        }
    }

    private String extra(String name, String otherwise) {
        String v = getIntent().getStringExtra(name);
        return v == null ? otherwise : v;
    }

    @Override protected void onDestroy() {
        bar.close();
        PortalLook.tryOut(null);            // a look worn here must not stay on the app's own screens
        super.onDestroy();
    }
}
