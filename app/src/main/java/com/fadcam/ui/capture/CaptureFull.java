package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.CameraType;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * FREE-1: Capture's camera picture filling the screen. It is the same picture and the same buttons as in the room,
 * not a second screen: the picture grows to the edges and the record row moves onto it, so a take, the teleprompter
 * and sleeping Joybot carry straight on. It adds what the old full-screen view had and the room does not show:
 * tap-to-focus on or off, hold focus, hold light, the front camera's mirror, and pills for zoom and light that put
 * them back with one tap. The buttons fade after a few quiet seconds; the red line and the time never do.
 * The old view (FullscreenPreviewActivity) stays with the Classic Capture screen.
 */
final class CaptureFull {

    static final int GLASS = 0x8C111114;
    static final long QUIET_MS = 4000L;
    private static final long FADE_MS = 160L;
    private static final long HINT_MS = 5000L;
    private static final String PREF_HINTS = "capture_ui_full_hints_shown";

    private final Fragment owner;
    private final CaptureCamera camera;
    private final SharedPreferencesManager prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final View top, row, eye, prompterToggle, asleep, time, status;
    private final LinearLayout content, side;
    private final LensRow lens;
    private ViewGroup lensHome;
    private final Guest[] guests;
    private final FrameLayout picture;
    private final View turn;

    private final FrameLayout bar;                 // everything that fades, except the corner buttons
    private final LinearLayout strip, tools, pills;
    private final TextView leave, hint, zoom, light;
    private final Tool tapFocus, holdFocus, holdLight, mirror;

    private boolean on, shown = true, sideways;
    private int lensAt, rowAt;
    private ViewGroup.LayoutParams lensWas, rowWas;
    private Drawable pictureWas;
    private int[] contentPad;
    private int contentBottom;
    /** Views that keep clear of the camera hole, with the margins they have in the room (start, top, end). */
    private final Map<View, int[]> edges = new LinkedHashMap<>();

