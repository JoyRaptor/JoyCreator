package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.view.Display;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.CameraType;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.BothPreview;
import com.fadcam.dualcam.DualCameraCapability;
import com.fadcam.opengl.PhoneHold;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.FreeRoom;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.type.Type;

import java.util.List;

/**
 * What stands on top of the camera and stamp pages: the live picture of the next take (two for two files), how much
 * room it takes, the lenses to tap, and words when there is no picture. {@link FilmLook} runs the camera.
 */
public final class FilmStage implements FilmLook.Host {

    public interface Host {
        /** Another camera was picked on the picture. */
        void onPicked();
        /** The person wants to allow the camera. */
        void onAllow();
    }

    private static final long LOOK_MS = 500L;
    private static final float CLOSE_SIDE_DP = 22f, CLOSE_ABOVE_DP = 18f;

    final FilmLook look;
    private final Context c;
    private final FrameLayout s;
    private final FilmChoices film;
    private final Host host;
    private final SharedPreferencesManager prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextureView big, second;
    /** The dark film under each live picture: while a camera opens, no print shows through it. */
    private final View bigFilm, secondFilm;
    /** Fades what the camera sees and the film leaves out. */
    private final CutVeil veil;
    /** The part of the big picture that shows: all of it, or the stamp's corner close up. */
    private final Rect seen = new Rect();
    private final LinearLayout words, twoNames;
    private final TextView wordsIcon, wordsText, wordsDo, size, left, hint, bigName, secondName;
    private final LensRow lenses;
    private final View foot;
    private final TextView closer;
    /** For the stamp page: the corner with the words, big enough to read; no lenses and no sizes. */
    private final boolean stamp;
    /** How much wider than the stage the film is shown close up. */
    private final float closeUp;
    private boolean close;
    /** What a pick does during a take: on most pages it waits for the next one. */
    private int takeWords = R.string.camera_page_take;
    /** Lies on the live picture, exactly over all of it; null when a page puts nothing there. */
    @androidx.annotation.Nullable private View over;
    private long free = -1L;

    /** For a page about what stands along the film's top edge: all of its width, big enough to read. */
    @NonNull
    public static FilmStage nearTheTop(@NonNull Context c, @NonNull FrameLayout s, @NonNull Host host) {
        FilmStage stage = new FilmStage(c, s, new FilmChoices(c), host, true, 1f);
        stage.takeWords = R.string.over_page_take;
        return stage;
    }

    FilmStage(@NonNull Context c, @NonNull FrameLayout s, @NonNull FilmChoices film, @NonNull Host host, boolean stamp) {
        this(c, s, film, host, stamp, 1.6f);
    }

