package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;

import java.lang.ref.WeakReference;

/**
 * The app's own banner, replacing stock toasts (UI-DIALOGS §K "Toast Undo", step 6): the glass card with its
 * title tab, words in ink, an optional Undo that is a black pill with a cyan outline and cyan words, and Joybot at
 * its start for errors and warnings (most information banners go without him). A new banner while one is up
 * takes its place, so repeats stack into the same Joybot instead of piling up.
 *
 * <p>It lives in the activity's own window, so it needs one: {@link JoyToast} falls back to a stock toast when the
 * app has no screen showing. While a sheet, dialog or pop-up lies over that window the banner stands in a small window
 * of its own above them all ({@link BannerWindow}): behind an open sheet nobody saw it (12-25).</p>
 */
public final class JoyBanner {

    /** What the banner says, which picks Joybot's still pose (pose table, "Banner:" rows). */
    public enum Kind {
        INFO(null), DONE("bow"), WARN("confused"), SELECT_FIRST("point-down"), ERROR("oops"), FILE_ERROR("checking-errors"),
        // Done, but the best-fitting act for what was done (owner 12-13: a trim says so with the scissors).
        TRIM("cutting-film"), DELETED("discarding-clip"), JOINED("joining-film"), EXPORTED("showcasing-video"),
        SOUND("listening"), COLOUR("color-grading"), WORDS("transcribing-audio"), COPIED("taking-notes"),
        SAVED("salute"), ARRANGED("arranging-clips"), TYPING("work");
        @Nullable final String act;
        Kind(@Nullable String act) { this.act = act; }
    }

    public static final long SHORT_MS = 2000L, LONG_MS = 3500L, ACTION_MS = 5000L;
    /** LIB-x1: a banner with two choices stays long enough to read both and pick one. */
    public static final long ACTION2_MS = 8000L;
    /** A button with more letters than this stands under the message (Undo, Watch and Try again stay beside it). */
    private static final int LONG_ACTION = 12;
    /** A button's height in the usual letters, dp; it grows with larger ones, so its word is never shaved. */
    private static final float PILL_H = 36f;
    /** Letters this much larger than usual: a button goes under the message, and the card may be wider. */
    private static final float LARGE = 1.3f;
    /** The most of the screen's height a message and its buttons take: what is being worked on stays in sight. A longer one ends in an ellipsis. */
    private static final float MOST = .5f;
    /** Its round-over, dp: a full pill up to 48 tall; a taller one (words on two lines) keeps its letters off the corners. */
    private static final float PILL_ROUND = 24f;

    private static WeakReference<Layer> showing = new WeakReference<>(null);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private JoyBanner() { }

    /** Show a banner on {@code a}. Main thread. */
    public static void show(@NonNull Activity a, @NonNull CharSequence words, @NonNull Kind kind, long ms,
                            @Nullable CharSequence action, @Nullable Runnable onAction) {
        show(a, words, kind, ms, action, onAction, 0f);
    }

    /**
     * As above, raised {@code liftDp} above its usual place: a room that keeps a bar along the bottom (JoyBrush's
     * selection bar) keeps its banner clear of it.
     */
    public static void show(@NonNull Activity a, @NonNull CharSequence words, @NonNull Kind kind, long ms,
                            @Nullable CharSequence action, @Nullable Runnable onAction, float liftDp) {
        show(a, words, kind, ms, action, onAction, null, null, liftDp);
    }

    /**
     * LIB-x1: two actions (an export's "Watch" and "Show in Library"): the pills sit on a line of their own under
     * the words, so neither squeezes the message.
     */
    public static void show(@NonNull Activity a, @NonNull CharSequence words, @NonNull Kind kind, long ms,
                            @Nullable CharSequence action, @Nullable Runnable onAction,
                            @Nullable CharSequence action2, @Nullable Runnable onAction2, float liftDp) {
        show(a, words, kind, ms, null, null, action, onAction, action2, onAction2, liftDp);
    }

