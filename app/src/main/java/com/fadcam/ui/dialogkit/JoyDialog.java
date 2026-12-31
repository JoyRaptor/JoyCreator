package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.fadcam.R;

/**
 * A pop-up drawn by the kit (UI-DIALOGS). It is still an {@link AlertDialog}, so every caller that keeps the
 * dialog, calls {@code getButton(BUTTON_POSITIVE)}, sets a show listener or dismisses it behaves as before; only
 * its look is the kit's: card, slanted buttons and Joybot in his seat for the kind.
 */
public final class JoyDialog extends AlertDialog {

    private final DialogSpec spec;
    private final DialogKind kind;
    @Nullable private Button positive, negative, neutral;
    @Nullable private TextView titleView, messageView;
    @Nullable private DialogStage stage;
    @Nullable private KitList list;

    JoyDialog(@NonNull Context c, int theme, @NonNull DialogSpec spec) {
        super(c, theme);
        this.spec = spec;
        this.kind = resolveKind(spec);
        setCancelable(spec.cancelable);
        setCanceledOnTouchOutside(spec.cancelable);
    }

    @NonNull public DialogKind kind() { return kind; }

    @NonNull
    static DialogKind resolveKind(@NonNull DialogSpec s) {
        if (s.kind != null) return s.kind;
        if (s.items != null) return s.choice == KitList.NONE ? DialogKind.MENU : DialogKind.SETTING_LIST;
        boolean typing = s.view instanceof EditText || (s.view instanceof ViewGroup && hasEditText((ViewGroup) s.view));
        return DialogKind.guess(s.danger, s.positive != null, s.negative != null, s.neutral != null, typing);
    }

