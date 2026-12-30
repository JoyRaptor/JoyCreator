package com.fadcam.ui.livepage;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.RoomWallpaper;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.RoomChat;
import com.fadcam.ui.type.Type;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * "See it while you set it" (owner's pick, 12-23): a settings page whose result stands live at the top while the choices
 * are made under it. Big tiles for what people change most, pill rows for the rest; a tapped one opens its choices in
 * place, one at a time. The camera, sound, screen and watermark pages are made of this.
 */
@SuppressLint("ViewConstructor")
public final class LivePage extends LinearLayout {

    /** One setting: what it is, what it is set to, and how its choices are laid out. */
    public static final class Choice {
        final String icon;
        final CharSequence title;
        final Supplier<CharSequence> value;
        final Consumer<Body> fill;
        /** Why it cannot be used now; null when it can. */
        Supplier<CharSequence> cannot = () -> null;
        BooleanSupplier shown = () -> true;
        @Nullable BooleanSupplier ticked;
        @Nullable Consumer<Boolean> onTick;
        int id = View.NO_ID;
        /** Stands in the row in place of the icon. */
        @Nullable View picture;
        /** True while there is nothing here to tick: the row only says why. */
        BooleanSupplier noBox = () -> false;

        public Choice(@NonNull String icon, @NonNull CharSequence title, @NonNull Supplier<CharSequence> value,
                @NonNull Consumer<Body> fill) {
            this.icon = icon;
            this.title = title;
            this.value = value;
            this.fill = fill;
        }

        /** A plain on or off: a tick box in the row itself; {@code about} is said under it on a long hold or hover. */
        public static Choice tick(@NonNull String icon, @NonNull CharSequence title, @NonNull CharSequence about,
                @NonNull BooleanSupplier ticked, @NonNull Consumer<Boolean> onTick) {
            Choice c = new Choice(icon, title, () -> about, b -> { });
            c.ticked = ticked;
            c.onTick = onTick;
            return c;
        }

        /** A tick box whose words change with how things stand. */
        public static Choice tick(@NonNull String icon, @NonNull CharSequence title, @NonNull Supplier<CharSequence> about,
                @NonNull BooleanSupplier ticked, @NonNull Consumer<Boolean> onTick) {
            Choice c = new Choice(icon, title, about, b -> { });
            c.ticked = ticked;
            c.onTick = onTick;
            return c;
        }

        public Choice cannot(@NonNull Supplier<CharSequence> why) {
            cannot = why;
            return this;
        }

        public Choice shown(@NonNull BooleanSupplier when) {
            shown = when;
            return this;
        }

        /** What a tick puts on the film, small, in place of the icon. */
        public Choice picture(@NonNull View small) {
            picture = small;
            return this;
        }

        public Choice noBox(@NonNull BooleanSupplier when) {
            noBox = when;
            return this;
        }

        public Choice id(int id) {
            this.id = id;
            return this;
        }
    }

    private final class Shown {
        final Choice choice;
        final View view;
        final TextView title, value;
        final boolean tile;
        final Body body;
        @Nullable CompoundButton box;

        Shown(Choice choice, View view, TextView title, TextView value, boolean tile, Body body) {
            this.choice = choice;
            this.view = view;
            this.title = title;
            this.value = value;
            this.tile = tile;
            this.body = body;
        }
    }

    private static final float CORNER_DP = 14f;

    /** Where the result shows. */
    public final FrameLayout stage;
    private final LinearLayout halves, list;
    private final List<Shown> all = new ArrayList<>();
    @Nullable private Choice open;
    private boolean held, snug, straightOnPrint, bringing;
    /** Studio's film doodles, on the empty canvas around the picture. */
    private final RoomWallpaper print;

    public LivePage(@NonNull Context c, @NonNull CharSequence title, @NonNull Runnable back) {
        super(c);
        setOrientation(VERTICAL);
        setBackgroundColor(Studio.GROUND);
        setClickable(true);
        setFocusableInTouchMode(true);
        print = new RoomWallpaper(c);

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), 0, dp(16), 0);
        TextView arrow = SheetKit.iconButton(c, "arrow_back", Studio.INK_DIM, c.getString(R.string.livepage_back_hint));
        arrow.setOnClickListener(v -> back.run());
        arrow.setId(R.id.livepage_back);
        top.addView(arrow, new LayoutParams(dp(44), dp(44)));
        TextView name = text(c, title, 19f, Studio.INK);
        Type.display(name, Type.EXTRA);
        name.setLetterSpacing(-0.02f);
        name.setSingleLine(true);   // so a cut title is seen as cut and steps down, instead of losing its last word
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.WordFit.bigWhenItFits(name, 13f);
        LayoutParams np = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        np.setMarginStart(dp(4));
        top.addView(name, np);
        top.addView(joybot(c, title), new LayoutParams(dp(40), dp(40)));
        addView(top, new LayoutParams(LayoutParams.MATCH_PARENT, dp(52)));

        halves = new LinearLayout(c);
        addView(halves, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        stage = new FrameLayout(c);
        stage.setId(R.id.livepage_stage);
        round(stage);
        halves.addView(stage);
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(28));
        list = new LinearLayout(c);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(12), dp(4), dp(12), 0);
        scroll.addView(list);
        halves.addView(scroll);
        arrange(0, 0);
    }

    /** Joybot's button as in Studio and every other room; his chat opens on these settings. */
    private static View joybot(Context c, CharSequence title) {
        ImageView joy = new ImageView(c);
        joy.setId(R.id.livepage_joybot);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setBackgroundResource(R.drawable.joybot_orb);
        joy.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK));
        joy.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = SheetKit.dp(c, 4);
        joy.setPadding(p, p, p, p);
        SheetKit.label(joy, c.getString(R.string.livepage_ask_joybot, title));
        SheetKit.press(joy);
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);         // he flies out of here
        joy.setOnClickListener(v -> {
            Context a = c;
            while (a instanceof ContextWrapper && !(a instanceof Activity)) a = ((ContextWrapper) a).getBaseContext();
            if (!(a instanceof Activity)) return;
            RoomChat.open((Activity) a, v, new Intent(a, ChatAssistantActivity.class)
                    .putExtra(ChatAssistantActivity.EXTRA_ROOM, "LOBBY")
                    .putExtra(ChatAssistantActivity.EXTRA_STARTER_TEXT, c.getString(R.string.livepage_joybot_starter, title)));
        });
        return joy;
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }

    private static TextView text(Context c, CharSequence words, float sp, int colour) {
        TextView t = new TextView(c);
        t.setText(words);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Rounded like the stage. */
    public static void round(@NonNull View v) {
        int r = SheetKit.dp(v.getContext(), CORNER_DP);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    /** One of a few pictures to choose from: ringed when it is the one. */
    public static void chosen(@NonNull View v, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(SheetKit.dp(v.getContext(), 14));
        g.setColor(on ? Studio.ARMED & 0x00FFFFFF | 0x33000000 : Studio.RAISED);
        if (on) g.setStroke(SheetKit.dp(v.getContext(), 2), Studio.ARMED);
        v.setBackground(g);
        v.setSelected(on);
    }

    /** Android's own page for this app: the only way left once a permission was refused for good. */
    public static void appSettings(@NonNull Context c) {
        try {
            c.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", c.getPackageName(), null)));
        } catch (Exception ignored) { }
    }

    public static float corner(@NonNull Context c) {
        return SheetKit.dp(c, CORNER_DP);
    }

    /** What a film leaves out is shown this strong: as Studio shows what hangs over its canvas. */
    public static final int CUT_ALPHA = com.fadcam.ui.faditor.overlay.TextOverlayLayer.OVERHANG_ALPHA;

    /** The page's print as it lies behind {@code on}, a view on the stage. */
    public static void print(@NonNull View on, @NonNull Canvas canvas) {
        int x = 0, y = 0;
        View v = on;
        while (!(v instanceof LivePage)) {
            x += v.getLeft();
            y += v.getTop();
            if (!(v.getParent() instanceof View)) return;
            v = (View) v.getParent();
        }
        canvas.save();
        canvas.translate(-x, -y);
        ((LivePage) v).print(canvas);
        canvas.restore();
    }

    /** The same, on the part {@code seen} of a view larger than what shows of it. */
    public static void round(@NonNull View v, @NonNull Rect seen) {
        int r = SheetKit.dp(v.getContext(), CORNER_DP);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(seen, r);
            }
        });
        v.setClipToOutline(true);
    }

    /** A glass pill of words for on top of the picture. */
    @NonNull
    public static TextView glass(@NonNull Context c, @NonNull CharSequence words, boolean mono) {
        TextView t = text(c, words, 12f, Studio.INK);
        if (mono) Type.mono(t, Type.SEMIBOLD); else Type.body(t, Type.SEMIBOLD);
        t.setPadding(SheetKit.dp(c, 10), SheetKit.dp(c, 6), SheetKit.dp(c, 10), SheetKit.dp(c, 6));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x99000000);
        g.setCornerRadius(SheetKit.dp(c, 16));
        t.setBackground(g);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    // ── the picture above the choices, or beside them on a wide window ───────────

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        post(() -> arrange(getWidth(), getHeight()));
    }

    /** The print runs from edge to edge behind the picture, as on Studio's canvas; never behind the choices. */
    @Override protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        print(canvas);
    }

    private void print(Canvas canvas) {
        if (straightOnPrint) {
            printFading(canvas);
            return;
        }
        boolean wide = halves.getOrientation() == HORIZONTAL;
        int w = wide ? stage.getRight() + dp(4) : getWidth(), h = wide ? halves.getHeight() : stage.getBottom() + dp(6);
        if (w <= 0 || h <= 0) return;
        int back = canvas.save();
        canvas.translate(0, halves.getTop());
        canvas.clipRect(0, 0, w, h);
        print.draw(canvas, w, h);
        canvas.restoreToCount(back);
    }

    /**
     * What is on the stage stands straight on the print, with no face of its own: the print then fades out under it, or
     * beside it on a wide window, instead of stopping at a line.
     */
    public void straightOnPrint() {
        straightOnPrint = true;
        invalidate();
    }

    private void printFading(Canvas canvas) {
        boolean wide = halves.getOrientation() == HORIZONTAL, mirrored = wide && getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int out = dp(wide ? 28 : 44), soft = dp(wide ? 72 : 96);
        int left = mirrored ? Math.max(0, stage.getLeft() - out) : 0, right = wide && !mirrored ? stage.getRight() + out : getWidth();
        int w = right - left, h = wide ? halves.getHeight() : stage.getBottom() + out;
        if (w <= 0 || h <= 0) return;
        int back = canvas.save();
        canvas.translate(left, halves.getTop());
        canvas.clipRect(0, 0, w, h);
        print.draw(canvas, w, h);
        GradientDrawable fade = new GradientDrawable(!wide ? GradientDrawable.Orientation.TOP_BOTTOM
                : mirrored ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Studio.GROUND & 0x00FFFFFF, Studio.GROUND});
        if (!wide) fade.setBounds(0, h - soft, w, h);
        else fade.setBounds(mirrored ? 0 : w - soft, 0, mirrored ? soft : w, h);
        fade.draw(canvas);
        canvas.restoreToCount(back);
    }

    /** The stage is only as tall as what stands on it needs, within its usual height. Again when that changed. */
    public void snug() {
        snug = true;
        if (getWidth() > 0) arrange(getWidth(), getHeight());
    }

    private void arrange(int w, int h) {
        boolean wide = w > h;
        halves.setOrientation(wide ? HORIZONTAL : VERTICAL);
        LayoutParams a = wide ? new LayoutParams(Math.round(w * 0.46f), LayoutParams.MATCH_PARENT)
                : new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(dp(200), Math.round(h * 0.42f)));
        a.setMargins(dp(12), dp(2), dp(wide ? 0 : 12), dp(wide ? 12 : 6));
        if (snug && !wide && stage.getChildCount() > 0) {
            View on = stage.getChildAt(0);
            on.measure(MeasureSpec.makeMeasureSpec(w - dp(24), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            a.height = Math.min(a.height, on.getMeasuredHeight());
        }
        View scroll = halves.getChildAt(1);
        LayoutParams b = wide ? new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                : new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        stage.setLayoutParams(a);
        scroll.setLayoutParams(b);
    }

    // ── making it ───────────────────────────────────────────────────────

    /** Tiles in rows of the given lengths; the open one's choices show under them all. */
    public void tiles(int[] rows, Choice... choices) {
        Body body = new Body(card());
        int i = 0;
        for (int n : rows) {
            LinearLayout line = new LinearLayout(getContext());
            for (int k = 0; k < n; k++, i++) line.addView(tile(choices[i], body), tileAt(k));
            LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(56));
            lp.topMargin = dp(6);
            list.addView(line, lp);
        }
        list.addView(body.box, under());
    }

    private LayoutParams tileAt(int k) {
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        if (k > 0) lp.setMarginStart(dp(6));
        return lp;
    }

    private LayoutParams under() {
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        return lp;
    }

    private View tile(Choice choice, Body body) {
        Context c = getContext();
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(VERTICAL);
        t.setGravity(Gravity.CENTER);
        TextView value = text(c, "", 18f, Studio.INK), title = text(c, choice.title, 11f, Studio.INK_FAINT);
        Type.display(value, Type.EXTRA);
        value.setMaxLines(1);               // not single-line: those never shrink to fit
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(value, 11, 18, 1, TypedValue.COMPLEX_UNIT_SP);
        value.setGravity(Gravity.CENTER);
        Type.body(title, Type.MEDIUM);
        t.addView(value, new LayoutParams(LayoutParams.MATCH_PARENT, dp(23)));
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(3);
        t.addView(title, lp);
        t.setPadding(dp(6), 0, dp(6), 0);
        add(choice, t, title, value, true, body);
        return t;
    }

    public void section(@NonNull CharSequence name) {
        TextView t = text(getContext(), name, 10f, Studio.INK_FAINT);
        Type.mono(t, Type.MEDIUM);
        t.setAllCaps(true);
        t.setLetterSpacing(0.12f);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(14), dp(16), 0, dp(2));
        list.addView(t, lp);
    }

    /** A pill row; its choices open right under it. */
    public void row(@NonNull Choice choice) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(48));
        r.setPadding(dp(16), dp(6), dp(12), dp(6));
        TextView icon = text(c, choice.icon, 20f, Studio.INK_DIM);
        icon.setTypeface(SheetKit.icons(c));
        icon.setGravity(Gravity.CENTER);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (choice.picture == null) {
            r.addView(icon, new LayoutParams(dp(24), dp(24)));
        } else {
            choice.picture.setBackgroundColor(Studio.SUNK);
            round(choice.picture);
            r.addView(choice.picture, new LayoutParams(dp(100), dp(56)));
        }
        TextView title = text(c, choice.title, 14f, Studio.INK), value = text(c, "", 13f, Studio.INK_DIM);
        Type.body(title, Type.MEDIUM);
        Type.body(value, Type.REGULAR);
        if (choice.ticked != null) {
            // What a tick means takes a sentence: under its name, where all of it fits.
            LinearLayout both = new LinearLayout(c);
            both.setOrientation(VERTICAL);
            value.setTextSize(12f);
            both.addView(title);
            both.addView(value);
            LayoutParams bp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            bp.setMargins(dp(12), dp(3), dp(10), dp(3));
            r.addView(both, bp);
        } else {
            value.setGravity(Gravity.END);
            value.setMaxLines(2);
            LayoutParams tp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            tp.setMarginStart(dp(12));
            r.addView(title, tp);
            LayoutParams vp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            vp.setMargins(dp(12), 0, dp(8), 0);
            r.addView(value, vp);
        }
        Body body = new Body(card());
        Shown s = add(choice, r, title, value, false, body);
        if (choice.ticked != null) {
            s.box = SheetKit.tickBox(c);
            s.box.setClickable(false);
            s.box.setMinWidth(0);
            s.box.setMinimumWidth(0);
            s.box.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(s.box, new LayoutParams(dp(28), dp(28)));
        } else {
            TextView more = text(c, "expand_more", 20f, Studio.INK_OFF);
            more.setTypeface(SheetKit.icons(c));
            more.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(more);
        }
        list.addView(r, under());
        list.addView(body.box, under());
    }

    /** Anything else, at the end. */
    public void foot(@NonNull View v) {
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(20);
        list.addView(v, lp);
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Studio.PANEL);
        g.setCornerRadius(dp(CORNER_DP));
        box.setBackground(g);
        box.setVisibility(GONE);
        return box;
    }

    private Shown add(Choice choice, View v, TextView title, TextView value, boolean tile, Body body) {
        Shown s = new Shown(choice, v, title, value, tile, body);
        if (choice.id != NO_ID) v.setId(choice.id);
        v.setClickable(true);
        v.setFocusable(true);
        SheetKit.press(v);
        v.setOnClickListener(x -> tapped(s));
        all.add(s);
        return s;
    }

    private void tapped(Shown s) {
        if (s.choice.noBox.getAsBoolean()) return;
        if (s.choice.onTick != null && s.choice.cannot.get() == null) {
            s.choice.onTick.accept(!s.choice.ticked.getAsBoolean());
            refresh();
            return;
        }
        open(open == s.choice ? null : s.choice);
    }

    public void open(@Nullable Choice choice) {
        open = choice;
        refresh();
        for (Shown s : all) {
            if (s.choice == choice && !s.tile) {
                s.body.box.post(() -> s.body.box.requestRectangleOnScreen(
                        new android.graphics.Rect(0, 0, s.body.box.getWidth(), s.body.box.getHeight() + dp(12)), false));
            }
        }
    }

    /**
     * Brings one row into sight and lights it for a moment. The picture above takes its size a little later and would push the row out
     * again, so it is held there until a finger comes down, or for three seconds.
     */
    public void bring(int row) {
        View v = findViewById(row);
        if (v == null) return;
        bringing = true;
        ViewTreeObserver.OnGlobalLayoutListener keep = () -> {
            if (bringing && v.getHeight() > 0) v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight() + dp(12)), true);
        };
        getViewTreeObserver().addOnGlobalLayoutListener(keep);
        postDelayed(() -> v.setPressed(true), 400);
        postDelayed(() -> v.setPressed(false), 1300);
        postDelayed(() -> {
            bringing = false;
            getViewTreeObserver().removeOnGlobalLayoutListener(keep);
        }, 3000);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        bringing = false;
        return super.dispatchTouchEvent(e);
    }

    // ── showing how things stand ───────────────────────────────────────────

    /** Read every value again and lay the open one's choices out anew. */
    public void refresh() {
        if (held) return;               // a finger is on a slider in there
        List<Body> used = new ArrayList<>();
        for (Shown s : all) {
            boolean here = s.choice.shown.getAsBoolean(), on = here && s.choice == open;
            CharSequence why = s.choice.cannot.get();
            s.view.setVisibility(here ? VISIBLE : GONE);
            CharSequence value = s.choice.value.get();
            s.value.setText(value);
            if (s.box != null) s.value.setVisibility(android.text.TextUtils.isEmpty(value) ? GONE : VISIBLE);
            s.view.setAlpha(why == null ? 1f : 0.45f);
            boolean lit = on && s.tile;
            s.view.setBackground(ripple(lit ? Studio.ARMED : Studio.RAISED, s.tile ? CORNER_DP : 99f));
            s.title.setTextColor(lit ? Studio.ON_GO : s.tile ? Studio.INK_DIM : Studio.INK);
            s.value.setTextColor(lit ? Studio.ON_GO : s.tile ? Studio.INK : on ? Studio.ARMED : Studio.INK_DIM);
            s.view.setSelected(on);
            if (s.box != null) {
                boolean none = s.choice.noBox.getAsBoolean();
                s.box.setChecked(s.choice.ticked.getAsBoolean());
                s.box.setVisibility(none ? GONE : VISIBLE);
                s.view.setClickable(!none);
            }
            SheetKit.label(s.view, s.choice.title + ": " + value + (why == null ? "" : ". " + why));
            if (on) {
                used.add(s.body);
                if (s.body.box.findFocus() instanceof android.widget.EditText) continue;    // somebody is typing in there
                s.body.box.removeAllViews();
                if (why != null) s.body.say(why);
                else s.choice.fill.accept(s.body);
            }
        }
        for (Shown s : all) s.body.box.setVisibility(used.contains(s.body) ? VISIBLE : GONE);
    }

    private android.graphics.drawable.Drawable ripple(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable(), mask = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        mask.setColor(Studio.INK);
        mask.setCornerRadius(dp(radiusDp));
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Studio.PRESSED), g, mask);
    }

    /** The card under a tile or row. */
    public final class Body {
        final LinearLayout box;

        Body(LinearLayout box) {
            this.box = box;
        }

        @NonNull public Context context() {
            return box.getContext();
        }

        /** The choices as pills, the chosen one solid cyan; {@code at} -1 for none. */
        public void chips(@NonNull List<? extends CharSequence> words, int at, @NonNull IntConsumer pick) {
            pills(words, i -> i == at, pick);
        }

        /** The choices as pills of which any number may be on. */
        public void several(@NonNull List<? extends CharSequence> words, @NonNull boolean[] on, @NonNull IntConsumer pick) {
            pills(words, i -> on[i], pick);
        }

        private void pills(List<? extends CharSequence> words, IntPredicate chosen, IntConsumer pick) {
            Context c = context();
            ChipGroup g = new ChipGroup(c);
            g.setChipSpacing(dp(6));
            for (int i = 0; i < words.size(); i++) {
                int n = i;
                boolean on = chosen.test(i);
                TextView t = text(c, words.get(i), 13f, on ? Studio.ON_GO : Studio.INK_DIM);
                Type.body(t, on ? Type.BOLD : Type.MEDIUM);
                t.setGravity(Gravity.CENTER);
                t.setMinHeight(dp(34));
                t.setMinWidth(dp(48));
                t.setPadding(dp(14), dp(7), dp(14), dp(7));
                t.setBackground(SheetKit.pillBackground(c, on ? Studio.ARMED : Studio.RAISED));
                t.setSelected(on);
                t.setClickable(true);
                t.setFocusable(true);
                SheetKit.label(t, words.get(i));
                SheetKit.press(t);
                t.setOnClickListener(v -> {
                    pick.accept(n);
                    refresh();
                });
                g.addView(t, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            put(g);
        }

        /** The usual numbers, the one in use when it is another, and "Other" to type one. */
        public void numbers(int[] usual, int now, @NonNull IntFunction<String> say, @NonNull IntConsumer pick, @NonNull Runnable other) {
            List<Integer> values = new ArrayList<>();
            for (int v : usual) values.add(v);
            if (!values.contains(now)) values.add(now);
            List<String> words = new ArrayList<>();
            for (int v : values) words.add(say.apply(v));
            words.add(getContext().getString(R.string.camera_page_other));
            chips(words, values.indexOf(now), i -> {
                if (i < values.size()) pick.accept(values.get(i));
                else other.run();
            });
        }

        /** A plain sentence about the choice. */
        public void say(@NonNull CharSequence words) {
            TextView t = text(context(), words, 12.5f, Studio.INK_DIM);
            Type.body(t, Type.REGULAR);
            t.setLineSpacing(0, 1.15f);
            put(t);
        }

        /** {@code move} at every step under the finger, 0..steps. */
        public void slider(int steps, int at, @NonNull CharSequence what, @NonNull IntConsumer move) {
            SeekBar s = new SeekBar(context());
            s.setMax(steps);
            s.setProgress(at);
            s.setProgressTintList(ColorStateList.valueOf(Studio.ARMED));
            s.setThumbTintList(ColorStateList.valueOf(Studio.ARMED));
            s.setProgressBackgroundTintList(ColorStateList.valueOf(Studio.INK_FAINT));
            SheetKit.label(s, what);
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar b, int p, boolean finger) {
                    if (!finger) return;
                    move.accept(p);
                    for (Shown x : all) if (x.choice == open) x.value.setText(x.choice.value.get());
                }

                @Override public void onStartTrackingTouch(SeekBar b) {
                    held = true;
                    b.getParent().requestDisallowInterceptTouchEvent(true);
                }

                @Override public void onStopTrackingTouch(SeekBar b) {
                    held = false;
                    refresh();
                }
            });
            put(s);
        }

        public void put(@NonNull View v) {
            LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (box.getChildCount() > 0) lp.topMargin = dp(10);
            box.addView(v, lp);
        }
    }
}