    /**
     * As above with the one thing most people want next in front, solid green ({@code first}: "Share" on a finished title;
     * owner's pick 5B, 12-23). Three pills need the card's whole width, so they stand under Joybot and the words, and go
     * on to a second line where large text leaves no room.
     */
    public static void show(@NonNull Activity a, @NonNull CharSequence words, @NonNull Kind kind, long ms,
                            @Nullable CharSequence first, @Nullable Runnable onFirst,
                            @Nullable CharSequence action, @Nullable Runnable onAction,
                            @Nullable CharSequence action2, @Nullable Runnable onAction2, float liftDp) {
        ViewGroup host = a.findViewById(android.R.id.content);
        if (host == null || a.isFinishing()) return;
        Layer old = showing.get();
        if (old != null) old.takeAway();

        float d = a.getResources().getDisplayMetrics().density;
        Layer layer = new Layer(a);
        layer.setClipChildren(false);
        layer.setClipToPadding(false);
        layer.setId(R.id.dialogkit_banner);

        JoyDialogCard card = new JoyDialogCard(a);
        card.setRadius(24f);
        LinearLayout row = card.content();
        final float letters = a.getResources().getConfiguration().fontScale;
        final int most = Math.round(a.getResources().getDisplayMetrics().heightPixels * MOST);
        final int inRow = most - Math.round(16 * d);                      // (the row's own 8 dp above and below)
        BannerParts.Column whole = null;
        if (first != null) {
            row.setClipChildren(false);
            row.setClipToPadding(false);
            whole = new BannerParts.Column(a);
            row.addView(whole, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row = new LinearLayout(a);
            whole.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);    // Joybot rises above the row; a row clips at its padding even without clipChildren
        row.setPaddingRelative(Math.round(DialogGeometry.BANNER_PAD_L * d), Math.round(8 * d), Math.round(DialogGeometry.BANNER_PAD_R * d), Math.round(8 * d));

        if (kind.act != null) {
            DialogJoybot bot = new DialogJoybot(a);
            bot.play(kind.act);
            bot.noRing();
            int s = Math.round(DialogGeometry.JOYBOT_BANNER * d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
            // Joybot's end margin comes from the kit: the words start a breath past his body, never under it.
            // (start and end, not left and right: read from right to left he stands at the right, and touched the words)
            lp.setMargins(0, Math.round(DialogGeometry.BANNER_BOT_TOP * d), 0, Math.round(DialogGeometry.BANNER_BOT_BOTTOM * d));
            lp.setMarginStart(Math.round(DialogGeometry.BANNER_BOT_START * d));
            lp.setMarginEnd(Math.round(DialogGeometry.bannerBotEnd() * d));
            row.addView(bot, lp);
            bot.arrive(DialogKind.Arrival.POP, null, new android.graphics.Rect(), null);
        }
        BannerParts.Words t = new BannerParts.Words(a);
        t.setText(words);
        t.most = inRow;
        layer.words = t;
        layer.rowRound = most - inRow;
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTextColor(ContextCompat.getColor(a, R.color.s_ink));
        t.setTypeface(KitButtons.body(a, 500));
        // a button of several words goes under the message, or it squeezes it into a column of single words
        final boolean under = first != null || action2 != null || (action != null && action.length() > LONG_ACTION);
        final boolean below = under || (action != null && letters >= LARGE);
        if (whole != null) {
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            com.google.android.material.chip.ChipGroup pills = new com.google.android.material.chip.ChipGroup(a);   // (wraps)
            pills.setChipSpacingHorizontal(Math.round(6 * d));
            pills.setChipSpacingVertical(Math.round(6 * d));
            pills.setPadding(Math.round(12 * d), Math.round(2 * d), Math.round(12 * d), Math.round(12 * d));
            pills.addView(goPill(a, d, first, () -> { dismiss(layer); if (onFirst != null) onFirst.run(); }), pillSize());
            if (action != null) pills.addView(undoPill(a, d, action, () -> { dismiss(layer); if (onAction != null) onAction.run(); }), pillSize());
            if (action2 != null) pills.addView(undoPill(a, d, action2, () -> { dismiss(layer); if (onAction2 != null) onAction2.run(); }), pillSize());
            whole.addView(pills, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            whole.share(t, pills, Math.round(16 * d));
            layer.column = whole;
            layer.rowRound = card.content().getPaddingTop() + card.content().getPaddingBottom();
            whole.limit = most - layer.rowRound;
        } else if (!below) {
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (action != null) row.addView(undoPill(a, d, action, () -> { dismiss(layer); if (onAction != null) onAction.run(); }));
        } else {
            BannerParts.Column col = new BannerParts.Column(a);
            col.addView(t);
            BannerParts.Pills pills = new BannerParts.Pills(a, Math.round(6 * d));
            pills.setPadding(0, Math.round(6 * d), 0, 0);
            if (action != null) pills.addView(undoPill(a, d, action, () -> { dismiss(layer); if (onAction != null) onAction.run(); }));
            if (action2 != null) pills.addView(undoPill(a, d, action2, () -> { dismiss(layer); if (onAction2 != null) onAction2.run(); }));
            col.addView(pills, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            col.share(t, pills, 0);
            col.limit = inRow;
            layer.column = col;
            if (com.fadcam.BuildConfig.DEBUG) {
                // Debug: where each pill is on screen, for checks that cannot read a screen with Joybot moving.
                pills.postDelayed(() -> {
                    for (int k = 0; k < pills.getChildCount(); k++) {
                        View p = pills.getChildAt(k);
                        int[] at = new int[2];
                        p.getLocationOnScreen(at);
                        android.util.Log.d("JoyBanner", "pill '" + ((TextView) p).getText() + "' at "
                                + (at[0] + p.getWidth() / 2) + "," + (at[1] + p.getHeight() / 2));
                    }
                }, 700L);
            }
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        int maxW = Math.round(300 * d * (letters >= LARGE ? letters : 1f)) + card.getPaddingLeft() + card.getPaddingRight();
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Math.min(maxW, screenW - Math.round(28 * d)),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);   // where a toast sits
        clp.bottomMargin = Math.round((24 + Math.max(0f, liftDp)) * d);
        if (keyboardUnseen(a)) {
            int screenH = a.getResources().getDisplayMetrics().heightPixels;
            if (screenH > screenW) clp.bottomMargin = Math.max(clp.bottomMargin, Math.round(screenH * .45f));
            else clp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        }
        // A long message in large letters may fill the screen: Joybot's head, over the card, stays on it.
        final int head = kind.act != null && (clp.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM ? Math.round(24 * d) : 0;
        clp.topMargin = head;
        final int rest = clp.bottomMargin;
        clp.bottomMargin = Math.max(rest, aboveButtons(host, d));     // until the layer hears what it is padded by
        layer.addView(card, clp);
        layer.raised = Math.round((24 + Math.max(0f, liftDp)) * d);
        layer.buttons = first != null || action != null || action2 != null;
        if (layer.buttons) com.fadcam.ui.TouchDelegates.growAll(card.content(), 48);     // (the empty space round a button presses it too)
        final int gravity = clp.gravity;
        layer.onScreen = () -> {
            clp.gravity = gravity;
            clp.topMargin = head;
            clp.bottomMargin = Math.max(rest, aboveButtons(host, d));
            layer.setPadding(0, 0, 0, 0);
            layer.room(BannerRoom.ANY);
            // Above every bar in the room: a header with its own elevation was drawing over Joybot's head and cutting
            // off his eyes when he bowed (owner 12-13).
            layer.setElevation(64f * d);
            layer.setTranslationZ(64f * d);
            ViewCompat.setOnApplyWindowInsetsListener(layer, (v, w) -> {
                Insets i = w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                int up = Math.max(rest, aboveButtons(host, d) - i.bottom);
                if (up != clp.bottomMargin) { clp.bottomMargin = up; card.setLayoutParams(clp); }
                return w;
            });
            // Glass from a still taken before the banner is in the picture.
            if (JoyDialog.blurAvailable(a)) GlassStill.capture(a, card, () -> layer.getParent() != null && !layer.over);
            host.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            layer.setClickable(false);
            ViewCompat.requestApplyInsets(layer);
            layer.writing = new BannerWriting(host, layer, clp, layer::room, kind.act != null ? Math.round(24 * d) : 0);
            layer.follow = () -> {
                // the Library opened under a message that was already up: "Saved" lay on its row Camera, Screen (12-31).
                // Only ever up, and only when a row needs it: a message does not jump about.
                int up = Math.max(rest, aboveButtons(host, d) - layer.getPaddingBottom());
                if (up > clp.bottomMargin) { clp.bottomMargin = up; card.setLayoutParams(clp); }
            };
            host.getViewTreeObserver().addOnGlobalLayoutListener(layer.follow);
        };
        // (over a sheet the card stays solid: the still is of the screen under the sheet)
        final boolean over = BannerWindow.covered(a) && layer.standOver(a);
        if (over) MAIN.post(() -> settle(layer, a));
        else layer.onScreen.run();
        showing = new WeakReference<>(layer);

        arrive(card);
        final String aloud = BannerSpeech.spoken(words, first, action, action2);
        if (over) card.post(() -> card.announceForAccessibility(aloud));   // (its window is not up yet)
        else card.announceForAccessibility(aloud);
        long least = under ? Math.max(ms, ACTION2_MS) : action != null ? Math.max(ms, ACTION_MS) : ms;
        MAIN.postDelayed(() -> { if (!layer.stands) dismiss(layer); }, BannerTime.of(least, words.length(), asked(a, least, under || action != null)));
    }

    /**
     * A banner for something that is going on ("Drag an edge to crop", with Done): it stays as long as {@code goesOn} says so and
     * goes when that ends. Another message may take its place; it comes back when that one has gone. Main thread.
     */
    public static void showWhile(@NonNull Activity a, @NonNull CharSequence words, @NonNull Kind kind, @NonNull CharSequence action,
                                 @NonNull Runnable onAction, float liftDp, @NonNull java.util.function.BooleanSupplier goesOn) {
        standing = new Standing(new WeakReference<>(a), words, kind, action, onAction, liftDp, goesOn);
        stand(standing, a);
        MAIN.removeCallbacks(LOOK);
        MAIN.postDelayed(LOOK, LOOK_MS);
    }

    private static final class Standing {
        final WeakReference<Activity> screen;
        final CharSequence words, action;
        final Kind kind;
        final Runnable onAction;
        final float liftDp;
        final java.util.function.BooleanSupplier goesOn;

        Standing(WeakReference<Activity> screen, CharSequence words, Kind kind, CharSequence action, Runnable onAction, float liftDp,
                 java.util.function.BooleanSupplier goesOn) {
            this.screen = screen;
            this.words = words;
            this.kind = kind;
            this.action = action;
            this.onAction = onAction;
            this.liftDp = liftDp;
            this.goesOn = goesOn;
        }
    }

    private static final long LOOK_MS = 400L;
    @Nullable private static Standing standing;
    private static final Runnable LOOK = JoyBanner::look;

    private static void look() {
        Standing s = standing;
        if (s == null) return;
        Activity a = s.screen.get();
        if (a == null || a.isFinishing() || a.isDestroyed() || !s.goesOn.getAsBoolean()) {
            standing = null;
            Layer up = showing.get();
            if (up != null && up.stands && !up.leaving) dismiss(up);
            return;
        }
        if (showing() == null) stand(s, a);
        MAIN.postDelayed(LOOK, LOOK_MS);
    }

    private static void stand(@NonNull Standing s, @NonNull Activity a) {
        Layer was = showing.get();
        show(a, s.words, s.kind, LONG_MS, s.action, s.onAction, s.liftDp);
        Layer now = showing.get();
        if (now != null && now != was) now.stands = true;
    }

    private static void arrive(@NonNull View card) {
        card.setAlpha(0f);
        card.setScaleX(.82f);
        card.setScaleY(.82f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420L)
                .setInterpolator(new PathInterpolator(.3f, 1.5f, .5f, 1f)).start();
    }

    /** The sheet it was said from closed in the same breath ("Pinned", with Undo): it belongs on the screen after all. Before anyone has seen it. */
    private static void settle(@NonNull Layer l, @NonNull Activity a) {
        if (showing.get() != l || !l.over || l.leaving || a.isFinishing() || a.isDestroyed() || BannerWindow.covered(a)) return;
        l.getChildAt(0).animate().cancel();
        l.takeAway();
        l.onScreen.run();
        arrive(l.getChildAt(0));
    }

    /** Longer for someone who has asked their phone for more time to read or to take action. */
    private static long asked(@NonNull Activity a, long ms, boolean buttons) {
        android.view.accessibility.AccessibilityManager am = a.getSystemService(android.view.accessibility.AccessibilityManager.class);
        if (am == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return ms;
        return am.getRecommendedTimeoutMillis((int) ms, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT
                | (buttons ? android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS : 0));
    }

    /**
     * How far from the bottom of the screen a banner sits to clear the row of buttons marked {@code dialogkit_keep_clear} (Studio's, for what is
     * picked): "Together now" lay on the very buttons wanted next (12-23). The main screen's row of tabs is such a row in every
     * room that shows it: "Saved" lay on the tabs (12-29). 0 with no such row at the bottom.
     */
    private static int aboveButtons(@NonNull ViewGroup host, float d) {
        // (a screen opened over the rooms, the Library or Settings, covers the tabs: they are not in sight then)
        View over = host.findViewById(R.id.overlay_fragment_container);
        View tabs = over != null && over.getVisibility() == View.VISIBLE ? null : host.findViewById(R.id.nav_container);
        int above = Math.max(reach(host, host.findViewById(R.id.dialogkit_keep_clear)), reach(host, tabs));
        // (a row that has an id of its own is marked by its tag: the Capture room's, with the red button)
        above = Math.max(above, reach(host, host.findViewWithTag("dialogkit_keep_clear")));
        // (the Library's rows of kinds, its search, and the buttons for several picked: always at its foot, taller with large letters)
        above = Math.max(above, reach(host, host.findViewById(R.id.library_dock), 2 * host.getHeight() / 3));
        above = Math.max(above, reach(host, host.findViewById(R.id.library_batch), 2 * host.getHeight() / 3));
        return above == 0 ? 0 : above + Math.round(8 * d);
    }

    /** How far up from the bottom of the screen {@code row} reaches, px; 0 when it is not there or not at the bottom. */
    private static int reach(@NonNull ViewGroup host, @Nullable View row) {
        return reach(host, row, host.getHeight() / 3);     // (higher up: it floats beside what is picked)
    }

    private static int reach(@NonNull ViewGroup host, @Nullable View row, int most) {
        if (row == null || !row.isShown() || row.getHeight() == 0) return 0;
        int[] h = new int[2], r = new int[2];
        host.getLocationInWindow(h);
        row.getLocationInWindow(r);
        int above = h[1] + host.getHeight() - r[1];
        return above <= 0 || above > most ? 0 : above;
    }

    /**
     * Someone is typing and this window cannot tell where the keyboard is: Android 10 and older give a window that
     * ignores the keyboard (Studio's) no height for it, and the banner sat behind the keys, unseen ("Couldn't read
     * that time", 12-22). It then goes higher than a keyboard reaches, or to the top of a phone held sideways.
     */
    private static boolean keyboardUnseen(@NonNull Activity a) {
        if (android.os.Build.VERSION.SDK_INT >= 30) return false;
        int adjust = a.getWindow().getAttributes().softInputMode & android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;
        if (adjust != android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING) return false;
        View typing = a.getCurrentFocus();
        return typing != null && typing.onCheckIsTextEditor();
    }

    /** Take a banner away (it fades); safe to call twice. */
    private static void dismiss(@NonNull Layer layer) {
        if (layer.getParent() == null) return;
        View card = layer.getChildAt(0);
        if (card == null) { layer.takeAway(); return; }
        layer.leaving = true;
        card.animate().alpha(0f).translationY(12f).setDuration(180L).withEndAction(layer::takeAway).start();
    }

    /** Take away whatever banner is up. */
    public static void cancelShowing() {
        Layer l = showing.get();
        if (l != null) dismiss(l);
    }

    /** The banner that is up, wherever it stands (in the screen, or over a sheet), or null. For checks: look here, not in the activity's views. */
    @Nullable
    public static ViewGroup showing() {
        Layer l = showing.get();
        return l == null || l.getParent() == null || l.leaving ? null : l;
    }

    /**
     * A sheet, dialog or pop-up is opening ({@code content}: any view of it). A banner that is already up is lifted over
     * it. {@code HoverLabels} tells this of every sheet and dialog, so no sheet has to. Main thread.
     */
    public static void opening(@NonNull View content) {
        if (content.isAttachedToWindow()) {
            BannerWindow.opened(content);
            MAIN.post(JoyBanner::lift);
            return;
        }
        // It is told of before Android has put it up: until then nothing lies over anything, and a look now would see none.
        // Not explained (12-25, Android 11): without this wait a message above two sheets was not on top for 2 s after a question
        // opened, yet a picture taken within the next second showed it there, and nothing here lifts it so late. With the wait it
        // was never seen under the question once that was up: 0 of 71 looks, about one a frame, in two rounds (ToastOnTopTest, row 6).
        content.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) {
                v.removeOnAttachStateChangeListener(this);
                BannerWindow.opened(v);
                MAIN.post(JoyBanner::lift);
            }
            @Override public void onViewDetachedFromWindow(@NonNull View v) { }
        });
    }

    /** This screen is going for good: a banner window of its own goes with it, or Android calls it leaked. */
    static void screenGone(@NonNull Activity a) {
        Layer l = showing.get();
        if (l != null && l.over && JoyDialog.activity(l.getContext()) == a) l.takeAway();
    }

    /** Something came over the banner: it moves above it, as it is, with the time it has left. */
    private static void lift() {
        Layer l = showing.get();
        if (l == null || l.getParent() == null || l.leaving) return;
        Activity a = JoyDialog.activity(l.getContext());
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (l.over ? BannerWindow.isTop(a, l) : !BannerWindow.covered(a)) return;
        l.takeAway();
        View card = l.getChildAt(0);
        card.animate().cancel();
        card.setAlpha(1f);
        card.setScaleX(1f);
        card.setScaleY(1f);
        if (l.standOver(a)) ((JoyDialogCard) card).setBehind(null, 1f, 0, 0);
        else l.onScreen.run();       // Android would not: back on the screen itself, never lost, never twice
    }

    /** The banner's own layer: the whole screen's size inside the activity, or a window just round the card over a sheet. */
    private static final class Layer extends FrameLayout {
        /** How far above the bottom the card rests, in pixels. */
        int raised;
        boolean buttons, over, leaving;
        /** It has no time of its own: {@link #showWhile} takes it away. */
        boolean stands;
        /** What gives way to a field being typed in, and the empty space above and below it in the card, px. */
        BannerParts.Words words;
        @Nullable BannerParts.Column column;
        int rowRound;
        /** Puts it in the activity's own views, where it is at home. */
        Runnable onScreen;
        /** Keeps it off the line being written there. */
        @Nullable BannerWriting writing;
        /** Lifts it off a row of buttons that came under it. */
        @Nullable android.view.ViewTreeObserver.OnGlobalLayoutListener follow;

        Layer(@NonNull Context c) { super(c); }

        /** Put it in a window above everything of this screen; false if Android will not. */
        boolean standOver(@NonNull Activity a) {
            ViewCompat.setOnApplyWindowInsetsListener(this, null);         // the window itself keeps clear of the bars and the keyboard
            over = BannerWindow.add(a, this, (LayoutParams) getChildAt(0).getLayoutParams(), raised, buttons, this::fit);
            return over;
        }

        /** Its window may be that tall: the words give way, the buttons do not. */
        private void fit(int window) {
            room(window == BannerRoom.ANY ? window : window - getPaddingTop() - getPaddingBottom());
        }

        /** The same for the card, on the screen itself. */
        private void room(int tall) {
            View card = getChildAt(0);
            int left = tall == BannerRoom.ANY ? tall : tall - card.getPaddingTop() - card.getPaddingBottom() - rowRound;
            if (column != null) column.near = left;
            else words.near = left;
            words.requestLayout();
        }

        void takeAway() {
            if (writing != null) writing.stop();
            writing = null;
            if (follow != null && getParent() instanceof ViewGroup) ((ViewGroup) getParent()).getViewTreeObserver().removeOnGlobalLayoutListener(follow);
            follow = null;
            if (over) BannerWindow.remove(this);
            else if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
            over = false;
        }

        /** The screen under the banner lost the focus: a sheet or dialog may have opened over it. */
        @Override
        public void onWindowFocusChanged(boolean has) {
            super.onWindowFocusChanged(has);
            if (!has && !over) MAIN.post(JoyBanner::lift);
        }
    }

    @NonNull
    private static ViewGroup.LayoutParams pillSize() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** The thing to do next: the same pill, solid green with dark words. */
    @NonNull
    private static View goPill(@NonNull Context c, float d, @NonNull CharSequence label, @NonNull Runnable tap) {
        AppCompatButton b = (AppCompatButton) undoPill(c, d, label, tap);
        GradientDrawable g = new GradientDrawable();
        g.setColor(com.fadcam.ui.faditor.Studio.GO);
        g.setCornerRadius(PILL_ROUND * d);
        b.setBackground(g);
        b.setTextColor(com.fadcam.ui.faditor.Studio.ON_GO);
        return b;
    }

    /** Undo: a pill (full round-over), black with a cyan outline and cyan words. Never the cloudy grey. */
    @NonNull
    private static View undoPill(@NonNull Context c, float d, @NonNull CharSequence label, @NonNull Runnable tap) {
        AppCompatButton b = new AppCompatButton(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(KitButtons.body(c, 600));
        int cyan = ContextCompat.getColor(c, R.color.s_armed);
        b.setTextColor(cyan);
        GradientDrawable g = new GradientDrawable();
        g.setColor(ContextCompat.getColor(c, R.color.s_ground));
        g.setCornerRadius(PILL_ROUND * d);
        g.setStroke(Math.max(1, Math.round(1.5f * d)), cyan);
        b.setBackground(g);
        b.setBackgroundTintList(null);
        b.setStateListAnimator(null);
        b.setMinHeight(Math.round(PILL_H * d));
        b.setMinimumHeight(Math.round(PILL_H * d));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Math.round(14 * d), Math.round(4 * d), Math.round(14 * d), Math.round(4 * d));
        TooltipCompat.setTooltipText(b, label);
        b.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(pillSize());
        lp.setMarginStart(Math.round(12 * d));
        b.setLayoutParams(lp);
        return b;
    }
}
