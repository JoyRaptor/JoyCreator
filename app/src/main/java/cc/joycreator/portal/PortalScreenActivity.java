package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fadcam.FLog;
import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A computer's screen, live: tap where you see, pinch and pan, scroll, long press for the right click, and draw with
 * the S Pen. Its own screen, not the web page: the pictures go straight from the decoder to a surface, and the pen is
 * read with every point the glass saw. Nothing is watched while this is not in sight, and a picture that has stopped
 * being live is covered, never left looking live.
 * Another phone or tablet of his opens here too: touched directly, with its own few keys and none of the computer's.
 */
public final class PortalScreenActivity extends AppCompatActivity
        implements PortalVideo.Show, PortalDecoder.Lost, SurfaceHolder.Callback, PortalTyping.Host {

    private static final String TO = "to";
    private static final String NAME = "name";
    private static final String PHONE = "phone";
    private static final String HEAR = "hear";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService out = Executors.newSingleThreadExecutor();
    private final PortalEngine.Listener events = json -> main.post(() -> event(json));
    private String to, computer;
    /** The other device is a phone or tablet: fingers touch it directly, and Back, Home and Recent stand in for the omnibar. */
    private boolean phone;
    @Nullable private PortalPhoneBar phoneKeys;
    private PortalHub hub;

    private FrameLayout stage;
    private SurfaceView surface;
    private Over over;
    private PortalBarView.Top top;
    private PortalBarView.Menu menu;
    /** Behind the list: a tap outside closes it and reaches nothing. */
    private View outside;
    private ImageButton moreSign;
    /** Under the name: his other devices. With {@link #naming}, what is open is this and not the More list. */
    private PortalJump jump;
    private boolean naming;
    private java.util.List<PortalJump.Other> others = java.util.Collections.emptyList();
    private PortalBar bar;
    private final PortalBar.Pull pull = new PortalBar.Pull();
    private final PortalBar.Black black = new PortalBar.Black();
    private boolean barWasShown;
    /** These fingers started on the black: they may zoom and pan, and the computer hears nothing of them. */
    private boolean muted;
    private TextView hint, screenWords;
    private View screenRow;
    private boolean slow;
    private final AccessibilityManager.TouchExplorationStateChangeListener reader = on -> {
        bar.reader(on, SystemClock.uptimeMillis());
        showBar();
    };
    private final Runnable barTime = () -> {
        if (bar.tick(SystemClock.uptimeMillis())) gone();
        showBar();
    };
    private final Runnable hintGone = () -> hint.setVisibility(View.GONE);
    /** The one quiet second try after an end nobody explained. */
    private boolean retried;
    private TextView note;
    private LinearLayout panel;
    private PortalSight sight;

    private volatile PortalDecoder decoder;
    /** The watch now running; pictures of any other are dropped. */
    private volatile String watch;
    private volatile boolean asking, shown;
    private boolean started, ready, full;
    /** It ended over there: nothing is asked again until the owner taps Try again. */
    private boolean stopped;
    private String dead = "";
    /** Both off each time this screen opens. */
    private boolean hide, lock;
    private int picW, picH;
    private JSONArray screens = new JSONArray();
    private int at;

    // the far pointer, as told
    private double cursorU, cursorV;
    private boolean cursorOn;
    private Bitmap shape;
    private int hotX, hotY;
    private long clickedAt;

    // typing, over the live picture
    private PortalTyping typing;
    private LinearLayout strip;
    private boolean typingOn, byField, keysSeen;
    private int keysTall;
    private double lift;
    private android.animation.ValueAnimator lifting;
    /** Where the last click went, down the far screen, and the place now being typed in. */
    private double clickV, fieldV = -1;
    private String field = "none";
    /** The omnibar: only for a computer new enough to speak of its windows. The plain strip stands in for others. */
    private PortalOmnibar omni;
    /** The computer's own colours, for its folders on the omnibar; null until they are known. */
    private int[] folders;
    private PortalOmniDesk desk;
    private View tab;
    private boolean omniOn, omniOut, omniRight, turning;
    private ImageButton glass;
    private final Runnable fieldLeft = this::fieldLeft;
    private final Runnable fieldAgain = () -> {
        if (!typingOn && !"none".equals(field) && fieldV >= 0 && Math.abs(clickV - fieldV) < 0.08) {
            type(true, "password".equals(field));
        }
    };

    @Nullable private PortalZoom zoom;
    private boolean leaving;
    /** Too long without a picture: say what is going on. */
    private final Runnable patience = this::tooLong;

    private PortalMiniMap map;
    private boolean mapWanted;

    /** The far computer's sound: off until asked for, each time this screen opens. */
    private boolean soundWanted;
    private PortalSound sound;
    private android.widget.ImageButton ear;
    private PortalVolume volume;

    /** Pointer and wheel, merged while they wait: old movement never piles up behind a slow link. */
    private final PortalPad.Queue waiting = new PortalPad.Queue(work -> {
        if (!out.isShutdown()) out.execute(work);
    }, this::carry);

    public static Intent intent(@NonNull Context c, @NonNull String to, @NonNull String name) {
        return new Intent(c, PortalScreenActivity.class).putExtra(TO, to).putExtra(NAME, name);
    }

    /** The screen of another phone or tablet of his. */
    public static Intent phone(@NonNull Context c, @NonNull String to, @NonNull String name) {
        return intent(c, to, name).putExtra(PHONE, true);
    }

    // ---------------------------------------------------------------- setting up

    @Override
    protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        to = getIntent().getStringExtra(TO);
        computer = getIntent().getStringExtra(NAME);
        phone = getIntent().getBooleanExtra(PHONE, false);
        if (to == null || computer == null) {
            finish();
            return;
        }
        hub = PortalHub.of(this);
        if (!phone && hub.engine instanceof RustPortalEngine) ((RustPortalEngine) hub.engine).used(to, computer);
        hub.acquire();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        PortalSkin.night(getWindow());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);     // else older Androids do not say how tall it is
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(false);
        bar = new PortalBar(getPreferences(MODE_PRIVATE).getInt("bar_hints", 0), SystemClock.uptimeMillis());
        build();
        if (getIntent().getBooleanExtra(HEAR, false)) ear(true);
        AccessibilityManager spoken = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (spoken != null) {
            spoken.addTouchExplorationStateChangeListener(reader);
            bar.reader(spoken.isTouchExplorationEnabled(), SystemClock.uptimeMillis());
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                naming = false;
                if (locked() && lockBox.writing()) lockBox.numbers();
                else if (typingOn) typeEnd();
                else if (bar.back(SystemClock.uptimeMillis()) == PortalBar.Back.LEAVE) finish();
                else showBar();
            }
        });
    }

    private void build() {
        float density = getResources().getDisplayMetrics().density;
        sight = new PortalSight(new PortalSight.Out() {
            @Override public void point(double u, double v) {
                if (!muted) pointer(u, v);
            }

            @Override public void button(String name, boolean down) {
                if (muted) return;
                if (next != null && "left".equals(name)) {
                    instead(down);
                    return;
                }
                if (down) clicked("left".equals(name));
                waiting.button(name, down);
                if (!down && omniOn) omni.keys.clicked();
            }

            @Override public void pace(@Nullable Double dx) {
                if (dx == null) {
                    setPace(paced);
                    return;
                }
                paced = PortalPace.slid(paced, dx);
                sight.pace = paced * PortalPace.start(farWide(), true);
                paceSays();
            }

            @Override public void move(double du, double dv) {
                JSONObject s = screens.optJSONObject(at);
                double w = s == null ? 0 : s.optDouble("width"), h = s == null ? 0 : s.optDouble("height");
                waiting.move(du * (w > 0 ? w : 1920), dv * (h > 0 ? h : 1080));
            }

            @Override public void scroll(int dx, int dy) {
                if (muted) return;
                waiting.scroll(dx, dy);
            }

            @Override public void moved() {
                place();
                spring();
            }

            @Override public void feel(double u, double v) {
                PortalScreenActivity.this.feel(u, v);
            }

            @Override public void took() {
                over.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                eye();
            }
        }, density);
        sight.finger = phone;

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PortalSkin.wall(this));  // where the computer ends, Joy Creator begins

        stage = new FrameLayout(this);
        surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        stage.addView(surface, new FrameLayout.LayoutParams(1, 1));
        held = new android.widget.ImageView(this);
        held.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
        held.setVisibility(View.GONE);
        stage.addView(held, new FrameLayout.LayoutParams(1, 1));
        over = new Over(this);
        stage.addView(over);
        loupe = new PortalLoupe(this, surface, (c, x, y, u, v, wide, tall) -> {
            if (cursorOn) over.pointer(c, (float) (x + (cursorU - u) * wide), (float) (y + (cursorV - v) * tall), (float) (wide / farWide()));
        });
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        corner.topMargin = dp(6);
        stage.addView(loupe, corner);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackground(PortalSkin.wall(this));  // plain black would look like a fault
        panel.setPadding(dp(24), dp(24), dp(24), dp(24));
        panel.setClickable(true);                   // nothing behind it is tapped
        note = new TextView(this);
        note.setTypeface(PortalSkin.plex(this));
        note.setTextColor(PortalSkin.INK);
        note.setTextSize(17);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, 0, 0, dp(16));
        panel.addView(note);
        add(panel, "Try again", v -> {
            stopped = false;
            retried = false;
            watchNow();
        });
        stage.addView(panel);

        addMap();
        addTyping();
        if (phone) addPhoneKeys();
        else addOmnibar();
        addBar();
        if (!phone) addSides();
        bars();
        root.addView(stage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        // Only the strip over a camera cut-out or status bar is the root's own: black too, and a pull may start there.
        root.setOnTouchListener((v, e) -> above(e));
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                sight.view(r - l - besideKeys(), b - t - underKeys());
                main.post(() -> sidesPlace(false));
                if (phone) main.post(this::placePhoneKeys);
                place();
                ready = r > l;
                if (ready && watch == null && !asking) watchNow();
                if (omniOn && wide() != or - ol > ob - ot) main.post(this::omniTurned);
                if (locked()) main.post(this::lockPlace);
            }
        });
        setContentView(root);
        if (!phone) loud = new PortalFarVolume(this, (command, then) -> send(command, then::with, why -> then.with(null)));
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            keys(Math.max(0, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom - i.bottom),
                    insets.isVisible(WindowInsetsCompat.Type.ime()));
            return WindowInsetsCompat.CONSUMED;
        });
        PortalZoom.Door door = PortalZoom.take();
        if (door != null) {
            zoom = new PortalZoom(this, door, () -> picW > 0 ? pictureNow() : null, computer, this::arrived);
            if (sides != null) sides.setAlpha(0);
            addContentView(zoom, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            zoom.grow();
        }
        cover("Asking " + computer + "…", false);
    }

    /** The desktop has opened: the signs beside it come last. */
    private void arrived() {
        if (sides == null || leaving) return;
        sides.animate().alpha(1).setDuration(still() ? 0 : 450);
        if (shown && !still()) sides.joybot.laugh();
    }

    private void tooLong() {
        if (shown || leaving) return;
        if (zoom != null) zoom.drop();
        panel.setVisibility(View.VISIBLE);
    }

    /** Where the live picture is, in the window. */
    private android.graphics.RectF pictureNow() {
        int[] at_ = new int[2];
        stage.getLocationInWindow(at_);
        float l = at_[0] + (float) sight.left(), t = at_[1] + (float) sight.top();
        return new android.graphics.RectF(l, t, l + (float) sight.width(), t + (float) sight.height());
    }

    /** Leaving goes back the way it came, when the page it came from still fits. */
    @Override public void finish() {
        if (zoom == null || leaving || !zoom.fits() || !shown && zoom.getVisibility() != View.VISIBLE || !surface.getHolder().getSurface().isValid()) {
            boolean own = leaving, turned = zoom != null && !zoom.fits();       // its place on the page is no longer there
            super.finish();
            if (own || turned) overridePendingTransition(0, turned ? R.anim.fade_out_quick : R.anim.portal_stay);
            return;
        }
        leaving = true;
        main.postDelayed(() -> { if (!isFinishing()) finish(); }, 1500);       // whatever becomes of the picture on its way: it ends
        letGo();
        typeEnd();
        if (!shown) {                               // it had not come yet: the picture just goes back
            zoom.shrink(null, picW > 0 ? pictureNow() : null, this::finish);
            return;
        }
        android.graphics.RectF from = pictureNow();
        Bitmap last = Bitmap.createBitmap(Math.max(1, picW / 2), Math.max(1, picH / 2), Bitmap.Config.RGB_565);
        try {
            android.view.PixelCopy.request(surface, last, result -> {
                if (isDestroyed()) return;
                zoom.shrink(result == android.view.PixelCopy.SUCCESS ? last : null, from, this::finish);
            }, main);
        } catch (IllegalArgumentException e) {
            finish();
        }
    }

    private Button add(LinearLayout to_, String words, View.OnClickListener act) {
        Button b = PortalSkin.button(this, words, PortalSkin.Icon.NONE, false);
        b.setOnClickListener(act);
        to_.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    // ---------------------------------------------------------------- the bar and its list

    /** Both lie over the picture: showing and hiding them never moves or resizes it. */
    private void addBar() {
        hint = PortalBarView.hint(this);
        FrameLayout.LayoutParams h = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        h.setMargins(dp(12), dp(12), dp(12), 0);
        stage.addView(hint, h);

        top = new PortalBarView.Top(this, () -> {
            bar.show(SystemClock.uptimeMillis());
            showBar();
        });
        top.sign(R.drawable.ic_portal_back, R.string.portal_live_back, v -> finish());
        top.title();
        top.name.setText(computer);
        ear = top.sign(R.drawable.ic_portal_ear_off, R.string.portal_live_sound_off, v -> {
            list(false);
            listen();
            if (soundWanted) volume.heard(ear);
            if (soundWanted && !getPreferences(MODE_PRIVATE).getBoolean("volume_told", false)) {
                getPreferences(MODE_PRIVATE).edit().putBoolean("volume_told", true).apply();
                volume.hint(ear);
            }
        });
        volume = new PortalVolume(this, hears);
        volume.on(ear);
        glass = top.sign(R.drawable.ic_portal_touch, R.string.portal_omni_touch, v -> glass(!sight.pad));
        glass.setVisibility(View.GONE);
        ImageButton write = top.sign(R.drawable.ic_portal_keys, R.string.portal_live_type, v -> {
            list(false);
            write();
        });
        if (phone) {                                // it gives no sound, and Type stands with its keys
            ear.setVisibility(View.GONE);
            write.setVisibility(View.GONE);
        }
        top.sign(R.drawable.ic_portal_frame, R.string.portal_live_full, v -> full(!full));
        moreSign = top.sign(R.drawable.ic_portal_more, R.string.portal_live_more, v -> {
            boolean open = naming || !bar.open();
            list(false);
            list(open);
        });
        stage.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48), Gravity.TOP));

        outside = new View(this);
        outside.setContentDescription(getString(R.string.portal_live_close));
        outside.setOnClickListener(v -> list(false));
        outside.setVisibility(View.GONE);
        stage.addView(outside);
        stage.addView(volume, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(PortalVolume.TALL), Gravity.TOP));

        jump = new PortalJump(this, this::jump);
        jump.setVisibility(View.GONE);
        FrameLayout.LayoutParams j = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        j.setMargins(dp(40), dp(48), dp(8), dp(8));
        stage.addView(jump, j);

        menu = new PortalBarView.Menu(this);
        menu.row(getString(R.string.portal_live_turn), null, v -> {
            list(false);
            setRequestedOrientation(getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        });
        menu.row(getString(R.string.portal_live_whole), null, v -> {
            list(false);
            sight.whole();
        });
        LinearLayout which = menu.row(getString(R.string.portal_live_screen, 1), null, v -> {
            list(false);
            nextScreen();
        });
        screenWords = (TextView) which.getChildAt(0);
        screenRow = which;
        screenRow.setVisibility(View.GONE);
        toggle(R.string.portal_live_map, mapWanted, on -> {
            mapWanted = on;
            getPreferences(MODE_PRIVATE).edit().putBoolean("map", on).apply();
            place();
        });
        if (phone) {
            menu.row(getString(R.string.portal_far_taps), null, v -> {
                list(false);
                PortalOmniSheet.list(this, getString(R.string.portal_far_taps),
                        java.util.Collections.singletonList(getString(R.string.portal_far_taps_how, computer)), i -> { });
            });
        } else {
            addComputerRows();
        }
        menu.setVisibility(View.GONE);
        FrameLayout.LayoutParams m = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        m.setMargins(0, dp(48), dp(4), dp(8));
        stage.addView(menu, m);
    }

    /** Which others there are to go to. With none, the name is only a name. */
    private void others(@Nullable JSONArray devices) {
        others = PortalJump.others(devices, to);
        top.named(getString(R.string.portal_jump, computer), others.isEmpty() ? null : v -> names());
        if (!naming) return;
        if (others.isEmpty()) list(false);
        else jump.show(others);
    }

    private void names() {
        boolean open = !naming;
        list(false);
        if (!open) return;
        naming = true;
        jump.show(others);
        list(true);
        jump.drop();
    }

    /** Over to another one's screen. This one is let go of first, and heard on over there when it was heard here. */
    private void jump(PortalJump.Other other) {
        if (leaving) return;
        leaving = stopped = true;
        boolean heard = soundWanted && !other.phone;
        list(false);
        typeEnd();
        letGo();
        unhear();
        stopWatch();
        startActivity((other.phone ? phone(this, other.id, other.name) : intent(this, other.id, other.name)).putExtra(HEAR, heard));
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void addComputerRows() {
        paceRow = (TextView) menu.row(getString(R.string.portal_pace), PortalBarView.Menu.onOff(this), v -> {
            list(false);
            java.util.List<String> steps = new java.util.ArrayList<>();
            for (int n : PortalPace.STEPS) steps.add(n + "%");
            PortalOmniSheet.list(this, getString(R.string.portal_pace_how), steps, i -> {
                setPace(PortalPace.STEPS[i] / 100.0);
                paceSays();
            });
        }).getChildAt(1);
        setPace(PortalPace.of(this, to, true));
        toggle(R.string.portal_live_hide, false, on -> {
            hide = on;
            wishes();
        });
        toggle(R.string.portal_live_lock, false, on -> {
            lock = on;
            wishes();
        });
        omniRows.add(toggle(R.string.portal_omni_reverse, omni.reversed, on -> {
            omni.reversed = on;
            getPreferences(MODE_PRIVATE).edit().putBoolean("omni_reverse", on).apply();
        }));
        omniRows.add(toggle(R.string.portal_omni_side, omniRight, on -> {
            omniRight = on;
            getPreferences(MODE_PRIVATE).edit().putBoolean("omni_right", on).apply();
            omniPlace();
        }));
        omniRows.add(toggle(R.string.portal_omni_pink, getPreferences(MODE_PRIVATE).getBoolean("omni_pink", false), on -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("omni_pink", on).apply();
            omni.pinkNames(on);
        }));
    }

    private interface Flag {
        void set(boolean on);
    }

    /** A row with On or Off at the right. Returns what shows a change that came from elsewhere. */
    private Flag toggle(int words, boolean first, Flag flag) {
        TextView right = PortalBarView.Menu.onOff(this);
        right.setText(first ? R.string.portal_live_on : R.string.portal_live_off);
        boolean[] on = {first};
        Flag[] show = {null};
        LinearLayout row = menu.row(getString(words), right, v -> {
            show[0].set(!on[0]);
            flag.set(on[0]);
            list(false);
        });
        show[0] = now -> {
            on[0] = now;
            right.setText(now ? R.string.portal_live_on : R.string.portal_live_off);
            right.setTextColor(now ? PortalLook.tones()[0] : PortalSkin.DIM);
            row.setContentDescription(getString(words) + ", " + right.getText());
        };
        show[0].set(first);
        return show[0];
    }

    // ---------------------------------------------------------------- beside the picture, while the phone lies on its side

    /** Everything that stands on the wall at both sides; null for another phone, which has its own few keys. */
    @Nullable private PortalSides sides;
    @Nullable private PortalKeyPanel keyPanel;
    /** They stand there now, and the bar along the top does not. */
    private boolean beside;
    private boolean lefty, keysOut, wasCovered, typed;
    @Nullable private PortalJoybot joybot;
    private boolean joybotOut;
    private final PortalZones[] zones = new PortalZones[3];
    /** What the next click is instead of a left one, from which place, and whether it stays so. */
    @Nullable private PortalZones next;
    private boolean nextStays;
    private long zoneAt;

    private void addSides() {
        android.content.SharedPreferences kept = getPreferences(MODE_PRIVATE);
        lefty = kept.getBoolean("lefty", com.fadcam.ui.faditor.tools.DrawerPlace.left(this));
        for (int i = 0; i < 3; i++) zones[i] = PortalZones.of(kept.getString("zone" + i, ""), i);
        sides = new PortalSides(this, hears, new PortalSides.Act() {
            @Override public void back() {
                finish();
            }

            @Override public void joybot(View from) {
                callJoybot(from);
            }

            @Override public void ear() {
                listen();
                if (soundWanted) sides.wedge.heard();
            }

            @Override public void glass() {
                PortalScreenActivity.this.glass(!sight.pad);
            }

            @Override public void keys() {
                keysOut(true);
            }

            @Override public void zone(int place) {
                PortalScreenActivity.this.zone(place);
            }

            @Override public void choose(int place) {
                PortalScreenActivity.this.choose(place);
            }

            @Override public void touched() {
                bar.show(SystemClock.uptimeMillis());
                showBar();
            }
        });
        sides.glass.setVisibility(View.INVISIBLE);
        keyPanel = new PortalKeyPanel(this, omni, this::write, () -> {
            if (typingOn) typeEnd();
            keysOut(false);
        });
        keyPanel.setVisibility(View.GONE);
        keyPanel.lefty(lefty);
        omni.also = () -> {
            keyPanel.show();
            zonesShow();
            if (typed == boxed() || !beside) return;
            typed = !typed;                         // the first letter in the box brings it, the last one gone takes it away
            omniPlace();
            sidesPlace(true);
        };
        int under = stage.indexOfChild(outside);
        stage.addView(keyPanel, under, new FrameLayout.LayoutParams(dp(PortalZones.TWO), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
        stage.addView(sides, under, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sides.setVisibility(View.GONE);
        sides.lefty(lefty);
        zonesShow();
    }

    /** Words stand in the box: only then it comes over the foot of the picture, and the columns make room for it. */
    private boolean boxed() {
        return omniOn && typingOn && omni.keys.showsDraft();
    }

    private double free() {
        float d = getResources().getDisplayMetrics().density;
        return PortalZones.free(stage.getWidth(), stage.getHeight(), picW, picH) / d;
    }

    /** The whole of it again, after the phone was turned, the picture changed its shape, or keys or Joybot came or went. */
    private void sidesPlace(boolean gently) {
        if (sides == null || stage.getWidth() == 0) return;
        double room = free();
        boolean now = wide() && !locked() && PortalZones.fits(room), out_ = now && (keysOut || typingOn);
        if (now != beside) {
            beside = now;
            naming = false;
            list(false);
            hint.setVisibility(View.GONE);
            bar.wrong(!now && (slow || !shown), SystemClock.uptimeMillis());
            FrameLayout.LayoutParams j = (FrameLayout.LayoutParams) jump.getLayoutParams();
            j.gravity = Gravity.TOP | (now && lefty ? Gravity.END : Gravity.START);
            j.setMargins(dp(now ? PortalZones.COL : 40), dp(now ? 8 : 48), dp(now ? PortalZones.COL : 8), dp(8));
            jump.setLayoutParams(j);
            omniPlace();
            int seen = getPreferences(MODE_PRIVATE).getInt("sides_told", 0);
            if (now && seen < 3) {                  // what the three marks are, the first times
                getPreferences(MODE_PRIVATE).edit().putInt("sides_told", seen + 1).apply();
                sides.tell();
            }
        }
        sides.wide(PortalZones.column(room));
        sides.setVisibility(now ? View.VISIBLE : View.GONE);
        sides.glass.setVisibility(omniOn ? View.VISIBLE : View.INVISIBLE);
        boolean panel_ = out_ && omniOn && !boxed();
        if (panel_) {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) keyPanel.getLayoutParams();
            int w = dp((int) PortalZones.keys(room)), side = lefty ? Gravity.LEFT : Gravity.RIGHT;
            if (p.width != w || p.gravity != side) {
                p.width = w;
                p.gravity = side;
                keyPanel.setLayoutParams(p);
            }
        }
        boolean was = keyPanel.getVisibility() == View.VISIBLE;
        if (panel_ != was) {
            keyPanel.animate().cancel();
            keyPanel.setVisibility(panel_ ? View.VISIBLE : View.GONE);
            if (panel_ && gently && !still()) {
                keyPanel.setTranslationX((lefty ? -1 : 1) * keyPanel.getLayoutParams().width);
                keyPanel.animate().translationX(0).setDuration(240).setInterpolator(new android.view.animation.OvershootInterpolator(.8f));
            } else {
                keyPanel.setTranslationX(0);
            }
        }
        if (panel_) keyPanel.show();
        boolean chatLeft = joybotOut && com.fadcam.ui.lobby.JoybotArrival.place(this, 0)
                == com.fadcam.ui.lobby.arrival.ChatPlace.Kind.LEFT;
        double lean = joybotOut && now ? chatLeft ? 1 : -1 : PortalZones.lean(room, out_, lefty);
        sight.lean(lean, !gently || still());
        place();
        spring();
        sidesShow();
    }

    /** Enlarged, the picture lies under them: then they come only when asked for, as the bar does. */
    private boolean covered() {
        return sight.zoom() > 1.02 && (sight.left() < dp(PortalZones.COL) / 2f
                || sight.left() + sight.width() > stage.getWidth() - dp(PortalZones.COL) / 2f);
    }

    private void sidesShow() {
        if (sides == null || !beside) return;
        wasCovered = covered();
        boolean replaced = keysOut && omniOn || typingOn;
        // His chat stands where the signs are, and the picture where the places are.
        sides.show(!joybotOut && (!wasCovered || bar.shown()), replaced, still());
    }

    private boolean still() {
        return PortalOmniNames.still(this);
    }

    private void keysOut(boolean on) {
        if (!omniOn) {                              // it knows no keys of ours: then it is the phone's keyboard at once
            write();
            return;
        }
        keysOut = on;
        sidesPlace(true);
    }

    private void lefty(boolean on) {
        lefty = on;
        getPreferences(MODE_PRIVATE).edit().putBoolean("lefty", on).apply();
        sides.lefty(on);
        keyPanel.lefty(on);
        beside = false;                             // all of it is placed anew
        sidesPlace(false);
        omniPlace();
    }

    // the three places

    private void zone(int place) {
        PortalZones z = zones[place];
        long now = SystemClock.uptimeMillis();
        if (z.click()) {
            boolean twice = next == z && !nextStays && now - zoneAt < 350;
            zoneAt = now;
            if (sight.pad) {                        // the pointer stands somewhere already: it clicks there
                clicks(z);
            } else if (twice) {
                nextStays = true;
            } else {
                next = next == z ? null : z;
                nextStays = false;
            }
        } else if (z.held()) {
            omni.keys.hold(z.send);
        } else {
            work();
            omni.keys.shortcut(z.send);
        }
        zonesShow();
    }

    private void clicks(PortalZones z) {
        String b = z == PortalZones.RIGHT ? "right" : z == PortalZones.MIDDLE ? "middle" : "left";
        for (int i = z == PortalZones.DOUBLE ? 2 : 1; i > 0; i--) {
            waiting.button(b, true);
            waiting.button(b, false);
        }
        if (omniOn) omni.keys.clicked();
    }

    /** The click that was asked for, in place of a left one. Dragging with it works as well. */
    private void instead(boolean down) {
        PortalZones z = next;
        if (z == PortalZones.DOUBLE) {
            if (down) return;
            clicked(true);
            clicks(z);
        } else {
            waiting.button(z == PortalZones.RIGHT ? "right" : "middle", down);
            if (down) return;
            if (omniOn) omni.keys.clicked();
        }
        if (!nextStays) next = null;
        zonesShow();
    }

    private void zonesShow() {
        if (sides == null) return;
        String[] names = getResources().getStringArray(R.array.portal_zones), says = getResources().getStringArray(R.array.portal_zones_say);
        for (int i = 0; i < 3; i++) {
            PortalZones z = zones[i];
            int lit = z.click() ? next != z ? 0 : nextStays ? 2 : 1 : z.held() && omni.keys.lit(z.send) != PortalKeys.OFF ? 2 : 0;
            sides.zone(i, names[z.ordinal()], says[z.ordinal()], lit);
        }
    }

    private void choose(int place) {
        PortalOmniSheet.list(this, getString(R.string.portal_zone_choose),
                java.util.Arrays.asList(getResources().getStringArray(R.array.portal_zones_say)), i -> zoneIs(place, PortalZones.values()[i]));
    }

    private void zoneIs(int place, PortalZones z) {
        zones[place] = z;
        next = null;
        getPreferences(MODE_PRIVATE).edit().putString("zone" + place, z.id).apply();
        zonesShow();
    }

    // Joybot, and what he can set here

    private void callJoybot(View from) {
        if (joybot == null) {
            joybot = new PortalJoybot(this, null, hub, (name, data) -> {
                if ("joybot_leaves".equals(name) || "joybot_closed".equals(name)) {
                    if (!joybotOut) return;
                    joybotOut = false;              // the picture comes back while he flies home
                    joybot.seat(beside ? sides.joybot : moreSign);
                    bars();
                    sidesPlace(true);
                } else if ("joybot_set".equals(name) && data instanceof JSONObject) {
                    joybotSet((JSONObject) data);
                }
            });
        }
        typeEnd();
        JSONObject card = card();
        int[] at_ = new int[2], of = new int[2];
        from.getLocationInWindow(at_);
        stage.getLocationInWindow(of);
        float d = getResources().getDisplayMetrics().density;
        try {
            card.put("from", new JSONArray().put((int) ((at_[0] - of[0]) / d)).put((int) ((at_[1] - of[1]) / d))
                    .put((int) (from.getWidth() / d)).put((int) (from.getHeight() / d)));
        } catch (JSONException e) {
            FLog.w("Portal", "where Joybot's sign is could not be said");
        }
        joybot.open(card, stage);
        joybotOut = joybot.chat.isOpen();
        sidesPlace(true);
    }

    private JSONObject card() {
        java.util.List<String> names = java.util.Arrays.asList(getResources().getStringArray(R.array.portal_zones_say));
        return PortalScreenCard.make(this, new PortalScreenCard.Now() {
            {
                name = computer;
                lefty = PortalScreenActivity.this.lefty;
                map = mapWanted;
                hide = PortalScreenActivity.this.hide;
                lock = PortalScreenActivity.this.lock;
                reversed = omni.reversed;
                pace = PortalPace.percent(paced);
                screen = screens.length() > 1 ? at + 1 : 0;
                zones = PortalScreenActivity.this.zones;
                zoneNames = names;
                more = !others.isEmpty();
            }
        });
    }

    private void joybotSet(JSONObject d) {
        String id = d.optString("id"), value = d.optString("value");
        boolean on = d.optBoolean("value");
        android.content.SharedPreferences.Editor keep = getPreferences(MODE_PRIVATE).edit();
        switch (id) {
            case "lefty":
                lefty(on);
                break;
            case "map":
                mapWanted = on;
                keep.putBoolean("map", on).apply();
                place();
                break;
            case "hide":
                hide = on;
                wishes();
                break;
            case "lock":
                lock = on;
                wishes();
                break;
            case "reverse":
                omni.reversed = on;
                keep.putBoolean("omni_reverse", on).apply();
                break;
            case "pace":
                setPace(Integer.parseInt(value) / 100.0);
                break;
            case "screen":
                nextScreen();
                break;
            case "wall":
            case "wallc":
                PortalLook.set(this, id, d.optInt("value") / 100f);
                if (stage.getParent() instanceof View) ((View) stage.getParent()).setBackground(PortalSkin.wall(this));
                return;                             // his finger is still on the slider: the rows stay as they are
            case "jump":
                joybot.chat.back();
                main.postDelayed(PortalScreenActivity.this::names, 500);
                return;
            case "whole":
                sight.whole();
                break;
            case "turn":
                joybot.chat.back();
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                return;
            default:
                if (id.startsWith("zone")) zoneIs(id.charAt(4) - '0', PortalZones.of(value, id.charAt(4) - '0'));
        }
        joybot.update(card());
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (joybot != null) joybot.chat.onTouch(e);
        return super.dispatchTouchEvent(e);
    }

    @Override public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        bars();
        if (joybot != null) joybot.chat.onConfigurationChanged(c);
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has && stage != null) bars();
    }

    @Override protected void onPause() {
        if (joybot != null) joybot.chat.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (joybot != null) joybot.onResume();
    }

    @Override protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        if (joybot != null) joybot.chat.onActivityResult(request, result, data);
    }

    @Override public void onRequestPermissionsResult(int request, @NonNull String[] names, @NonNull int[] grants) {
        super.onRequestPermissionsResult(request, names, grants);
        if (joybot != null) joybot.chat.onRequestPermissionsResult(request, names, grants);
    }

    // the spring

    private long sprang;
    private boolean springing;
    private final android.view.Choreographer.FrameCallback springs = this::spring;

    /** Something is on its way: a step for every picture of the phone, until it is there. */
    private void spring() {
        if (springing || !sight.moving()) return;
        if (still()) {
            springing = true;
            sight.arrive();
            springing = false;
            return;
        }
        springing = true;
        sprang = System.nanoTime();
        android.view.Choreographer.getInstance().postFrameCallback(springs);
    }

    private void spring(long now) {
        double gone = Math.max(0, now - sprang) / 1e9;
        sprang = now;
        if (!isDestroyed() && sight.moving()) {
            sight.step(gone);
            if (sight.moving()) {
                android.view.Choreographer.getInstance().postFrameCallback(springs);
                return;
            }
        }
        springing = false;
    }

    // ---------------------------------------------------------------- its sound

    private void hear() {
        if (!started) return;
        if (sound == null) sound = new PortalSound(this, () -> main.post(this::soundOff));
        sound.start();
        PortalVideo.INSTANCE.sound = sound;
        send("{\"cmd\":\"listen\",\"args\":{\"to\":" + JSONObject.quote(to) + "}}", null, why -> {
            if (!soundWanted) return;
            soundOff();
            say(why);
        });
    }

    private final PortalVolume.Ear hears = new PortalVolume.Ear() {
        @Override public boolean hears() {
            return soundWanted;
        }

        @Override public void hear() {
            ear(true);
            PortalScreenActivity.this.hear();
        }

        @Override public void hush() {
            soundOff();
        }
    };

    /** The ear was tapped. */
    private void listen() {
        ear(!soundWanted);
        if (soundWanted) hear();
        else unhear();
    }

    private void unhear() {
        if (sound == null || PortalVideo.INSTANCE.sound != sound) return;
        PortalVideo.INSTANCE.sound = null;
        sound.stop();
        send("{\"cmd\":\"listen_stop\"}");
    }

    /** Lit while it is heard here; gray and crossed out while not. */
    private void ear(boolean on) {
        soundWanted = on;
        ear.setImageResource(on ? R.drawable.ic_portal_ear : R.drawable.ic_portal_ear_off);
        String now = getString(on ? R.string.portal_live_sound_on : R.string.portal_live_sound_off);
        ear.setContentDescription(now);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(ear, now);
        if (sides == null) return;
        sides.ear.says(on ? R.drawable.ic_side_ear : R.drawable.ic_side_ear_off, on ? R.string.portal_live_sound_on : R.string.portal_live_sound_off);
        sides.wedge.look();
    }

    private void soundOff() {
        ear(false);
        unhear();
    }

    private void sound(boolean on, String why) {
        if (on || !soundWanted) return;
        if ("asked".equals(why)) {
            say(getString(R.string.portal_sound_asked, computer));
            return;
        }
        soundOff();
        int words = "not_allowed".equals(why) ? R.string.portal_sound_not_allowed
                : "no_sound".equals(why) ? R.string.portal_sound_none
                : "not_direct".equals(why) ? R.string.portal_sound_not_direct
                : "busy".equals(why) ? R.string.portal_sound_busy : R.string.portal_sound_lost;
        say(getString(words, computer));
    }

    /** The phone's volume buttons turn the computer, unless it is heard here. */
    private PortalFarVolume loud;

    @Override public boolean dispatchKeyEvent(@NonNull android.view.KeyEvent e) {
        boolean taken = loud != null && loud.key(e, soundWanted || watch == null) || super.dispatchKeyEvent(e);
        if (sides != null) main.post(sides.wedge::look);
        return taken;
    }

    private void wishes() {
        String id = watch;
        if (id != null) send("{\"cmd\":\"watch_wishes\",\"args\":{\"watch\":" + JSONObject.quote(id)
                + ",\"hide\":" + hide + ",\"lock\":" + lock + "}}");
    }

    // ---------------------------------------------------------------- the small map

    private void addMap() {
        mapWanted = getPreferences(MODE_PRIVATE).getBoolean("map", true);
        map = new PortalMiniMap(this, surface, (u, v) -> sight.center(u, v));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(132) + 2 * PortalMiniMap.room(this), dp(74),
                Gravity.BOTTOM | Gravity.END);
        p.setMargins(0, 0, 0, 0);                   // the room for its light is its margin
        stage.addView(map, p);
    }

    /** It shows only while a part of the screen is out of sight. */
    private void showMap() {
        ViewGroup.LayoutParams p = map.getLayoutParams();
        int tall = picW > 0 ? Math.min(dp(132), Math.max(dp(40), dp(132) * picH / picW)) + 2 * PortalMiniMap.room(this)
                : p.height;
        if (p.height != tall) {
            p.height = tall;
            map.setLayoutParams(p);
        }
        map.setTranslationY((float) -lift);
        map.set(mapWanted && watch != null && picW > 0 && sight.zoom() > 1.05, sight.seen());
    }

    // ---------------------------------------------------------------- the keys for a phone

    /** Back, Home, Recent and typing, on the wall and never on the picture. */
    private void addPhoneKeys() {
        // The keys a PC sends for the same three (portal/windows/ui/far.js).
        phoneKeys = new PortalPhoneBar(this, () -> press("escape"), () -> press("win"), () -> press("menu"), this::write);
        stage.addView(phoneKeys);
        placePhoneKeys();
    }

    private void press(String key) {
        if (watch == null || !shown) return;
        if (typingOn && "escape".equals(key)) {
            typing.key(key);                        // what was typed goes before it
            return;
        }
        typeEnd();
        carry(PortalTyper.key(key), "");
    }

    private int besideKeys() {
        return !wide() ? 0 : phone ? dp(PortalPhoneBar.WIDE) : locked() ? dp(LOCK_WIDE) : 0;
    }

    private int underKeys() {
        return phone && !wide() ? dp(PortalPhoneBar.TALL) : 0;
    }

    /** Upright a row at the bottom, the keyboard coming in under it. On its side a column at the right. */
    private void placePhoneKeys() {
        boolean lying = wide();
        phoneKeys.lying(lying);
        phoneKeys.setLayoutParams(new FrameLayout.LayoutParams(
                lying ? dp(PortalPhoneBar.WIDE) : ViewGroup.LayoutParams.MATCH_PARENT,
                lying ? ViewGroup.LayoutParams.MATCH_PARENT : dp(PortalPhoneBar.TALL), Gravity.BOTTOM | Gravity.END));
        for (View over_ : new View[]{strip, map}) {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) over_.getLayoutParams();
            p.setMargins(0, 0, besideKeys(), underKeys());
            over_.setLayoutParams(p);
        }
        lift();
    }

    // ---------------------------------------------------------------- typing over the picture

    private void write() {
        if (locked()) {                             // words of the omnibar would go nowhere
            lockBox.turn();
            main.post(this::lift);
            return;
        }
        if (typingOn) {
            typeEnd();
            return;
        }
        // A phone tells of no pointer: the last tap is where one means to type.
        fieldV = phone ? clickV : cursorOn ? cursorV : -1;
        type(false, "password".equals(field));
    }

    /** One slim box and Enter, right above the keyboard. The picture stays live and only moves up as far as needed. */
    private void addTyping() {
        typing = new PortalTyping(this, this);
        PortalSkin.Lines edge = new PortalSkin.Lines(this, PortalSkin.Icon.NONE, false);
        edge.field = true;
        typing.box.setBackground(edge);
        typing.box.setPadding(dp(14), dp(8), dp(14), dp(8));
        typing.box.setMinHeight(dp(44));
        typing.box.setTextSize(16);
        strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(8), dp(4), dp(8), dp(4));
        strip.setBackgroundColor(0xE605030F);
        strip.setClickable(true);
        strip.addView(typing.box, new LinearLayout.LayoutParams(0, dp(44), 1));
        Button enter = add(strip, getString(R.string.portal_type_enter), v -> typing.enter());
        ((LinearLayout.LayoutParams) enter.getLayoutParams()).setMarginStart(dp(8));
        strip.setVisibility(View.GONE);
        stage.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        strip.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot && typingOn) main.post(this::lift);
        });
    }

    /** On its side the strip is only as wide as it needs, so that a floating keyboard and it hide little. */
    private void type(boolean auto, boolean password) {
        main.removeCallbacks(fieldLeft);
        byField = auto;
        if (omniOn) {
            if (fieldV >= 0 || !typingOn) sight.focus(Math.max(0, fieldV));
            hidden(password);
            typingOn = omniOut = true;
            keysSeen = false;
            omniPlace();
            sidesPlace(true);
            typed = boxed();
            omni.box.requestFocus();
            android.view.inputmethod.InputMethodManager glassKeys =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            omni.box.post(() -> {
                if (typingOn && glassKeys != null) glassKeys.showSoftInput(omni.box, 0);
                if (beside) main.postDelayed(this::bars, 400);      // a floating one says nothing when it is there
            });
            main.post(this::lift);
            return;
        }
        if (fieldV >= 0 || !typingOn) sight.focus(Math.max(0, fieldV));
        if (typing.hidden() != password || !typingOn) typing.hide(password);
        if (typingOn) {
            lift();
            return;
        }
        typingOn = true;
        keysSeen = false;
        ViewGroup.LayoutParams p = strip.getLayoutParams();
        p.width = stage.getWidth() > stage.getHeight() ? Math.min(stage.getWidth() - besideKeys(), dp(480))
                : ViewGroup.LayoutParams.MATCH_PARENT;
        strip.setLayoutParams(p);
        strip.setVisibility(View.VISIBLE);
        typing.box.requestFocus();
        typing.changed();
        android.view.inputmethod.InputMethodManager keys =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        typing.box.post(() -> {
            if (typingOn && keys != null) keys.showSoftInput(typing.box, 0);
        });
        main.post(this::lift);
    }

    /** The keyboard slides out of the way, and the picture goes back to where it was. */
    private void typeEnd() {
        if (!typingOn) return;
        typingOn = false;
        if (omniOn) {
            hidden(false);
            android.view.inputmethod.InputMethodManager glassKeys =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (glassKeys != null) glassKeys.hideSoftInputFromWindow(omni.box.getWindowToken(), 0);
            if (wide()) omniOut = false;
            bars();
            omniPlace();
            sidesPlace(true);
            lift();
            return;
        }
        typing.rest();
        typing.lock();
        typing.close();
        if (typing.hidden()) typing.hide(false);
        typing.close();
        android.view.inputmethod.InputMethodManager keys =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keys != null) keys.hideSoftInputFromWindow(typing.box.getWindowToken(), 0);
        typing.box.clearFocus();
        lift();
    }

    /** How tall the keyboard is over the stage (nothing when it floats), and whether it is out. */
    private void keys(int tall, boolean out_) {
        keysTall = tall;
        if (locked() && lockBox.writing()) {
            if (out_) {
                keysSeen = true;
            } else if (keysSeen) {
                keysSeen = false;
                lockBox.numbers();
            }
        }
        if (typingOn) {
            if (out_) {
                keysSeen = true;
                if (beside) main.post(this::bars);  // it brought the phone's own bars along
            } else if (keysSeen) {
                main.postDelayed(() -> {            // turning the phone takes it away for a moment too
                    WindowInsetsCompat now = ViewCompat.getRootWindowInsets(stage);
                    if (typingOn && now != null && !now.isVisible(WindowInsetsCompat.Type.ime())) typeEnd();
                }, 350);
            }
        }
        lift();
    }

    private void lift() {
        double goal = locked() ? (lockBox.writing() ? keysTall : 0) + (wide() ? 0 : lockBox.getHeight())
                : omniOn && beside ? typingOn ? keysTall + (boxed() ? omni.getHeight() : 0) : 0 : omniOn ? (typingOn ? keysTall : 0) + (wide() && !typingOn || !omniOut ? 0 : omni.getHeight())
                : typingOn ? keysTall + strip.getHeight() : 0;
        if (phoneKeys != null) phoneKeys.writing(typingOn);
        if (lifting != null) lifting.cancel();
        if (Math.abs(goal - lift) < 1) {
            lifted(goal);
            return;
        }
        lifting = android.animation.ValueAnimator.ofFloat((float) lift, (float) goal);
        lifting.setDuration(180);
        lifting.addUpdateListener(a -> lifted((float) a.getAnimatedValue()));
        lifting.start();
    }

    private void lifted(double px) {
        lift = px;
        sight.cover(px);
        if (keyPanel != null) keyPanel.setPadding(keyPanel.getPaddingLeft(), keyPanel.getPaddingTop(), keyPanel.getPaddingRight(),
                dp(6) + (beside ? (int) Math.round(px) : 0));
        if (locked()) {
            lockBox.setTranslationY((float) Math.min(0, (wide() ? 0 : lockBox.getHeight()) - px));
            place();
            return;
        }
        if (omniOn) {
            omni.setTranslationY((float) Math.min(0, omni.getHeight() - px));
            place();
            if (picW > 0) omni.slid(pictureNow());
            return;
        }
        strip.setTranslationY((float) Math.min(0, strip.getHeight() - px));
        if (phoneKeys != null) phoneKeys.setTranslationY(wide() ? 0 : strip.getTranslationY());
        if (!typingOn && px < strip.getHeight()) strip.setVisibility(View.GONE);
        place();
    }

    /** A click over there: words typed so far belong to where the cursor was. */
    private void clicked(boolean left) {
        if (typingOn && !omniOn) typing.leaveSpot();
        if (!left) return;
        clickedAt = SystemClock.elapsedRealtime();
        main.removeCallbacks(fieldAgain);
        main.postDelayed(fieldAgain, 450);          // the same field again: no news of it comes
    }

    private void field(String now) {
        field = now;
        main.removeCallbacks(fieldLeft);
        if ("none".equals(now)) {
            if (typingOn && byField) main.postDelayed(fieldLeft, 450);
        } else if (SystemClock.elapsedRealtime() - clickedAt < 2500) {
            clickedAt = 0;
            fieldV = clickV;
            type(true, "password".equals(now));
        } else if (omniOn) {
            if (typingOn) hidden("password".equals(now));
        } else if (typingOn && typing.hidden() != "password".equals(now)) {
            typing.hide("password".equals(now));
        }
    }

    private void fieldLeft() {
        if (!typingOn || !"none".equals(field)) return;
        if (omniOn) {
            if (omni.keys.draft().isEmpty() && !omni.keys.armed()) typeEnd();
            return;
        }
        if (typing.pending()) typing.keep();        // they would land where nobody meant them
        else typeEnd();
    }

    @Override public void carry(java.util.List<JSONObject> list, String words) {
        if (out.isShutdown()) return;
        waiting.seal();
        PortalEngine engine = hub.engine;
        out.execute(() -> {
            String why = PortalTyper.send(engine::command, to, list, Thread::sleep);
            if (!why.isEmpty()) main.post(() -> {
                if (isDestroyed()) return;
                say(getString(R.string.portal_type_failed, why));
                if (!omniOn) typing.failed(words);
                else if (!words.isEmpty() && omni.keys.draft().isEmpty()) omni.keys.draft(words);
            });
        });
    }

    /** What stands in the box, and the picture itself, already say it. */
    @Override public void say(int words) { }

    @Override public void secret(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    // ---------------------------------------------------------------- the omnibar

    private final java.util.List<Flag> omniRows = new java.util.ArrayList<>();

    private boolean wide() {
        return stage.getWidth() > stage.getHeight();
    }

    private void addOmnibar() {
        desk = new PortalOmniDesk(this, computer, new PortalOmniDesk.Place() {
            @Override public void carry(java.util.List<JSONObject> events_, String words) {
                PortalScreenActivity.this.carry(events_, words);
            }

            @Override public void keyboard(boolean out_) {
                if (out_ && !typingOn) {
                    fieldV = cursorOn ? cursorV : -1;
                    type(false, "password".equals(field));
                } else if (!out_ && typingOn) {
                    typeEnd();
                } else if (!out_ && wide()) {
                    omniOut = false;
                    omniPlace();
                }
            }

            @Override public boolean writing() {
                return typingOn;
            }
        });
        omni = desk.bar;
        omni.colours(folders);
        omniRight = getPreferences(MODE_PRIVATE).getBoolean("omni_right", false);
        omni.setVisibility(View.GONE);
        stage.addView(omni, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));
        omni.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) main.post(this::lift);
        });
        PortalOmnibar.Cap mark = new PortalOmnibar.Cap(this);
        mark.set(new PortalKeys.Key(PortalKeys.Do.KEY, "\u2328", "", ""), null);
        mark.over(true);                            // it lies on the picture
        mark.setContentDescription(getString(R.string.portal_omni_open));
        mark.setOnClickListener(v -> {
            omniOut = true;
            omniPlace();
        });
        tab = mark;
        tab.setVisibility(View.GONE);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(48), dp(44), Gravity.BOTTOM | Gravity.START);
        p.setMargins(dp(8), 0, dp(8), dp(8));
        stage.addView(tab, p);
    }

    /** The phone was turned. On its side the bar would lie over the picture, so it goes away, unless he is typing. */
    private void omniTurned() {
        if (!omniOn || isFinishing()) return;
        omniOut = typingOn || !wide();
        omniPlace();
    }

    /** Upright it stays at the bottom, the keyboard coming in under it. On its side it is short, and away until asked for. */
    private void omniPlace() {
        if (omni == null) return;
        boolean lying = wide();
        if (!lying) omniOut = true;
        boolean right = beside ? !lefty : omniRight;
        int side = right && lying ? Gravity.END : Gravity.START;
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) omni.getLayoutParams();
        int w = lying ? Math.min(stage.getWidth(), dp(420)) : ViewGroup.LayoutParams.MATCH_PARENT;
        if (p.width != w || p.gravity != (Gravity.BOTTOM | side)) {
            p.width = w;
            p.gravity = Gravity.BOTTOM | side;
            omni.setLayoutParams(p);
            FrameLayout.LayoutParams t = (FrameLayout.LayoutParams) tab.getLayoutParams();
            t.gravity = Gravity.BOTTOM | side;
            tab.setLayoutParams(t);
            FrameLayout.LayoutParams m = (FrameLayout.LayoutParams) map.getLayoutParams();
            m.gravity = Gravity.BOTTOM | (right && lying ? Gravity.START : Gravity.END);
            map.setLayoutParams(m);
        }
        // Beside the picture the keys stand in columns; the bar comes only with words in its box. Until then it has to be there
        // for the phone's keyboard, but out of sight.
        boolean here = !beside || typingOn;
        omni.setVisibility(omniOn && omniOut && here && !locked() ? View.VISIBLE : View.GONE);
        omni.setTranslationX(beside && !boxed() ? 3 * Math.max(stage.getWidth(), stage.getHeight()) : 0);
        tab.setVisibility(omniOn && !omniOut && !beside && !locked() ? View.VISIBLE : View.GONE);
        main.post(this::lift);
        main.removeCallbacks(omniLook);
        main.post(omniLook);
    }

    private final Runnable omniLook = this::omniLook;
    @Nullable private Bitmap tiny;
    private boolean looking;

    /** What of the picture lies under the omnibar, very small and a few times a second: its names and sign are black or white by it. */
    private void omniLook() {
        main.removeCallbacks(omniLook);
        if (!omniOn || !omniOut || locked() || !started || isFinishing()) return;
        main.postDelayed(omniLook, 350);
        int[] at_ = new int[2];
        omni.getLocationInWindow(at_);
        android.graphics.RectF from = pictureNow();
        if (picW <= 0 || from.bottom <= at_[1] || !surface.getHolder().getSurface().isValid()) {
            omni.behind(null, null);
            return;
        }
        if (looking) return;
        if (tiny == null) tiny = Bitmap.createBitmap(128, 72, Bitmap.Config.ARGB_8888);
        looking = true;
        try {
            android.view.PixelCopy.request(surface, tiny, result -> {
                looking = false;
                if (result == android.view.PixelCopy.SUCCESS && !isDestroyed()) omni.behind(tiny, from);
            }, main);
        } catch (IllegalArgumentException e) {
            looking = false;
        }
    }

    /** Ask the computer to tell of its windows. One that cannot keeps the plain strip. */
    private void omniStart() {
        send("{\"cmd\":\"bar_watch\",\"args\":{\"to\":" + JSONObject.quote(to) + ",\"on\":true}}", data -> {
            if (!started || omniOn) return;
            if (typingOn) typeEnd();
            omniOn = true;
            omniOut = !wide();
            main.post(() -> sidesPlace(true));
            glass.setVisibility(View.VISIBLE);
            omni.show();
            omniPlace();
        }, why -> FLog.i("Portal", "no omnibar here: " + why));
    }

    private void omniEnd() {
        if (!omniOn) return;
        omni.keys.letGo();
        send("{\"cmd\":\"bar_watch\",\"args\":{\"to\":" + JSONObject.quote(to) + ",\"on\":false}}");
        omniOn = false;
        omniPlace();
        sidesPlace(false);
    }

    /**
     * News for the omnibar. Another phone's screen has none, and one piece comes for it all the same: "bar_let_go", each
     * time the connection to that phone ends.
     */
    private void omniSaid(String name, JSONObject d) {
        String wrong = PortalOmniDesk.heard(desk, name, d);
        if (wrong != null) say(wrong);
    }

    /** A password's box: no picture of it, nothing learned from it. */
    private void hidden(boolean on) {
        if (omni != null) omni.secret(on);
        secret(on);
    }

    private void glass(boolean pad) {
        letGo();
        sight.pad = pad;
        glass.setImageResource(pad ? R.drawable.ic_portal_trackpad : R.drawable.ic_portal_touch);
        String now = getString(pad ? R.string.portal_omni_trackpad : R.string.portal_omni_touch);
        glass.setContentDescription(now);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(glass, now);
        if (sides != null) sides.glass.says(pad ? R.drawable.ic_side_pad : R.drawable.ic_side_touch,
                pad ? R.string.portal_omni_trackpad : R.string.portal_omni_touch);
    }

    /** As a trackpad, zoomed in: the view goes with the pointer when that leaves it. */
    private void follow() {
        if (!sight.pad || !cursorOn || sight.zoom() <= 1.05) return;
        double[] s = sight.seen();
        if (cursorU < s[0] || cursorV < s[1] || cursorU > s[2] || cursorV > s[3]) sight.center(cursorU, cursorV);
    }

    private double turnX, turnY;

    /** While Orbit or Pan is lit, one finger holds that button and turns the view. True: the touch was that. */
    private boolean turned(MotionEvent e, int action) {
        if (!omniOn) return false;
        if (action == MotionEvent.ACTION_DOWN) {
            if (omni.keys.dragging() == null || !sight.pad && !sight.inside(e.getX(), e.getY())) return false;
            work();
            turnX = e.getX();
            turnY = e.getY();
            if (!sight.pad) pointer(sight.u(turnX), sight.v(turnY));
            turnButton = omni.keys.dragStart();
            waiting.button(turnButton, true);
            turning = true;
            return true;
        }
        if (!turning) return turnRest(action);
        if (action == MotionEvent.ACTION_MOVE) {
            if (sight.pad) {
                JSONObject s = screens.optJSONObject(at);
                double k = (s != null && s.optDouble("width") > 0 ? s.optDouble("width") : 1920) / sight.width();
                waiting.move((e.getX() - turnX) * k, (e.getY() - turnY) * k);
                turnX = e.getX();
                turnY = e.getY();
            } else {
                pointer(sight.u(e.getX()), sight.v(e.getY()));
            }
        } else {
            turn(action != MotionEvent.ACTION_UP);
        }
        return true;
    }

    private String turnButton = "";
    /** The rest of a touch that turned the view and got a second finger: it does nothing more. */
    private boolean turnedOut;

    private boolean turnRest(int action) {
        boolean was = turnedOut;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) turnedOut = false;
        return was;
    }

    private void turn(boolean cut) {
        if (!turning) return;
        turning = false;
        turnedOut = cut;
        waiting.button(turnButton, false);
        omni.keys.dragEnd();
        omni.keys.clicked();
    }

    private void list(boolean open) {
        if (!open) naming = false;
        bar.open(open, SystemClock.uptimeMillis());
        showBar();
    }

    /** Make what is seen match {@link PortalBar}, and set its clock. */
    private void showBar() {
        main.removeCallbacks(barTime);
        boolean open = bar.open();
        menu.setVisibility(open && !naming ? View.VISIBLE : View.GONE);
        jump.setVisibility(open && naming ? View.VISIBLE : View.GONE);
        outside.setVisibility(open ? View.VISIBLE : View.GONE);
        moreSign.setSelected(open && !naming);
        long fade = android.provider.Settings.Global.getFloat(getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1) == 0 ? 0 : 160;
        top.animate().cancel();
        sidesShow();
        if (bar.shown() && !beside) {
            if (top.getVisibility() != View.VISIBLE) {
                top.setAlpha(0);
                top.setVisibility(View.VISIBLE);
            }
            main.removeCallbacks(hintGone);
            hint.setVisibility(View.GONE);
            top.animate().alpha(1).setDuration(fade);
        } else if (top.getVisibility() == View.VISIBLE) {
            top.animate().alpha(0).setDuration(fade).withEndAction(() -> top.setVisibility(View.INVISIBLE));
        }
        long due = bar.dueIn(SystemClock.uptimeMillis());
        if (due >= 0) main.postDelayed(barTime, due);
    }

    /** The bar just went: what was said once on it is over, and the first two times, say how to get it back. */
    private void gone() {
        if (!slow && panel.getVisibility() != View.VISIBLE) top.word.setText("");
        if (beside && !covered() || !bar.hint()) return;
        getPreferences(MODE_PRIVATE).edit().putInt("bar_hints", bar.hintsGiven()).apply();
        main.post(() -> {
            if (bar.shown()) return;
            hint.setText(beside ? R.string.portal_side_hint : PortalBar.Black.room(sight.left(), sight.top(), dp(16))
                    ? R.string.portal_live_hint_tap : R.string.portal_live_hint);
            hint.setVisibility(View.VISIBLE);
            main.postDelayed(hintGone, 2500);
        });
    }

    /** The screen is being touched to work on it. */
    private void work() {
        if (bar.work()) {
            gone();
            showBar();
        }
    }

    /** A word after the name, about something wrong; the bar comes out to show it. */
    private void say(String words) {
        top.word.setText(words);
        if (beside && !covered() && sides.getVisibility() == View.VISIBLE) {    // on the wall: nothing lies over the picture
            if (keyPanel.getVisibility() == View.VISIBLE) keyPanel.say(words);
            else sides.say(words.equals(getString(R.string.portal_sound_not_direct)) ? getString(R.string.portal_sound_not_direct_short) : words);
            return;
        }
        if (beside) {
            hint.setText(words);
            hint.setVisibility(View.VISIBLE);
            main.removeCallbacks(hintGone);
            main.postDelayed(hintGone, 3500 + 30L * words.length());
            return;
        }
        bar.show(SystemClock.uptimeMillis());
        showBar();
    }

    private void slow(boolean now) {
        slow = now;
        top.word.setText(now ? getString(R.string.portal_live_slow) : "");
        if (sides != null) sides.slow(now);
        bar.wrong(now && !beside, SystemClock.uptimeMillis());
        showBar();
    }

    private PortalBar.Pull.Say pulled(float x, float y) {
        PortalBar.Pull.Say said = pull.move(x, y, dp(8), dp(24));
        if (said == PortalBar.Pull.Say.SHOW) {
            bar.show(SystemClock.uptimeMillis());
            showBar();
        }
        return said;
    }

    private PortalBar.Black.Where where(float x, float y) {
        return PortalBar.Black.where(x, y, sight.left(), sight.top(), sight.width(), sight.height(), dp(16));
    }

    /** Follow one touch for a tap on the black; {@code x} and {@code y} are the stage's. */
    private void blackTouch(int action, float x, float y, long t) {
        if (action == MotionEvent.ACTION_DOWN) {
            barWasShown = bar.shown();
            black.start(where(x, y), x, y, t);
        } else if (action == MotionEvent.ACTION_MOVE) {
            black.move(x, y, dp(8));
        } else if (action == MotionEvent.ACTION_UP) {
            if (!black.up(where(x, y), x, y, t, dp(8), PortalSight.TAP_MS)) return;
            if (bar.tap(barWasShown, SystemClock.uptimeMillis())) gone();
            showBar();
        } else if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL) {
            black.spoil();
        }
    }

    private boolean above(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) pull.start(e.getX(), e.getY(), e.getY(), bar.shown());
        else if (action == MotionEvent.ACTION_MOVE) pulled(e.getX(), e.getY());
        blackTouch(action, e.getX() - stage.getLeft(),
                e.getY() - stage.getTop(), e.getEventTime());
        return true;
    }

    private void full(boolean on) {
        full = on;
        list(false);
        if (on) work();
        bars();
    }

    /** The phone's own bars: on its side they would only take room from the picture. A swipe from the edge brings them for a moment. */
    private void bars() {
        boolean on = full || getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (on) bars.hide(WindowInsetsCompat.Type.systemBars());
        else bars.show(WindowInsetsCompat.Type.systemBars());
        // A floating keyboard brings the clock back over the keys, whatever was hidden above; only this keeps it away. Not with one
        // at the foot: older phones then no longer tell how tall it is.
        boolean floats = beside && typingOn && keysSeen && keysTall == 0;
        getWindow().setFlags(floats ? android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN : 0, android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
    }

    private int dp(int n) {
        return PortalSkin.dp(this, n);
    }

    /** Put the surface where the picture sits now. */
    private void place() {
        double zoom = sight.zoom();
        int w = (int) Math.round(sight.width() / zoom), h = (int) Math.round(sight.height() / zoom);
        ViewGroup.LayoutParams p = surface.getLayoutParams();
        if (p.width != w || p.height != h) {
            p.width = w;
            p.height = h;
            surface.setLayoutParams(p);
        }
        surface.setPivotX(0);
        surface.setPivotY(0);
        surface.setScaleX((float) zoom);
        surface.setScaleY((float) zoom);
        surface.setTranslationX((float) sight.left());
        surface.setTranslationY((float) sight.top());
        over.invalidate();
        showMap();
        if (beside && covered() != wasCovered) sidesShow();
    }

    // ---------------------------------------------------------------- watching

    @Override
    protected void onStart() {
        super.onStart();
        if (hub == null) return;
        started = true;
        hub.engine.addListener(events);
        PortalVideo.INSTANCE.show(this);
        send("{\"cmd\":\"screens\",\"args\":{\"to\":\"" + to + "\"}}", data -> screens(data.optJSONArray("screens")));
        colour();
        if (ready) watchNow();
        if (soundWanted) hear();
        if (loud != null) loud.to(to, computer);
    }

    /** The computer's name wears its own colour. */
    private void colour() {
        PortalEngine engine = hub.engine;
        out.execute(() -> {
            try {
                JSONArray list = new JSONObject(engine.command("{\"cmd\":\"devices\"}")).optJSONArray("data");
                main.post(() -> {
                    for (int i = 0; list != null && i < list.length(); i++) colour(list.optJSONObject(i));
                    if (list != null) others(list);
                });
            } catch (JSONException | RuntimeException e) {
                FLog.w("Portal", "the computer's colour could not be read");
            }
        });
    }

    private void colour(@Nullable JSONObject device) {
        if (device == null || !to.equals(device.optString("id"))) return;
        JSONObject colour = device.optJSONObject("color");
        JSONArray stops = colour == null ? null : colour.optJSONArray("stops");
        if (stops == null || stops.length() == 0) return;
        try {
            int own = Color.parseColor(stops.optString(stops.length() / 2));
            top.name.setTextColor(own);
            map.colour(own);
            int[] all = new int[stops.length()];
            for (int i = 0; i < all.length; i++) all[i] = Color.parseColor(stops.optString(i));
            folders = all;
            if (omni != null) omni.colours(all);
        } catch (IllegalArgumentException e) {
            FLog.w("Portal", "not a colour");
        }
    }

    @Override
    protected void onStop() {
        if (hub != null) {
            started = false;
            if (loud != null) loud.to("", "");
            typeEnd();
            letGo();
            lock("none");                       // it is said again when he is back
            omniEnd();
            unhear();
            stopWatch();
            hub.engine.removeListener(events);
            place();
            PortalVideo.INSTANCE.gone(this);
            cover("Paused", false);
            top.word.setText(R.string.portal_live_paused);
            main.removeCallbacks(barTime);
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        out.shutdown();                             // what was handed over still goes
        closeDecoder();
        if (typing != null) typing.close();
        if (omni != null) omni.close();
        if (lifting != null) lifting.cancel();
        main.removeCallbacksAndMessages(null);
        if (joybot != null) joybot.onDestroy();
        AccessibilityManager spoken = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (spoken != null) spoken.removeTouchExplorationStateChangeListener(reader);
        main.removeCallbacks(barTime);
        main.removeCallbacks(hintGone);
        if (hub != null) hub.release();
        super.onDestroy();
    }

    private void watchNow() {
        if (!started || !ready || asking || watch != null || stopped || leaving) return;
        asking = true;
        decode();
        penIsMouse = phone;                         // what it takes may have changed; a phone has only fingers
        shown = false;
        if (gap) {                                  // it is back: the new picture takes the old one's place
            main.removeCallbacks(gapOver);
            main.postDelayed(gapOver, 3000);
        } else {
            cover("Asking " + computer + "…", false);
        }
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        boolean hot = Build.VERSION.SDK_INT >= 29 && power != null
                && power.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE;
        int wide = Math.min(1920, Math.max(stage.getWidth(), stage.getHeight()));
        if (phone) {
            JSONObject s = screens.optJSONObject(at);
            wide = PortalSight.askWidth(stage.getWidth() - besideKeys(), stage.getHeight() - underKeys(),
                    s == null ? 0 : s.optInt("width"), s == null ? 0 : s.optInt("height"));
        }
        String command = "{\"cmd\":\"watch\",\"args\":{\"to\":\"" + to + "\",\"screen\":" + screen()
                + ",\"width\":" + wide + ",\"fps\":" + (hot ? 30 : 60)
                + ",\"hide\":" + hide + ",\"lock\":" + lock + "}}";
        send(command, data -> {
            asking = false;
            String id = data.optString("watch");
            if (!started) {
                if (!id.isEmpty()) send(stop(id));
                return;
            }
            if (!id.isEmpty() && !id.equals(dead)) watch = id;
            main.removeCallbacks(nudge);
            main.postDelayed(nudge, 1000);
            if (!phone) omniStart();
        }, why -> {
            asking = false;
            cover(why, true);
        });
    }

    /** Covered and still nothing to see: ask for a whole picture again, whatever became of the first one. */
    private final Runnable nudge = new Runnable() {
        @Override public void run() {
            if (!started || watch == null || shown) return;
            needKey();
            main.postDelayed(this, 1000);
        }
    };

    private static String stop(String id) {
        return "{\"cmd\":\"watch_stop\",\"args\":{\"watch\":" + JSONObject.quote(id) + "}}";
    }

    private void stopWatch() {
        String id = watch;
        watch = null;
        asking = false;
        if (id != null) send(stop(id));
        closeDecoder();
    }

    private void closeDecoder() {
        PortalDecoder d = decoder;
        decoder = null;
        if (d != null) d.close();
    }

    /** Cover the picture and say why: what is under it is not live. */
    private void cover(String words, boolean retry) {
        shown = false;
        gap = false;
        main.removeCallbacks(gapOver);
        holdOver();
        if (leaving) return;                        // nothing holds up the way out
        if (phoneKeys != null) phoneKeys.setVisibility(View.INVISIBLE);
        note.setText(words);
        panel.getChildAt(1).setVisibility(retry ? View.VISIBLE : View.GONE);
        main.removeCallbacks(patience);
        if (zoom != null && !retry && zoom.getVisibility() == View.VISIBLE) {
            panel.setVisibility(View.GONE);         // its own picture stands there, darkened, until the live one comes
            main.postDelayed(patience, 6000);
        } else {
            if (zoom != null) zoom.drop();
            panel.setVisibility(View.VISIBLE);
        }
        slow = false;
        if (sides != null) sides.slow(false);
        top.word.setText("");
        bar.wrong(true, SystemClock.uptimeMillis());
        showBar();
    }

    private void screens(@Nullable JSONArray list) {
        if (list == null) return;
        screens = list;
        PortalPace.wide(this, to, farWide());
        sight.pace = paced * PortalPace.start(farWide(), true);
        screenRow.setVisibility(list.length() > 1 ? View.VISIBLE : View.GONE);
    }

    private int screen() {
        JSONObject s = screens.optJSONObject(at);
        return s == null ? 0 : s.optInt("screen");
    }

    private void nextScreen() {
        if (screens.length() < 2) return;
        letGo();
        stopWatch();
        at = (at + 1) % screens.length();
        screenWords.setText(getString(R.string.portal_live_screen, at + 1));
        sight.whole();
        watchNow();
    }

    /** A picture that was let go took its decoder with it: the next one needs a new one, on the same glass. */
    private void decode() {
        if (decoder != null || !surface.getHolder().getSurface().isValid()) return;
        PortalDecoder made = new PortalDecoder(surface.getHolder().getSurface(), this);
        if (picW > 0) made.size(picW, picH);
        decoder = made;
    }

    @Override public void surfaceCreated(@NonNull SurfaceHolder holder) {
        closeDecoder();
        decode();
        if (watch != null) needKey();
    }

    @Override public void surfaceChanged(@NonNull SurfaceHolder holder, int f, int w, int h) { }

    @Override public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        closeDecoder();
    }

    /** True when a picture of this watch is wanted. Before the answer to "watch" has come, its own id is taken. */
    private boolean mine(String id) {
        String w = watch;
        if (w != null) return w.equals(id);
        if (id.equals(dead)) return false;
        if (!asking) return false;
        watch = id;
        return true;
    }

    @Override public void started(String id, int width, int height) {
        if (!mine(id)) return;
        PortalDecoder d = decoder;
        if (d != null) d.size(width, height);
        main.post(() -> {
            if (phone && picW > 0 && picW > picH != width > height) {
                letGo();                            // it was turned: a finger that is down is somewhere else now
                sight.whole();
            }
            picW = width;
            picH = height;
            sight.picture(width, height);
            sidesPlace(false);
            place();
            // The surface came in between: its decoder could not know the size yet, and nobody else would tell it.
            PortalDecoder late = decoder;
            if (late != null && late != d) {
                late.size(width, height);
                needKey();
            }
        });
    }

    @Override public void picture(String id, boolean key, long timeUs, byte[] data) {
        if (!mine(id)) return;
        PortalDecoder d = decoder;
        if (d == null) return;
        d.picture(key, timeUs, data);
        if (!shown && key) {
            shown = true;
            main.postDelayed(() -> {
                if (watch == null) return;
                panel.setVisibility(View.GONE);
                if (phoneKeys != null) phoneKeys.setVisibility(View.VISIBLE);
                main.removeCallbacks(patience);
                gap = false;
                main.removeCallbacks(gapOver);
                holdOver();
                if (zoom != null && !leaving) zoom.live();
                slow(false);
            }, 80);                                 // long enough for that picture to be on the glass
        }
    }

    /** The pictures stopped; the "watch" event that follows says why. This is only for when none comes. */
    @Override public void ended(String id) {
        main.postDelayed(() -> {
            if (id.equals(watch)) finished(id, "");
        }, 500);
    }

    private void finished(String id, String why) {
        dead = id;
        watch = null;
        asking = false;
        stopped = true;
        boolean seen = shown;
        FLog.w("Portal", "the watch ended " + (seen ? "after" : "before") + " a picture: "
                + (why.isEmpty() ? "no reason given" : why));
        if (!retried && PortalSight.askAgain(why, seen)) {
            retried = true;
            cover("Asking " + computer + " again…", false);
            main.postDelayed(() -> {
                stopped = false;
                watchNow();
            }, 1000);                               // long enough for a replaced connection to settle
        } else {
            cover(phone && "not allowed".equals(why) ? getString(R.string.portal_far_no, computer)
                    : PortalSight.ended(why, computer), true);
        }
    }

    @Override public void needKey() {
        String id = watch;
        if (id != null) send("{\"cmd\":\"watch_key\",\"args\":{\"watch\":" + JSONObject.quote(id) + "}}");
    }

    private void event(String json) {
        if (isDestroyed() || !started) return;
        try {
            JSONObject in = new JSONObject(json);
            String name = in.optString("name");
            if ("devices".equals(name)) {
                devices(in.optJSONArray("data"));
                return;
            }
            JSONObject d = in.optJSONObject("data");
            if (d == null) return;
            if ("watch".equals(name) && (d.optString("watch").equals(watch)
                    || watch == null && asking && to.equals(d.optString("to")))) {
                String s = d.optString("state");
                if ("ended".equals(s)) {
                    finished(d.optString("watch"), d.optString("why"));
                } else if ("asking".equals(s) && !shown) {
                    // Only the words: it is covered since watchNow(), and the first picture can be quicker than this
                    // news. Covering again would hide a live picture until the next key frame, which may never come.
                    note.setText(getString(phone ? R.string.portal_far_waiting : R.string.portal_screen_waiting, computer));
                }
            } else if ("screens".equals(name) && to.equals(d.optString("to"))) {
                screens(d.optJSONArray("screens"));
            } else if ("cursor".equals(name) && d.optString("watch").equals(watch)) {
                cursorU = d.optDouble("x");
                cursorV = d.optDouble("y");
                cursorOn = d.optBoolean("visible");
                follow();
                over.invalidate();
                if (sight.points()) eye();
            } else if ("feel".equals(name) && to.equals(d.optString("to"))) {
                felt(d);
            } else if ("lock".equals(name) && to.equals(d.optString("to"))) {
                lock(d.optString("state"));
            } else if ("cursor_shape".equals(name) && d.optString("watch").equals(watch)) {
                shape(d);
            } else if ("field".equals(name) && to.equals(d.optString("id"))) {
                field(d.optString("field"));
            } else if ("media".equals(name)) {
                if (loud != null) loud.heard(d);
            } else if ("sound".equals(name) && to.equals(d.optString("to"))) {
                sound(d.optBoolean("on"), d.optString("why"));
            } else if (name.startsWith("bar") && to.equals(d.optString("to"))) {
                omniSaid(name, d);
            }
        } catch (JSONException | IllegalArgumentException e) {
            FLog.w("Portal", "an event could not be read");
        }
    }

    private void devices(@Nullable JSONArray list) {
        if (list != null) others(list);
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject d = list.optJSONObject(i);
            if (d == null || !to.equals(d.optString("id"))) continue;
            colour(d);
            if (!"online".equals(d.optString("state"))) {
                letGo();
                if (omniOn) omni.keys.lost();
                // Quiet, but the connection stands: the pictures go on by themselves as soon as it speaks again.
                if (!d.isNull("quiet_ms") && d.optLong("quiet_ms") < 6000 && (watch != null || asking)) {
                    if (shown && !slow) slow(true);
                    continue;
                }
                // The road to it may only be changing: what was last seen stands for a moment, marked as slow.
                boolean seen = shown && !gap && !leaving;
                if (seen) hold();
                stopWatch();
                if (seen) {
                    gap = true;
                    shown = false;
                    slow(true);
                    main.postDelayed(gapOver, 1500);
                } else if (!gap) {
                    cover(lostIt(), true);
                }
            } else if (watch != null && shown) {
                if (slow != d.optBoolean("slow")) slow(!slow);
            } else if (watch == null && !asking) {
                watchNow();
            }
        }
    }

    /** What was last seen, over the place where a new picture begins with an empty one. */
    private void hold() {
        if (picW <= 0 || picH <= 0 || !surface.getHolder().getSurface().isValid()) return;
        Bitmap last = Bitmap.createBitmap(picW, picH, Bitmap.Config.RGB_565);
        try {
            android.view.PixelCopy.request(surface, last, result -> {
                if (result != android.view.PixelCopy.SUCCESS || !gap) return;
                held.setImageBitmap(last);
                held.setLayoutParams(new FrameLayout.LayoutParams(surface.getWidth(), surface.getHeight()));
                held.setPivotX(0);
                held.setPivotY(0);
                held.setScaleX(surface.getScaleX());
                held.setScaleY(surface.getScaleY());
                held.setTranslationX(surface.getTranslationX());
                held.setTranslationY(surface.getTranslationY());
                held.setVisibility(View.VISIBLE);
            }, main);
        } catch (IllegalArgumentException e) {
            held.setVisibility(View.GONE);
        }
    }

    private void holdOver() {
        held.setVisibility(View.GONE);
        held.setImageDrawable(null);
    }

    private String lostIt() {
        return "Lost " + computer + ". Nothing is being sent.";
    }

    /** It was gone for a moment, and no new picture is there yet. */
    private boolean gap;
    private android.widget.ImageView held;
    private final Runnable gapOver = () -> {
        if (!gap) return;
        gap = false;
        if (watch != null || asking) cover("Asking " + computer + "…", false);
        else cover(lostIt(), true);
    };

    private void shape(JSONObject d) {
        int w = d.optInt("width"), h = d.optInt("height");
        byte[] rgba = Base64.decode(d.optString("rgba"), Base64.DEFAULT);
        if (w <= 0 || h <= 0 || w > 512 || h > 512 || rgba.length < w * h * 4) return;
        Bitmap made = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        made.copyPixelsFromBuffer(ByteBuffer.wrap(rgba, 0, w * h * 4));
        shape = made;
        hotX = d.optInt("hot_x");
        hotY = d.optInt("hot_y");
        cursorKind = d.optString("kind");
        if (sight.points()) eye();
        over.invalidate();
    }

    // ---------------------------------------------------------------- sending

    private interface Then {
        void with(JSONObject data);
    }

    private interface Else {
        void with(String why);
    }

    private void send(String command) {
        send(command, null, null);
    }

    private void send(String command, Then then) {
        send(command, then, null);
    }

    private void send(String command, @Nullable Then then, @Nullable Else not) {
        if (out.isShutdown()) return;
        PortalEngine engine = hub.engine;
        out.execute(() -> {
            try {
                JSONObject reply = new JSONObject(engine.command(command));
                if (reply.optBoolean("ok")) {
                    JSONObject data = reply.optJSONObject("data");
                    if (then != null) main.post(() -> then.with(data == null ? new JSONObject() : data));
                } else if (not != null) {
                    main.post(() -> not.with(reply.optString("error")));
                }
            } catch (JSONException | RuntimeException e) {
                FLog.w("Portal", "a command failed");
            }
        });
    }

    /** One thing from the fingers, on the sending lane: in order, and a full link is waited for. */
    private void carry(PortalPad.Queue.Event e) {
        try {
            JSONObject ev = new JSONObject().put("t", e.t);
            if ("button".equals(e.t)) ev.put("b", e.button).put("down", e.down);
            else if ("to".equals(e.t)) ev.put("screen", e.screen).put("x", e.dx).put("y", e.dy);
            else ev.put("dx", (int) e.dx).put("dy", (int) e.dy);
            PortalTyper.send(hub.engine::command, to, java.util.Collections.singletonList(ev), Thread::sleep);
        } catch (JSONException x) {
            FLog.w("Portal", "a pointer event could not be made");
        }
    }

    private void pointer(double u, double v) {
        clickV = v;
        sentU = u;
        sentV = v;
        waiting.point(screen(), u, v);
    }

    // ---------------------------------------------------------------- the computer is locked

    private static final int LOCK_WIDE = 300;
    /** The keys for its PIN, in the place of the omnibar; there only while it is locked. */
    @Nullable private PortalLockBox lockBox;

    private boolean locked() {
        return lockBox != null;
    }

    /**
     * What the computer says of its lock screen (portal/LOCKSCREEN.md). It asks nothing here: the keys come and go by themselves.
     * After two quiet minutes the sitting is over, but the keys stay: the next one opens it again.
     */
    private void lock(String state) {
        PortalLockBox.At at_ = "open".equals(state) || "quiet".equals(state) ? PortalLockBox.At.OPEN
                : "taken".equals(state) ? PortalLockBox.At.TAKEN : "asking".equals(state) ? PortalLockBox.At.ASKING
                : "off".equals(state) ? PortalLockBox.At.OFF : "later".equals(state) ? PortalLockBox.At.LATER : null;
        if (phone || at_ == null) {                 // unlocked, or the connection dropped, which the page says itself
            if (!locked()) return;
            lockBox.numbers();
            stage.removeView(lockBox);
            lockBox = null;
            secret(false);
            lockRoom();
            omniPlace();
            return;
        }
        if (!locked()) {
            letGo();
            typeEnd();
            secret(true);
            lockBox = new PortalLockBox(this, computer, new PortalLockBox.Out() {
                @Override public void typed(String character) {
                    lockKey(character);
                }

                @Override public void backspace() {
                    lockKey("backspace");
                }

                @Override public void enter() {
                    lockKey("enter");
                }
            });
            lockBox.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (b - t != ob - ot) main.post(this::lift);
            });
            stage.addView(lockBox, stage.indexOfChild(omni) + 1, new FrameLayout.LayoutParams(0, 0));
            lockRoom();
            lockPlace();
            omniPlace();
        }
        if (at_ != PortalLockBox.At.OPEN || !lockBox.open()) lockBox.show(at_);
    }

    private void lockRoom() {
        sidesPlace(false);
        sight.view(stage.getWidth() - besideKeys(), stage.getHeight() - underKeys());
        place();
        main.post(this::lift);
    }

    private void lockPlace() {
        if (!locked()) return;
        boolean lying = wide();
        lockBox.setLayoutParams(new FrameLayout.LayoutParams(lying ? dp(LOCK_WIDE) : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | (lying ? Gravity.END : Gravity.CENTER_HORIZONTAL)));
    }

    /** One press, at once, kept nowhere: one character, or "backspace", "enter". Never logged, not even when it fails. */
    private void lockKey(String key) {
        send("{\"cmd\":\"lock_key\",\"args\":{\"to\":" + JSONObject.quote(to) + ",\"key\":" + JSONObject.quote(key) + "}}", null, this::say);
    }

    // ---------------------------------------------------------------- the loupe, and what a finger can take hold of

    private PortalLoupe loupe;
    private double sentU, sentV;
    private float fingerX, fingerY;
    /** The finger has rested long enough: it is no quick tap. */
    private boolean rested;
    private final Runnable resting = () -> {
        rested = true;
        edge();
        eye();
    };
    /** What the far pointer stands on, in the engine's words; what is under the finger, in the loupe's; which question that answers. */
    private String cursorKind = "", grip = "", keptKind = "";
    private int felt;
    /** An edge or corner near the finger, and where it catches. Only a finger that rests a moment gets it: see {@link #edge}. */
    private String edge = "";
    private double edgeU, edgeV;
    /** This computer, or our engine, does not know the question: it is not asked again. */
    private boolean feels = true;
    /** How near an edge a finger catches it, in dp. */
    private static final int REACH = 14;

    /** How fast the glass pushes the pointer as a trackpad, for this computer: his own, kept. */
    private double paced = 1;
    @Nullable private TextView paceRow;
    private String paceNow = "";
    private final Runnable paceQuiet = () -> {
        paceNow = "";
        over.invalidate();
    };

    private void setPace(double now) {
        PortalPace.keep(this, to, true, now);
        paced = PortalPace.of(this, to, true);
        sight.pace = paced * PortalPace.start(farWide(), true);
        if (paceRow != null) paceRow.setText(PortalPace.percent(paced) + "%");
    }

    /** For a moment, in the middle of the picture. */
    private void paceSays() {
        paceNow = getString(R.string.portal_pace_now, PortalPace.percent(paced));
        over.removeCallbacks(paceQuiet);
        over.postDelayed(paceQuiet, 1100);
        over.invalidate();
    }

    private double farWide() {
        JSONObject s = screens.optJSONObject(at);
        double w = s == null ? 0 : s.optDouble("width");
        return w > 0 ? w : picW > 0 ? picW : 1920;
    }

    private void feel(double u, double v) {
        grip = edge = "";
        if (!feels) return;
        int n = ++felt;
        JSONObject args = new JSONObject();
        try {
            args.put("to", to).put("screen", screen()).put("x", u).put("y", v).put("rx", dp(REACH) / sight.width())
                    .put("ry", dp(REACH) / sight.height()).put("n", n);
            send(new JSONObject().put("cmd", "screen_feel").put("args", args).toString(), data -> { }, why -> feels = why.contains("be reached"));
        } catch (JSONException e) {
            feels = false;
        }
    }

    private void felt(JSONObject d) {
        if (d.optInt("n") != felt || !sight.points()) return;
        if (d.optBoolean("full")) return;           // crossing the top must not shrink a maximized window
        edgeU = d.optDouble("x");
        edgeV = d.optDouble("y");
        switch (d.optString("what")) {
            case "move":                            // a bar is what one means when one touches it
                grip = "move";
                sight.grip(edgeU, edgeV, SystemClock.uptimeMillis());
                eye();
                return;
            case "left": case "right": edge = "ew"; break;
            case "up": case "down": edge = "ns"; break;
            case "upleft": case "downright": edge = "nwse"; break;
            case "upright": case "downleft": edge = "nesw"; break;
            default: return;
        }
        if (rested) edge();
    }

    /**
     * An edge is thin and a finger is not: one that sets off at once near an edge means the pointer, one that rests until the loupe
     * shows the sign means the edge.
     */
    private void edge() {
        if (!edge.isEmpty() && sight.points() && !sight.underWay()) {
            grip = edge;
            sight.grip(edgeU, edgeV, SystemClock.uptimeMillis());
            eye();
        }
        edge = "";
    }

    private void eye(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            rested = false;
            keptKind = "";
            main.removeCallbacks(resting);
            main.postDelayed(resting, 150);
        }
        fingerX = e.getX();
        fingerY = e.getY();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) main.removeCallbacks(resting);
        eye();
    }

    /** Show the loupe, or not, as things are now. */
    private void eye() {
        if (phone || watch == null || picW <= 0 || turning || muted || fingersSpoilt || !sight.points() || !rested && !sight.underWay()) {
            loupe.away();
            return;
        }
        boolean on = sight.underWay();
        double u = sight.pad ? cursorU : on ? sentU : sight.u(fingerX), v = sight.pad ? cursorV : on ? sentV : sight.v(fingerY);
        // While it is held the pointer may change its looks: the sign stays what was taken.
        if (!sight.holds()) keptKind = !sight.pad && !on || !grip.isEmpty() ? grip : signed(cursorKind);
        else if (keptKind.isEmpty()) keptKind = grip;
        loupe.sign(keptKind, sight.holds());
        loupe.aim(!on && !sight.pad);
        loupe.picture(picW, picH);
        double wide = loupe.enlarged(sight.width(), farWide());
        loupe.look(u, v, wide, wide * sight.height() / sight.width(), fingerX, fingerY);
    }

    /** An arrow says nothing that is not seen. */
    private static String signed(String kind) {
        return "arrow".equals(kind) || "cross".equals(kind) ? "" : kind;
    }

    // ---------------------------------------------------------------- fingers and pen

    private boolean penTouched;
    private boolean penDown, penHover, penIsMouse, fingersSpoilt;
    private long penAway;
    private long penSince;
    private final PortalStylus.Steady leans = new PortalStylus.Steady();
    private final PortalStylus.Lane penLane = new PortalStylus.Lane(work -> {
        if (!out.isShutdown()) out.execute(work);
    }, this::penCarry);
    /** The last pen seen, and what the engine is told of it, near and touching. */
    private int penDevice = -1;
    private String penNear, penOn;
    private boolean penLeans, penPresses, penAtOnce;
    private final Runnable penLeft = () -> {
        leans.reset();
        penLane.seal();
        if (!penIsMouse) send(PortalStylus.leave(to));
    };
    private final Runnable holding = () -> {
        if (!sight.held(SystemClock.uptimeMillis())) return;
        pull.free();
        eye();
        if (!phone) over.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    };

    private static boolean isPen(MotionEvent e, int index) {
        int tool = e.getToolType(index);
        return tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER;
    }

    /** Lifting everything: nothing stays held over there. */
    private void letGo() {
        main.removeCallbacks(holding);
        main.removeCallbacks(resting);
        sight.cancel();
        loupe.away();
        turn(false);
        if (penDown && penIsMouse) waiting.button("left", false);
        if (penDown || penHover) penLeft.run();
        penDown = penHover = false;
    }

    private boolean touch(MotionEvent e) {
        int action = e.getActionMasked(), index = e.getActionIndex();
        int pen = -1;
        for (int i = 0; i < e.getPointerCount(); i++) if (isPen(e, i)) pen = i;
        if (pen >= 0) {
            // A palm resting while drawing means nothing.
            if (!fingersSpoilt) {
                sight.cancel();
                main.removeCallbacks(holding);
                fingersSpoilt = true;
            }
            boolean mineNow = index == pen;
            // Each point as it comes, not gathered up for the next picture.
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE && !penAtOnce) {
                over.requestUnbufferedDispatch(e);
                penAtOnce = true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                penAtOnce = false;
            }
            if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) && mineNow) {
                pull.free();
                if (sight.inside(e.getX(pen), e.getY(pen))) work();
                blackTouch(MotionEvent.ACTION_DOWN, e.getX(pen), e.getY(pen), e.getEventTime());
                pen(e, pen, true, true, false);
            } else if (action == MotionEvent.ACTION_MOVE && penDown) {
                pen(e, pen, true, false, false);
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) && mineNow
                    || action == MotionEvent.ACTION_CANCEL) {
                if (penDown) pen(e, pen, false, false, true);
                penAway = SystemClock.uptimeMillis();
            }
            if (mineNow || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_CANCEL) {
                blackTouch(action == MotionEvent.ACTION_POINTER_UP ? MotionEvent.ACTION_UP
                        : action == MotionEvent.ACTION_POINTER_DOWN ? MotionEvent.ACTION_MASK : action,
                        e.getX(pen), e.getY(pen), e.getEventTime());
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) fingersSpoilt = false;
            return true;
        }
        long t = e.getEventTime();
        if (action == MotionEvent.ACTION_DOWN) fingersSpoilt = penHover || t - penAway < 300;
        if (fingersSpoilt) return true;
        if (turned(e, action)) return true;
        blackTouch(action, e.getX(), e.getY(), t);
        if (action == MotionEvent.ACTION_DOWN) {
            pull.start(e.getX(), e.getY(), dp(32), bar.shown());
            muted = !sight.pad && !sight.inside(e.getX(), e.getY());
            if (!muted) work();
        } else if (pull.taken()) {
            if (action == MotionEvent.ACTION_MOVE) pulled(e.getX(), e.getY());
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            PortalBar.Pull.Say said = pulled(e.getX(), e.getY());
            if (said == PortalBar.Pull.Say.WAIT) return true;
            if (said != PortalBar.Pull.Say.PASS) {      // it is a pull: the computer hears no more of it
                main.removeCallbacks(holding);
                sight.cancel();
                return true;
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            pull.free();
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            sight.down(e.getPointerId(index), e.getX(index), e.getY(index), t);
            main.removeCallbacks(holding);
            if (action == MotionEvent.ACTION_DOWN) {
                main.postDelayed(holding, phone ? PortalSight.PRESS_MS : PortalSight.HOLD_MS);
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) sight.move(e.getPointerId(i), e.getX(i), e.getY(i));
            sight.moveDone(t);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            main.removeCallbacks(holding);
            sight.up(e.getPointerId(index), e.getX(index), e.getY(index), t);
        } else if (action == MotionEvent.ACTION_CANCEL) {
            main.removeCallbacks(holding);
            sight.cancel();
        }
        return true;
    }

    private boolean hover(MotionEvent e) {
        if (!isPen(e, 0)) return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            penHover = false;
            if (Build.VERSION.SDK_INT >= 30) over.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_NONE);
            penAway = SystemClock.uptimeMillis();
            main.postDelayed(penLeft, 150);         // it also "leaves" just before it touches
        } else {
            if (!penHover && Build.VERSION.SDK_INT >= 30) over.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER);
            penHover = true;
            sight.cancel();
            pen(e, 0, false, false, false);
        }
        return true;
    }

    /** Every point the glass saw, to the far screen. */
    private void pen(MotionEvent e, int i, boolean touching, boolean first, boolean last) {
        main.removeCallbacks(penLeft);
        if (!penDown && !sight.inside(e.getX(i), e.getY(i))) return;       // on the black: nothing goes
        if (first) {
            penDown = true;
            penSince = e.getDownTime();
        }
        boolean side = (e.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0;
        if (penIsMouse) {
            if (!touching && !last) return;         // a mouse does not hover over there
            pointer(sight.u(e.getX(i)), sight.v(e.getY(i)));
            if (first || last) {
                if (first) clicked(!side);
                waiting.button("left", first);
                if (last && omniOn) omni.keys.clicked();
            }
        } else {
            penKnow(e.getDevice());
            int flags = (touching ? PortalStylus.TOUCHING : 0)
                    | PortalStylus.buttons(e.getButtonState(), e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER);
            StringBuilder points = new StringBuilder();
            for (int h = 0; h <= e.getHistorySize(); h++) {
                boolean now = h == e.getHistorySize();
                double x = now ? e.getX(i) : e.getHistoricalX(i, h), y = now ? e.getY(i) : e.getHistoricalY(i, h);
                long micros = (now ? e.getEventTime() : e.getHistoricalEventTime(h)) * 1000;
                double[] tilt = !penLeans ? null : leans.next(PortalStylus.tilt(
                        now ? e.getAxisValue(MotionEvent.AXIS_TILT, i)
                                : e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h),
                        now ? e.getOrientation(i) : e.getHistoricalOrientation(i, h)), micros);
                double pressure = !penPresses ? 0.5 : now ? e.getPressure(i) : e.getHistoricalPressure(i, h);
                PortalStylus.point(points, micros, sight.u(x), sight.v(y), pressure, tilt, flags);
            }
            if (touching && first) {
                clickV = sight.v(e.getY(i));
                clicked(true);
            }
            waiting.seal();
            penLane.add(PortalStylus.head(to, screen(), touching || last ? penOn : penNear), points);
            if (touching && !last) penTouched = true;
            if (last && penTouched) {
                penTouched = false;
                if (omniOn) omni.keys.clicked();
            }
        }
        if (last) {
            penDown = false;
            main.postDelayed(penLeft, 300);         // unless it hovers on: some pens are not seen above the glass
        }
    }

    private void penKnow(@Nullable InputDevice device) {
        int id = device == null ? -2 : device.getId();
        if (id == penDevice) return;
        penDevice = id;
        penLeans = device != null && device.getMotionRange(MotionEvent.AXIS_TILT) != null;
        penPresses = device == null || device.getMotionRange(MotionEvent.AXIS_PRESSURE) != null;
        penNear = PortalPenActivity.about(device, true);
        penOn = PortalPenActivity.about(device, false);
    }

    /** A pen point is never dropped: a full link is waited for. Where the pen lane is missing, it is a mouse. */
    private void penCarry(String command) {
        PortalEngine engine = hub.engine;
        try {
            for (int tries = 0; tries < 150; tries++) {
                JSONObject reply = new JSONObject(engine.command(command));
                if (reply.optBoolean("ok")) return;
                String why = reply.optString("error");
                if (!why.contains("keeping up")) {
                    boolean never = PortalStylus.cannotDraw(why);
                    main.post(() -> {
                        if (!never) {
                            say("The pen did not arrive: " + why);
                            return;
                        }
                        if (penIsMouse) return;
                        penIsMouse = true;
                        penDown = false;
                        say("No pen pressure here: the pen works as a mouse");
                    });
                    return;
                }
                Thread.sleep(20);
            }
        } catch (JSONException e) {
            FLog.w("Portal", "a pen point could not be sent");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The far pointer, drawn here (it is not in the pictures), and where fingers and the pen are read. */
    private final class Over extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path arrow = new Path();

        Over(Context c) {
            super(c);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean taken = touch(e);
            eye(e);
            return taken;
        }

        @Override public boolean onHoverEvent(MotionEvent e) {
            return hover(e) || super.onHoverEvent(e);
        }

        @Override protected void onDraw(Canvas c) {
            if (!paceNow.isEmpty()) {
                paint.setTypeface(PortalSkin.plex(getContext()));
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(dp(20));
                float half = paint.measureText(paceNow) / 2 + dp(16), my = getHeight() / 2f;
                paint.setColor(0xD6080512);
                c.drawRoundRect(getWidth() / 2f - half, my - dp(22), getWidth() / 2f + half, my + dp(22), dp(22), dp(22), paint);
                paint.setColor(PortalSkin.INK);
                c.drawText(paceNow, getWidth() / 2f, my - (paint.ascent() + paint.descent()) / 2, paint);
            }
            if (!cursorOn || watch == null) return;
            float x = (float) (sight.left() + cursorU * sight.width()), y = (float) (sight.top() + cursorV * sight.height());
            pointer(c, x, y, (float) (sight.width() / farWide()));
        }

        /** The far pointer with its tip here. */
        void pointer(Canvas c, float x, float y, float scale) {
            if (shape != null) {
                float size = Math.max(scale, dp(14) / (float) shape.getHeight());
                c.save();
                c.translate(x - hotX * size, y - hotY * size);
                c.scale(size, size);
                c.drawBitmap(shape, 0, 0, paint);
                c.restore();
                return;
            }
            float u = dp(1);
            arrow.rewind();
            arrow.moveTo(x, y);
            arrow.lineTo(x, y + 17 * u);
            arrow.lineTo(x + 5 * u, y + 13 * u);
            arrow.lineTo(x + 12 * u, y + 12 * u);
            arrow.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            c.drawPath(arrow, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(u);
            paint.setColor(Color.BLACK);
            c.drawPath(arrow, paint);
        }
    }
}