    private static boolean hasEditText(@NonNull ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c instanceof EditText) return true;
            if (c instanceof ViewGroup && hasEditText((ViewGroup) c)) return true;
        }
        return false;
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);           // AlertController installs its own layout; ours replaces it below
        Context c = getContext();
        float d = c.getResources().getDisplayMetrics().density;
        boolean blur = blurAvailable(c);

        JoyDialogCard card = new JoyDialogCard(c);
        card.roomForOnePicture();
        LinearLayout col = card.content();
        boolean hasNo = spec.negative != null || spec.neutral != null;
        boolean showX = (kind.xWhenAlone && !hasNo || spec.closeX && spec.negative == null) && spec.cancelable;   // (closeX: a sheet that closes by its X whatever its kind, with a neutral button beside the go one)
        col.addView(header(c, d, showX));

        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        if (spec.message != null) {
            messageView = new TextView(c);
            messageView.setText(spec.message);
            messageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            messageView.setLineSpacing(0f, 1.45f / 1.2f);
            messageView.setTextColor(ContextCompat.getColor(c, R.color.s_ink_dim));
            messageView.setTypeface(KitButtons.body(c, 400));
            if (spec.message instanceof Spanned && ((Spanned) spec.message).getSpans(0, spec.message.length(), ClickableSpan.class).length > 0) {
                messageView.setMovementMethod(LinkMovementMethod.getInstance());
            }
            body.addView(messageView);
        }
        View custom = spec.view;
        if (custom == null && spec.viewRes != 0) custom = LayoutInflater.from(c).inflate(spec.viewRes, body, false);
        if (custom != null) {
            if (custom.getParent() instanceof ViewGroup) ((ViewGroup) custom.getParent()).removeView(custom);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (spec.message != null) lp.topMargin = Math.round(8 * d);
            body.addView(custom, lp);
        }
        SlantRow row = buttons(c);
        boolean corner = kind.hasJoybot() && kind.seat == DialogKind.Seat.CORNER;
        float botDp = kind == DialogKind.MENU ? DialogGeometry.JOYBOT_MENU : DialogGeometry.JOYBOT;
        if (spec.items != null) {
            // Rows: the words above them scroll with them only if there are words; his clearance is the rows'
            // own move-in (KitList), so nothing lifts.
            list = rows(c);
            if (body.getChildCount() > 0) {
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bl.bottomMargin = Math.round(DialogGeometry.BODY_GAP * d);
                col.addView(body, bl);
            }
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ll.bottomMargin = row.getChildCount() > 0 ? Math.round(DialogGeometry.BODY_GAP * d) : 0;
            col.addView(list, ll);
            if (corner) list.besideJoybot(card, botDp);
        } else if (body.getChildCount() > 0) {
            ScrollView scroll = new ScrollView(c);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(body);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            float rowTop = DialogGeometry.CARD_PAD + (row.getChildCount() > 0 ? DialogGeometry.BUTTON_H : 0f);
            float lift = corner ? DialogGeometry.cornerWordsLift(botDp, rowTop) : 0f;
            // Under the words: the usual gap before the buttons, and with Joybot in the corner always the gap plus
            // whatever lift keeps his head below the last line (even with no buttons; DialogKitGeometryTest §2).
            boolean gap = row.getChildCount() > 0 || corner;
            lp.bottomMargin = gap ? Math.round((DialogGeometry.BODY_GAP + lift) * d) : 0;
            col.addView(scroll, lp);
        }
        if (row.getChildCount() > 0) {
            if (corner) row.setStartInset(Math.round(DialogGeometry.cornerRowInset(botDp) * d));
            row.setCentred(kind.seat == DialogKind.Seat.UNDER && kind.hasJoybot());
            col.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        DialogJoybot bot = null;
        if (kind.hasJoybot()) {
            bot = new DialogJoybot(c);
            bot.play(kind.act);
        }
        stage = new DialogStage(c, card, bot, kind.seat, botDp);
        if (spec.cancelable) stage.setOutside(this::cancel);
        setContentView(stage);

        Window w = getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.getDecorView().setPadding(0, 0, 0, 0);
            w.setGravity(Gravity.FILL);
            WindowCompat.setDecorFitsSystemWindows(w, false);
            com.fadcam.ui.window.DarkBars.clear(w);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(blur ? 0.55f : 0.74f);
            if (blur && Build.VERSION.SDK_INT >= 31) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.setBlurBehindRadius(Math.round(5 * d));
                w.setAttributes(lp);
            }
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            // AlertDialog never sees our text box (the card replaces its layout), so it marks the window "no keyboard":
            // the cursor sat in the box and nothing came up (Note 9, 12-07). A pop-up with no view of its own keeps
            // the mark, as a stock one does.
            if (custom != null || spec.titleView != null) w.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            w.setWindowAnimations(0);
        }
        if (blur) GlassStill.capture(activity(c), card, this::isShowing);
    }

    /**
     * A view handed to the dialog after {@code create()} (the AlertDialog way: PinPickerDialog's "Follow what?") goes
     * into the kit's card too. The card is built from the spec in {@link #onCreate}, so a view set only on the
     * AlertDialog was dropped and the picker opened as an empty card (emulator, STU-1d, 12-11).
     */
    @Override
    public void setView(View view) {
        spec.view = view;
        spec.viewRes = 0;
        super.setView(view);
    }

    @Override
    protected void onStart() {
        super.onStart();
        com.fadcam.ui.faditor.util.HoverLabels.watch(this);   // a plain dialog is its own window: label its buttons
        if (stage == null) return;
        JoyDialogCard card = stage.card();
        // The card pops: from 82% with a little overshoot.
        card.setAlpha(0f);
        card.setScaleX(.82f);
        card.setScaleY(.82f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420L)
                .setInterpolator(new PathInterpolator(.3f, 1.5f, .5f, 1f))
                .withEndAction(card::keepAsOnePicture).start();
        DialogJoybot bot = stage.joybot();
        if (bot != null) {
            stage.post(() -> bot.arrive(kind.arrival, joybotButton(), stage.seatOnScreen(), stage.coming()));
        }
    }

    /**
     * The keyboard leaves with its pop-up. Android keeps it up when the screen underneath has a text box of its own
     * (TextLab's words box: Cancel on "Rename this look" left the keyboard over half the room; Note 9, 12-08).
     */
    @Override
    public void dismiss() {
        View typing = isShowing() ? getCurrentFocus() : null;
        if (typing != null && typing.onCheckIsTextEditor()) {
            InputMethodManager keys = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keys != null) keys.hideSoftInputFromWindow(typing.getWindowToken(), 0);
        }
        super.dismiss();
    }

    /** His button on screen, if the room has one tagged {@code joybot_button}; the flight starts there. */
    @Nullable
    private Rect joybotButton() {
        Activity a = activity(getContext());
        if (a == null || a.getWindow() == null) return null;
        View b = a.getWindow().getDecorView().findViewWithTag("joybot_button");
        if (b == null || !b.isShown()) return null;
        Rect r = new Rect();
        return b.getGlobalVisibleRect(r) ? r : null;
    }

    @NonNull
    private View header(@NonNull Context c, float d, boolean showX) {
        LinearLayout hd = new LinearLayout(c);
        hd.setOrientation(LinearLayout.HORIZONTAL);
        hd.setGravity(Gravity.TOP);
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        if (spec.eyebrow != null) {
            TextView eb = new TextView(c);
            eb.setText(spec.eyebrow.toString().toUpperCase(java.util.Locale.getDefault()));
            eb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
            eb.setLetterSpacing(.15f);
            eb.setTypeface(KitButtons.display(c, 700));
            eb.setTextColor(ContextCompat.getColor(c, R.color.s_ink_faint));
            eb.setPadding(0, Math.round(2 * d), 0, Math.round(3 * d));
            t.addView(eb);
        }
        titleView = new TextView(c);
        titleView.setText(spec.title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        titleView.setTypeface(KitButtons.display(c, 800));
        titleView.setTextColor(titleColour(c));
        titleView.setVisibility(spec.title == null || spec.titleView != null ? View.GONE : View.VISIBLE);
        t.addView(titleView);
        if (spec.titleView != null) {
            spec.titleView.setPadding(0, 0, 0, 0);   // the card has its own margins
            t.addView(spec.titleView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        hd.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (showX) {
            ImageButton x = new ImageButton(c);
            x.setImageResource(R.drawable.dialogkit_x);
            x.setColorFilter(ContextCompat.getColor(c, R.color.s_ink_dim));
            x.setBackground(null);
            int pad = Math.round((DialogGeometry.X_TAP - DialogGeometry.X_SEE) / 2f * d);
            x.setPadding(pad, pad, pad, pad);
            x.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            x.setContentDescription(c.getString(android.R.string.cancel));
            TooltipCompat.setTooltipText(x, c.getString(R.string.dialogkit_close));
            x.setOnClickListener(v -> cancel());
            int s = Math.round(DialogGeometry.X_TAP * d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
            lp.setMargins(0, Math.round(-6 * d), Math.round(-6 * d), 0);
            hd.addView(x, lp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(6 * d);                 // clear of the title tab
        lp.bottomMargin = Math.round(8 * d);
        hd.setLayoutParams(lp);
        if (spec.title == null && spec.titleView == null && spec.eyebrow == null && !showX) hd.setVisibility(View.GONE);
        return hd;
    }

    private int titleColour(@NonNull Context c) {
        switch (kind.tone) {
            case DANGER:  return ContextCompat.getColor(c, R.color.s_danger);
            case CAREFUL: return ContextCompat.getColor(c, R.color.s_careful);
            default:      return ContextCompat.getColor(c, R.color.s_ink);
        }
    }

    @NonNull
    private SlantRow buttons(@NonNull Context c) {
        SlantRow row = new SlantRow(c);
        DialogKind.Tone tone = kind.tone;
        if (spec.neutral != null) {
            DialogKind.Tone nt = spec.dangerNeutral ? DialogKind.Tone.DANGER : tone;
            neutral = KitButtons.make(c, spec.neutral, nt, KitButtons.Look.NOT_CHOSEN, spec.neutral);
            if (spec.dangerNeutral) neutral.setTextColor(ContextCompat.getColor(c, R.color.s_danger));
            wire(neutral, spec.onNeutral, BUTTON_NEUTRAL);
            row.addView(neutral);
        }
        if (spec.negative != null) {
            negative = KitButtons.make(c, spec.negative, tone, KitButtons.Look.NOT_CHOSEN, spec.negative);
            negative.setId(android.R.id.button2);       // the names a stock pop-up gives them
            wire(negative, spec.onNegative, BUTTON_NEGATIVE);
            row.addView(negative);
        }
        if (spec.positive != null) {
            positive = KitButtons.make(c, spec.positive, tone, KitButtons.Look.CHOSEN, spec.positive);
            positive.setId(android.R.id.button1);
            wire(positive, spec.onPositive, BUTTON_POSITIVE);
            row.addView(positive);
        }
        return row;
    }

    private void wire(@NonNull Button b, @Nullable DialogInterface.OnClickListener l, int which) {
        b.setOnClickListener(v -> {
            if (l != null) l.onClick(this, which);
            dismiss();
        });
    }

    /** The kit's rows, wired as AlertDialog wires its own: a menu tap picks and closes; a choice tap only picks. */
    @NonNull
    private KitList rows(@NonNull Context c) {
        CharSequence[] items = spec.items == null ? new CharSequence[0] : spec.items;
        KitList l = new KitList(c, items, spec.choice, spec.ticks);
        l.pictures = spec.pictures;
        if (spec.choice == KitList.SINGLE && spec.checked >= 0 && spec.checked < items.length) l.setItemChecked(spec.checked, true);
        if (spec.choice == KitList.MULTI && spec.checkedItems != null) {
            for (int i = 0; i < Math.min(items.length, spec.checkedItems.length); i++) l.setItemChecked(i, spec.checkedItems[i]);
        }
        l.setOnItemClickListener((parent, v, pos, id) -> {
            if (spec.choice == KitList.MULTI) {
                boolean on = l.isItemChecked(pos);
                if (spec.checkedItems != null && pos < spec.checkedItems.length) spec.checkedItems[pos] = on;
                l.refresh();
                if (spec.onMulti != null) spec.onMulti.onClick(this, pos, on);
                return;
            }
            l.refresh();
            if (spec.onItem != null) spec.onItem.onClick(this, pos);
            if (spec.choice == KitList.NONE) dismiss();
        });
        return l;
    }

    /** The rows, as AlertDialog's own list: callers read checked rows from it. Null when there are none. */
    @Override
    public android.widget.ListView getListView() { return list != null ? list : super.getListView(); }

    @Override
    public Button getButton(int which) {
        switch (which) {
            case BUTTON_POSITIVE: return positive;
            case BUTTON_NEGATIVE: return negative;
            case BUTTON_NEUTRAL:  return neutral;
            default:              return super.getButton(which);
        }
    }

    @Override
    public void setTitle(@Nullable CharSequence t) {
        super.setTitle(t);
        spec.title = t;
        if (titleView != null) { titleView.setText(t); titleView.setVisibility(t == null ? View.GONE : View.VISIBLE); }
    }

    @Override
    public void setMessage(@Nullable CharSequence m) {
        super.setMessage(m);
        spec.message = m;
        if (messageView != null) messageView.setText(m);
    }

    // ── glass ──────────────────────────────────────────────────────────────

    /** Real blur only where the phone gives it (Android 12+, and not switched off for battery or by the user). */
    static boolean blurAvailable(@NonNull Context c) {
        if (Build.VERSION.SDK_INT < 31) return false;
        WindowManager wm = c.getSystemService(WindowManager.class);
        return wm != null && wm.isCrossWindowBlurEnabled();
    }

    @Nullable
    static Activity activity(@Nullable Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** The stage, for the bench and tests. */
    @Nullable public DialogStage stage() { return stage; }
}