    private FilmStage(Context c, FrameLayout s, FilmChoices film, Host host, boolean stamp, float closeUp) {
        this.c = c;
        this.stamp = stamp;
        this.closeUp = closeUp;
        close = stamp;
        this.s = s;
        this.film = film;
        this.host = host;
        prefs = SharedPreferencesManager.getInstance(c);

        bigFilm = film(c);
        bigFilm.setId(R.id.camera_page_film);
        s.addView(bigFilm);
        secondFilm = film(c);
        secondFilm.setVisibility(View.GONE);
        s.addView(secondFilm);
        big = new TextureView(c);
        big.setId(R.id.camera_page_picture);
        LivePage.round(big, seen);
        s.addView(big);
        veil = new CutVeil(c);
        veil.setId(R.id.camera_page_veil);
        veil.setVisibility(View.GONE);
        s.addView(veil);
        second = new TextureView(c);
        second.setId(R.id.camera_page_second);
        LivePage.round(second);
        second.setVisibility(View.GONE);
        s.addView(second);
        s.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::place);
        });

        twoNames = new LinearLayout(c);
        bigName = LivePage.glass(c, "", false);
        secondName = LivePage.glass(c, "", false);
        for (TextView n : new TextView[]{bigName, secondName}) {
            FrameLayout half = new FrameLayout(c);
            half.addView(n, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            twoNames.addView(half, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        s.addView(twoNames, at(-1, Gravity.TOP, 0, 48, 0, 0));

        size = LivePage.glass(c, "", true);
        size.setId(R.id.camera_page_size);
        SheetKit.label(size, c.getString(R.string.camera_page_size_hint));
        s.addView(size, at(-2, Gravity.TOP | Gravity.START, 10, 10, 10, 0));
        left = LivePage.glass(c, "", true);
        left.setId(R.id.camera_page_left);
        SheetKit.label(left, c.getString(R.string.camera_page_left_hint));
        s.addView(left, at(-2, Gravity.TOP | Gravity.END, 10, 10, 10, 0));
        hint = LivePage.glass(c, "", false);
        hint.setId(R.id.camera_page_hint);
        s.addView(hint, at(-2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 16, 0, 16, 74));

        words = new LinearLayout(c);
        words.setId(R.id.camera_page_words);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setGravity(Gravity.CENTER);
        words.setPadding(dp(18), dp(12), dp(18), dp(14));
        GradientDrawable card = new GradientDrawable();
        card.setColor(0xF2111114);
        card.setCornerRadius(dp(18));
        words.setBackground(card);
        wordsIcon = new TextView(c);
        wordsIcon.setTypeface(SheetKit.icons(c));
        wordsIcon.setTextSize(32);
        wordsIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        words.addView(wordsIcon, new LinearLayout.LayoutParams(-2, -2));
        wordsText = new TextView(c);
        wordsText.setTextSize(14);
        wordsText.setTextColor(Studio.INK);
        wordsText.setGravity(Gravity.CENTER);
        Type.body(wordsText, Type.MEDIUM);
        words.addView(wordsText, below(8));
        wordsDo = SheetKit.pillButton(c, c.getString(R.string.capture_ui_camera_allow), true, v -> host.onAllow());
        wordsDo.setId(R.id.camera_page_allow);
        words.addView(wordsDo, below(10));
        s.addView(words, at(-2, Gravity.CENTER, 12, stamp ? 0 : 56, 12, stamp ? 0 : 72));

        LinearLayout row = new LinearLayout(c);
        foot = row;
        row.setPadding(dp(10), dp(6), dp(10), dp(4));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x99000000);
        g.setCornerRadius(dp(18));
        foot.setBackground(g);
        lenses = new LensRow(c);
        lenses.setId(R.id.camera_page_lenses);
        lenses.setOnPicture(true);
        lenses.setLenses(LensList.read(c));
        lenses.setOnPick(this::pick);
        if (new DualCameraCapability(c).isSupported()) lenses.addBoth(this::pickBoth);
        row.addView(lenses);
        s.addView(foot, at(-2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 8));
        closer = SheetKit.pillButton(c, "", false, v -> {
            close = !close;
            paintAll();
        });
        closer.setId(R.id.stamp_page_closer);
        s.addView(closer, at(-2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 10));
        for (View v : new View[]{size, left, foot}) v.setVisibility(stamp ? View.GONE : View.VISIBLE);
        look = new FilmLook(c, big, second, stamp, this);
        FreeRoom.ask(c, bytes -> free = bytes);
    }

    /** For a page about what the camera sees: {@code on} lies over the live picture, and sizes and room are not said. */
    void over(@NonNull View on) {
        over = on;
        s.addView(on, s.indexOfChild(foot));
        size.setVisibility(View.GONE);
        left.setVisibility(View.GONE);
        place();
    }

    /** What lies over the picture shows one of its own: words in its place would peep out behind it. */
    void covered(boolean by) {
        words.setAlpha(by ? 0f : 1f);
    }

    /** The live picture, or null while there is none. */
    @androidx.annotation.Nullable TextureView live() {
        return look.state() == FilmLook.State.LIVE && big.isAvailable() ? big : null;
    }

    /** The page comes and goes. */
    public void show(boolean on) {
        main.removeCallbacks(ticking);
        look.show(on);
        if (on) main.post(ticking);
    }

    /** A choice was made. */
    public void changed() {
        look.sync();
        paintAll();
    }

    private WindowManager window() {
        return (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
    }

    /** The picture has the very shape of the film; two files stand side by side, each in its own. */
    private void place() {
        int w = s.getWidth(), h = s.getHeight();
        if (w == 0 || h == 0) return;
        boolean two = FilmLook.twoFiles(prefs);
        int half = two ? (w - dp(4)) / 2 : w;
        int screen = window().getDefaultDisplay().getRotation() * 90;
        int[] f = film.seen(screen), all = stamp ? f : film.all(screen);
        float fit = Math.min(half / (float) all[0], h / (float) all[1]);
        int fw = Math.round(f[0] * fit), fh = Math.round(f[1] * fit), aw = Math.round(all[0] * fit), ah = Math.round(all[1] * fit);
        if (close && !two) {
            // The words are a fiftieth of the film's width tall, in the corner that is its upper left.
            int turn = film.turned(screen), sideX = dp(CLOSE_SIDE_DP), sideY = dp(CLOSE_ABOVE_DP);
            float k = closeUp > 1f ? closeUp * w / (turn % 180 == 0 ? fw : fh)
                    : turn % 180 == 0 ? (w - 2f * sideX) / fw : (h - 2f * sideY) / fh;      // all of its top edge
            k = closeUp > 1f ? Math.max(1f, k) : k;
            fw = Math.round(fw * k);
            fh = Math.round(fh * k);
            boolean right = turn == 90 || turn == 180, low = turn == 180 || turn == 270;
            int sw = Math.min(fw, w - 2 * sideX), sh = Math.min(fh, h - 2 * sideY);     // a window on it, canvas around
            show(right ? fw - sw : 0, low ? fh - sh : 0, sw, sh);
            lay(big, fw, fh, right ? w - sideX - fw : sideX, low ? h - sideY - fh : sideY);
            lay(bigFilm, sw, sh, right ? w - sideX - sw : sideX, low ? h - sideY - sh : sideY);
        } else {
            show(0, 0, aw, ah);
            int x = (half - aw) / 2, y = (h - ah) / 2, fx = (half - fw) / 2, fy = (h - fh) / 2;
            lay(big, aw, ah, x, y);
            lay(bigFilm, fw, fh, fx, fy);
            if (over != null) lay(over, aw, ah, x, y);
            veil.around(x, y, x + aw, y + ah, fx, fy, fx + fw, fy + fh);
        }
        twoNames.setVisibility(two ? View.VISIBLE : View.GONE);
        // With words in its place an old picture says nothing. One that never drew must stay, or it never starts.
        boolean told = words.getVisibility() == View.VISIBLE;
        big.setVisibility(told && big.isAvailable() ? View.INVISIBLE : View.VISIBLE);
        veil.setVisibility(!two && (aw - fw > 2 || ah - fh > 2) ? big.getVisibility() : View.GONE);
        second.setVisibility(!two ? View.GONE : told && second.isAvailable() ? View.INVISIBLE : View.VISIBLE);
        secondFilm.setVisibility(two ? View.VISIBLE : View.GONE);
        if (!two) return;
        Size z = BothPreview.secondSize(c, prefs);
        // The camera draws as the phone is held in its usual way, so a turned screen turns the picture back.
        boolean turned = screen % 180 != 0;
        float tall = Math.max(z.getWidth(), z.getHeight()) / (float) Math.min(z.getWidth(), z.getHeight());
        float seenW = turned ? tall : 1f, seenH = turned ? 1f : tall, k = Math.min(half / seenW, h / seenH);
        int sw = Math.round(seenW * k), sh = Math.round(seenH * k), vw = turned ? sh : sw, vh = turned ? sw : sh;
        lay(second, vw, vh, w - half + (half - vw) / 2, (h - vh) / 2);
        lay(secondFilm, sw, sh, w - half + (half - sw) / 2, (h - sh) / 2);
        second.setRotation(-screen);
        second.setScaleX(prefs.isDualFrontMain() ? 1f : -1f);       // a front camera shows itself as a mirror; its file does not
    }

    private void show(int x, int y, int w, int h) {
        if (seen.left == x && seen.top == y && seen.width() == w && seen.height() == h) return;
        seen.set(x, y, x + w, y + h);
        big.invalidateOutline();
    }

    private static View film(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Studio.SUNK);
        LivePage.round(v);
        return v;
    }

    private static void lay(View v, int w, int h, int x, int y) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width == w && lp.height == h && lp.leftMargin == x && lp.topMargin == y) return;
        lp.width = w;
        lp.height = h;
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = x;
        lp.topMargin = y;
        v.setLayoutParams(lp);
    }

    private FrameLayout.LayoutParams at(int w, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, gravity);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    private LinearLayout.LayoutParams below(float gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(gap);
        return lp;
    }

    @Override public void onLook(@NonNull FilmLook.State state) {
        boolean take = state == FilmLook.State.TAKE, ask = state == FilmLook.State.NOT_ALLOWED, busy = state == FilmLook.State.BUSY;
        words.setVisibility(take || ask || busy ? View.VISIBLE : View.GONE);
        if (!take) covered(false);
        wordsIcon.setText(take ? "fiber_manual_record" : ask ? "no_photography" : "videocam_off");
        wordsIcon.setTextColor(take ? Studio.DANGER : Studio.INK_DIM);
        wordsText.setText(take ? takeWords : ask ? R.string.camera_page_ask : R.string.camera_page_busy);
        wordsDo.setVisibility(ask ? View.VISIBLE : View.GONE);
        big.animate().alpha(state == FilmLook.State.OPENING ? 0.35f : 1f).setDuration(120).start();
        lenses.setEnabled(!take);
        paintAll();
    }

    @Override public void onNotAtOnce() {
        JoyToast.warn(c, R.string.dual_not_at_once, JoyToast.LENGTH_LONG).show();
        paintAll();
        host.onPicked();
    }

    private final Runnable ticking = new Runnable() {
        @Override public void run() {
            place();        // the phone may have been turned
            paint();
            main.postDelayed(this, LOOK_MS);
        }
    };

    /** The words on the picture. */
    private void paint() {
        long bits = bitsASecond();
        size.setText(c.getString(R.string.camera_page_size, Math.max(1L, Math.round(bits * 60d / 8d / 1_000_000d))));
        left.setText(c.getString(R.string.camera_page_left, CaptureRule.leftLabel(CaptureRule.secondsLeft(free, bits))));
        boolean live = look.state() == FilmLook.State.LIVE;
        boolean turn = live && !film.upright() && PhoneHold.inUse() % 180 == 0 && uprightPhone();
        hint.setVisibility(turn ? View.VISIBLE : View.GONE);
        hint.setText(R.string.camera_page_turn);
    }

    /** A tablet is wide as it is usually held; its sideways film needs no turning. */
    private boolean uprightPhone() {
        Display d = window().getDefaultDisplay();
        Point p = new Point();
        d.getRealSize(p);
        return d.getRotation() % 2 == 0 ? p.y > p.x : p.x > p.y;
    }

    private void paintAll() {
        place();
        closer.setVisibility(stamp && !FilmLook.twoFiles(prefs) && look.state() == FilmLook.State.LIVE ? View.VISIBLE : View.GONE);
        closer.setText(close ? R.string.stamp_page_whole : R.string.stamp_page_close);
        SheetKit.label(closer, closer.getText());
        boolean dual = prefs.getCameraSelection().isDual();
        lenses.setActive(dual ? LensRow.BOTH : Lenses.activeId(c, lenses.lenses()));
        String back = c.getString(R.string.capture_ui_back_short), front = c.getString(R.string.capture_ui_front_short);
        boolean frontMain = prefs.isDualFrontMain();
        bigName.setText(c.getString(R.string.camera_page_file, 1, frontMain ? front : back));
        secondName.setText(c.getString(R.string.camera_page_file, 2, frontMain ? back : front));
        paint();
    }

    // ── which camera ────────────────────────────────────────────────────────

    private void pick(@NonNull String id) {
        List<LensRule.Lens> row = lenses.lenses();
        int i = LensRule.indexOf(row, id);
        if (i < 0 || look.take()) return;
        if (prefs.getCameraSelection().isDual()) CaptureCamera.choose(c, CameraType.BACK);
        Lenses.switchTo(c, row.get(i), false, false);
        host.onPicked();
        changed();
    }

    private void pickBoth() {
        if (look.take()) return;
        CaptureCamera.choose(c, CameraType.DUAL_PIP);
        prefs.setSelectedBackCameraId(new DualCameraCapability(c).getConcurrentBackCameraId());
        prefs.setSelectedPhysicalCameraId(null);
        host.onPicked();
        changed();
    }

    // ── how much room ───────────────────────────────────────────────────────

    /** What a take writes each second: picture, second file and sound. */
    private long bitsASecond() {
        return prefs.getCurrentBitrate() + (FilmLook.twoFiles(prefs) ? 6_000_000L : 0L)
                + (prefs.isRecordAudioEnabled() ? prefs.getAudioBitrate() : 0L);
    }

    private int dp(float v) {
        return SheetKit.dp(c, v);
    }
}