    CaptureFull(@NonNull Fragment owner, @NonNull View root, @NonNull CaptureCamera camera, @NonNull Runnable onLeave) {
        this.owner = owner;
        this.camera = camera;
        Context c = root.getContext();
        prefs = SharedPreferencesManager.getInstance(c);
        top = root.findViewById(R.id.capture_top);
        content = root.findViewById(R.id.capture_content);
        side = root.findViewById(R.id.capture_side);
        row = root.findViewById(R.id.capture_row);
        lens = root.findViewById(R.id.capture_lens_row);
        picture = root.findViewById(R.id.capture_picture);
        eye = root.findViewById(R.id.capture_eye);
        turn = root.findViewById(R.id.capture_turn);
        asleep = root.findViewById(R.id.capture_sleep_words);
        time = root.findViewById(R.id.capture_time_pill);
        status = root.findViewById(R.id.capture_status);
        prompterToggle = root.findViewById(R.id.capture_prompter_toggle);

        bar = new FrameLayout(c);
        bar.setId(R.id.capture_full_bar);
        bar.setClipChildren(false);
        bar.setVisibility(View.GONE);
        View shade = new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0x99000000, 0}));
        bar.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220), Gravity.BOTTOM));

        strip = new LinearLayout(c);
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(dp(12), dp(8), dp(12), dp(7));
        strip.setBackground(round(GLASS, dp(20)));
        tools = new LinearLayout(c);
        tools.setGravity(Gravity.CENTER);
        tapFocus = new Tool(R.id.capture_full_tap_focus, "touch_app", R.string.capture_full_tap_focus,
                R.string.capture_full_tap_focus_on, R.string.capture_full_tap_focus_off,
                () -> prefs.setFullscreenTapToFocusEnabled(!prefs.isFullscreenTapToFocusEnabled()));
        holdFocus = new Tool(R.id.capture_full_hold_focus, "center_focus_strong", R.string.capture_full_hold_focus,
                R.string.capture_full_hold_focus_on, R.string.capture_full_hold_focus_off,
                () -> camera.holdFocus(picture.getContext(), !focusHeld()));
        holdLight = new Tool(R.id.capture_full_hold_light, "wb_sunny", R.string.capture_full_hold_light,
                R.string.capture_full_hold_light_on, R.string.capture_full_hold_light_off,
                () -> camera.holdLight(picture.getContext(), !prefs.isAeLockedSaved()));
        mirror = new Tool(R.id.capture_full_mirror, "flip", R.string.capture_full_mirror,
                R.string.capture_full_mirror_on, R.string.capture_full_mirror_off,
                () -> camera.mirror(picture.getContext(), !prefs.isFrontVideoMirrorEnabled()));
        strip.addView(tools);
        bar.addView(strip, wrap());

        pills = new LinearLayout(c);
        pills.setGravity(Gravity.CENTER);
        zoom = pill(R.id.capture_full_zoom);
        zoom.setOnClickListener(v -> {
            camera.zoom(v.getContext(), 1f);
            poke();
        });
        light = pill(R.id.capture_full_light);
        light.setOnClickListener(v -> {
            camera.exposure(v.getContext(), 0);
            poke();
        });
        pills.addView(zoom);
        pills.addView(light);
        bar.addView(pills, wrap());
        picture.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        leave = glyph("fullscreen_exit", 26);
        leave.setId(R.id.capture_full_leave);
        leave.setBackground(round(GLASS, dp(99)));
        leave.setClickable(true);
        leave.setFocusable(true);
        leave.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        leave.setVisibility(View.GONE);
        SheetKit.label(leave, c.getString(R.string.capture_full_leave));
        SheetKit.press(leave);
        leave.setOnClickListener(v -> onLeave.run());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.START);
        lp.setMarginStart(dp(10));
        lp.topMargin = dp(10);
        picture.addView(leave, lp);

        hint = new TextView(c);
        hint.setText(R.string.capture_full_hint);
        hint.setTextSize(12);
        hint.setTextColor(Studio.INK);
        hint.setTypeface(ResourcesCompat.getFont(c, R.font.joy_body));
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(14), dp(7), dp(14), dp(7));
        hint.setBackground(round(GLASS, dp(16)));
        hint.setVisibility(View.GONE);
        FrameLayout.LayoutParams hp = wrap();
        hp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hp.topMargin = dp(108);                            // under the eye and the turn sign
        hp.setMarginStart(dp(24));
        hp.setMarginEnd(dp(24));
        picture.addView(hint, hp);

        for (View v : new View[]{leave, hint, root.findViewById(R.id.capture_rec_line), root.findViewById(R.id.capture_prompter_slot)}) {
            FrameLayout.LayoutParams m = (FrameLayout.LayoutParams) v.getLayoutParams();
            edges.put(v, new int[]{m.getMarginStart(), m.topMargin, m.getMarginEnd()});
        }
        edges.put(turn, new int[]{0, dp(58), dp(10)});             // under the eye, which comes to its corner
        guests = new Guest[]{new Guest(prompterToggle, dp(40), Gravity.TOP | Gravity.START, dp(10), dp(10), 0),
                new Guest(eye, dp(40), Gravity.TOP | Gravity.END, 0, dp(10), dp(10)),
                new Guest(time, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(12), 0),
                new Guest(status, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(12), 0)};
    }

    /** A sign that stands on the wall in the room, and on the picture while that fills the screen. */
    private final class Guest {
        final View view;
        final FrameLayout.LayoutParams here;
        private ViewGroup home;
        private ViewGroup.LayoutParams was;
        private int at;

        Guest(@NonNull View view, int size, int gravity, int start, int top, int end) {
            this.view = view;
            here = new FrameLayout.LayoutParams(size, size, gravity);
            edges.put(view, new int[]{start, top, end});
        }

        void come() {
            home = (ViewGroup) view.getParent();
            at = home.indexOfChild(view);
            was = view.getLayoutParams();
            home.removeView(view);
            picture.addView(view, here);
        }

        void go() {
            picture.removeView(view);
            home.addView(view, Math.min(at, home.getChildCount()), was);
        }
    }

    boolean on() {
        return on;
    }

    /** Whether the record row runs down the right edge (the phone lies on its side). */
    boolean rowRunsDown() {
        return on && sideways;
    }

    // ── in and out ──────────────────────────────────────────────────────────

    /** @param again the picture was already full and only the view was made anew (the phone was turned): no hint. */
    void enter(boolean again) {
        if (on) return;
        on = true;
        rowAt = side.indexOfChild(row);
        rowWas = row.getLayoutParams();
        side.removeView(row);
        lensHome = (ViewGroup) lens.getParent();
        lensAt = lensHome.indexOfChild(lens);
        lensWas = lens.getLayoutParams();
        lensHome.removeView(lens);
        CaptureWords.free(lens);
        for (Guest g : guests) g.come();
        strip.addView(lens, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        lens.setOnPicture(true);
        bar.addView(row);
        top.setVisibility(View.GONE);
        side.setVisibility(View.GONE);
        contentPad = new int[]{content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(),
                content.getPaddingBottom()};
        content.setPadding(0, 0, 0, 0);
        contentBottom = bottomOf(content, 0);
        pictureWas = picture.getBackground();
        GradientDrawable black = new GradientDrawable();
        black.setColor(Color.BLACK);
        picture.setBackground(black);
        picture.setKeepScreenOn(true);
        window(true);
        bar.setVisibility(View.VISIBLE);
        leave.setVisibility(View.VISIBLE);
        CaptureSigns.time((TextView) time, true);
        CaptureSigns.pill((TextView) status, true);
        eye.setBackground(CaptureSigns.glass(eye.getContext()));
        show();
        if (!again) maybeHint();
    }

    void exit() {
        if (!on) return;
        on = false;
        main.removeCallbacksAndMessages(null);
        hint.setVisibility(View.GONE);
        for (View v : fading()) {
            v.animate().cancel();
            v.setAlpha(1f);
            v.setVisibility(View.VISIBLE);
        }
        shown = true;
        bar.setVisibility(View.GONE);
        leave.setVisibility(View.GONE);
        bar.removeView(row);
        strip.removeView(lens);
        lens.setOnPicture(false);
        CaptureSigns.time((TextView) time, false);
        CaptureSigns.pill((TextView) status, false);
        eye.setBackground(null);
        side.addView(row, rowAt, rowWas);
        top.setVisibility(View.VISIBLE);
        side.setVisibility(View.VISIBLE);
        content.setPadding(contentPad[0], contentPad[1], contentPad[2], contentPad[3]);
        bottomOf(content, contentBottom);
        picture.setBackground(pictureWas);
        picture.setKeepScreenOn(false);
        for (Map.Entry<View, int[]> e : edges.entrySet()) margins(e.getKey(), e.getValue(), 0, 0, 0);
        margins(turn, new int[]{0, dp(10), dp(10)}, 0, 0, 0);
        for (int i = guests.length - 1; i >= 0; i--) guests[i].go();        // the last that came goes first
        lensHome.addView(lens, lensAt, lensWas);
        seatWords(Gravity.BOTTOM, dp(52));
        window(false);
    }

    /** The room's own code may have shown the side column again (a resume): put this layout back. */
    void keep() {
        if (!on) return;
        side.setVisibility(View.GONE);
        window(true);
        show();
    }

    private void window(boolean full) {
        if (owner.getActivity() instanceof MainActivity) ((MainActivity) owner.getActivity()).setFullPicture(full);
    }

    /** Upright: the row along the bottom, the strip above it. Sideways: the row down the right edge, under the thumb. */
    void arrange(int w, int h) {
        if (!on) return;
        sideways = w > h;
        WindowInsetsCompat in = ViewCompat.getRootWindowInsets(picture);
        Insets safe = in == null ? Insets.NONE : in.getInsets(WindowInsetsCompat.Type.displayCutout());
        int rowSize = dp(96), edge = dp(16);
        FrameLayout.LayoutParams r = sideways
                ? new FrameLayout.LayoutParams(rowSize, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT)
                : new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowSize, Gravity.BOTTOM);
        if (sideways) r.rightMargin = safe.right + dp(8);
        else r.bottomMargin = safe.bottom + edge;
        row.setLayoutParams(r);

        strip.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams t = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        if (lens.getVisibility() == View.VISIBLE) {
            if (sideways) t.setMarginStart(dp(14));
            else t.topMargin = dp(6);
        }
        tools.setLayoutParams(t);
        FrameLayout.LayoutParams s = wrap();
        s.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        s.bottomMargin = safe.bottom + (sideways ? dp(12) : edge + rowSize + dp(10));
        strip.setLayoutParams(s);
        FrameLayout.LayoutParams p = wrap();
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.bottomMargin = s.bottomMargin + strip.getHeight() + dp(10);
        pills.setLayoutParams(p);
        strip.post(this::seatPills);

        boolean rtl = picture.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int start = rtl ? safe.right : safe.left, end = rtl ? safe.left : safe.right;
        // The corner at the row's end of the screen gives way to the row standing there.
        int column = sideways ? rowSize + dp(8) : 0;
        for (Map.Entry<View, int[]> e : edges.entrySet()) {
            View v = e.getKey();
            boolean atStart = v == leave || v == prompterToggle;
            margins(v, e.getValue(), start + (atStart && rtl ? column : 0) + (v == prompterToggle ? dp(50) : 0),
                    safe.top, end + ((v == eye || v == turn) && !rtl ? column : 0));
        }
        paint();
    }

    /** The pills sit just above the strip, whose height depends on the lenses and the words. */
    private void seatPills() {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) pills.getLayoutParams();
        int want = ((FrameLayout.LayoutParams) strip.getLayoutParams()).bottomMargin + strip.getHeight() + dp(10);
        // "Picture hidden" keeps clear of the buttons: above the pills, or at the top when the phone lies on its side.
        if (on) seatWords(sideways ? Gravity.TOP : Gravity.BOTTOM, sideways ? dp(60) : want + dp(46));
        if (p.bottomMargin == want) return;
        p.bottomMargin = want;
        pills.setLayoutParams(p);
    }

    private void seatWords(int gravity, int margin) {
        FrameLayout.LayoutParams a = (FrameLayout.LayoutParams) asleep.getLayoutParams();
        int top = gravity == Gravity.TOP ? margin : 0, bottom = gravity == Gravity.TOP ? 0 : margin;
        if (a.gravity == gravity && a.topMargin == top && a.bottomMargin == bottom) return;
        a.gravity = gravity;
        a.topMargin = top;
        a.bottomMargin = bottom;
        asleep.setLayoutParams(a);
    }

    // ── the buttons come and go ───────────────────────────────────────────────

    /**
     * A tap on the picture: true when it was only for the buttons. While they are away, a tap brings them back, and
     * near the edges where they stand it does nothing else (so a take is never refocused on the way to Stop). With
     * tap-to-focus off every tap is for the buttons.
     */
    boolean tap(float x, float y, int w, int h) {
        if (!on) return false;
        boolean only = CaptureRule.tapIsForButtons(prefs.isFullscreenTapToFocusEnabled(), sideways,
                w > 0 ? x / w : 0f, h > 0 ? y / h : 0f);
        if (shown && only && mayHide()) hide();
        else show();
        return only;
    }

    /** Something was touched: keep the buttons a while longer. */
    void poke() {
        if (!on) return;
        show();
        paint();
    }

    private void show() {
        if (!shown) {
            shown = true;
            for (View v : fading()) {
                v.animate().cancel();
                v.setVisibility(View.VISIBLE);
                v.animate().alpha(1f).setDuration(FADE_MS).withEndAction(null).start();
            }
        }
        main.removeCallbacks(quiet);
        main.postDelayed(quiet, quietMs());
    }

    private void hide() {
        main.removeCallbacks(quiet);
        if (!shown) return;
        shown = false;
        for (View v : fading()) {
            v.animate().cancel();
            v.animate().alpha(0f).setDuration(FADE_MS).withEndAction(() -> {
                if (!shown) v.setVisibility(View.INVISIBLE);
            }).start();
        }
    }

    private final Runnable quiet = new Runnable() {
        @Override public void run() {
            if (!on) return;
            if (mayHide()) hide();
            else main.postDelayed(this, quietMs());
        }
    };

    /** They stay while the picture is hidden, while a take is paused, and for someone who has the screen read out. */
    private boolean mayHide() {
        AccessibilityManager am = access();
        return Boolean.TRUE.equals(prefs.isPreviewEnabled()) && !camera.paused()
                && (am == null || !am.isTouchExplorationEnabled());
    }

    /** Longer for someone who has asked their phone for more time to take action. */
    private long quietMs() {
        AccessibilityManager am = access();
        return am == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q ? QUIET_MS
                : am.getRecommendedTimeoutMillis((int) QUIET_MS, AccessibilityManager.FLAG_CONTENT_CONTROLS);
    }

    private AccessibilityManager access() {
        return (AccessibilityManager) picture.getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
    }

    private View[] fading() {
        return new View[]{bar, eye, turn, prompterToggle, leave};
    }

    private void maybeHint() {
        int seen = prefs.sharedPreferences.getInt(PREF_HINTS, 0);
        if (!CaptureRule.showHint(seen)) return;
        prefs.sharedPreferences.edit().putInt(PREF_HINTS, seen + 1).apply();
        hint.setVisibility(View.VISIBLE);
        main.postDelayed(() -> hint.setVisibility(View.GONE), HINT_MS);
    }

    // ── what the buttons say ───────────────────────────────────────────────────

    private boolean focusHeld() {
        return prefs.getSavedAfMode() == CaptureRequest.CONTROL_AF_MODE_OFF;
    }

    void paint() {
        if (!on) return;
        CameraType cam = CaptureCamera.big(picture.getContext());
        tapFocus.paint(prefs.isFullscreenTapToFocusEnabled());
        holdFocus.paint(focusHeld());
        holdLight.paint(prefs.isAeLockedSaved());
        mirror.view.setVisibility(cam == CameraType.FRONT ? View.VISIBLE : View.GONE);
        mirror.paint(prefs.isFrontVideoMirrorEnabled());
        float z = prefs.getSpecificZoomRatio(cam);
        boolean zoomed = Math.abs(z - 1f) > 0.04f;
        zoom.setVisibility(zoomed ? View.VISIBLE : View.GONE);
        if (zoomed) {
            String at = String.format(Locale.getDefault(), "%.1f×", z);
            if (!at.contentEquals(zoom.getText())) {
                zoom.setText(at);
                SheetKit.label(zoom, zoom.getContext().getString(R.string.capture_full_zoom_reset, at));
            }
        }
        int ev = prefs.getSavedExposureCompensation();
        light.setVisibility(ev != 0 ? View.VISIBLE : View.GONE);
        if (ev != 0) {
            String at = String.format(Locale.getDefault(), "%+.1f", ev * CaptureCamera.exposureStep(light.getContext()));
            String text = "☀ " + at;
            if (!text.contentEquals(light.getText())) {
                light.setText(text);
                SheetKit.label(light, light.getContext().getString(R.string.capture_full_light_reset, at));
            }
        }
    }

    /** A small round button with its word under it, as the lens row draws them. ON lies on pink glass, as every sign here. */
    private final class Tool {
        final LinearLayout view;
        private final TextView icon, word;
        private final int onLabel, offLabel;
        private Boolean painted;

        Tool(int id, String glyph, int name, int onLabel, int offLabel, @NonNull Runnable act) {
            this.onLabel = onLabel;
            this.offLabel = offLabel;
            Context c = picture.getContext();
            view = new LinearLayout(c);
            view.setId(id);
            view.setOrientation(LinearLayout.VERTICAL);
            view.setGravity(Gravity.CENTER_HORIZONTAL);
            view.setMinimumWidth(dp(58));
            icon = glyph(glyph, 20);
            view.addView(icon, new LinearLayout.LayoutParams(dp(32), dp(32)));
            word = new TextView(c);
            word.setText(name);
            word.setTextSize(9);
            word.setIncludeFontPadding(false);
            word.setMaxLines(1);
            word.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            wp.topMargin = dp(2);
            view.addView(word, wp);
            view.setClickable(true);
            view.setFocusable(true);
            SheetKit.press(view);
            view.setOnClickListener(v -> {
                act.run();
                poke();
            });
            tools.addView(view);
        }

        void paint(boolean lit) {
            if (painted != null && painted == lit) return;
            painted = lit;
            view.setSelected(lit);
            icon.setBackground(lit ? CaptureSigns.on(icon.getContext()) : null);
            word.setTextColor(lit ? Studio.INK : Studio.INK_DIM);
            SheetKit.label(view, view.getContext().getString(lit ? onLabel : offLabel));
        }
    }

    // ── small helpers ─────────────────────────────────────────────────────────

    @NonNull
    private TextView glyph(@NonNull String name, int sp) {
        TextView t = new TextView(picture.getContext());
        t.setText(name);
        t.setTypeface(ResourcesCompat.getFont(picture.getContext(), R.font.materialicons));
        t.setTextSize(sp);
        t.setTextColor(Studio.INK);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return t;
    }

    @NonNull
    private TextView pill(int id) {
        TextView t = new TextView(picture.getContext());
        t.setId(id);
        t.setTypeface(ResourcesCompat.getFont(picture.getContext(), R.font.joy_mono));
        t.setTextSize(13);
        t.setTextColor(Studio.INK);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), 0, dp(14), 0);
        t.setBackground(round(GLASS, dp(99)));
        t.setClickable(true);
        t.setFocusable(true);
        t.setVisibility(View.GONE);
        SheetKit.press(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(dp(4));
        t.setLayoutParams(lp);
        return t;
    }

    private static void margins(@NonNull View v, @NonNull int[] base, int start, int top, int end) {
        FrameLayout.LayoutParams m = (FrameLayout.LayoutParams) v.getLayoutParams();
        m.setMarginStart(base[0] + start);
        m.topMargin = base[1] + top;
        m.setMarginEnd(base[2] + end);
        v.setLayoutParams(m);
    }

    /** Sets the bottom margin and answers what it was. */
    private static int bottomOf(@NonNull View v, int margin) {
        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        int was = m.bottomMargin;
        m.bottomMargin = margin;
        v.setLayoutParams(m);
        return was;
    }

    @NonNull
    private static FrameLayout.LayoutParams wrap() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @NonNull
    private static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private int dp(int v) {
        return Math.round(v * picture.getResources().getDisplayMetrics().density);
    }
}
