package cc.joycreator.avatar.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RotateDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.List;
import java.util.regex.Pattern;

/**
 * A card's section titles fold, as the pilot's (al-cards.js cards.fold, AVA-q3 12-11): a long section folds away by its title and
 * stays as it was left; a short one is simply there (no chevron). The seldom-used sections (what a part follows, shapes, carried
 * by, masks...: the pilot's RARE) start folded. Unlike the pilot they are not gathered under one "More" title at the end: the
 * card keeps its order (a wide card's two columns and the shortcuts read it). A tap on a shortcut opens a folded section first.
 */
public final class CardFolds {
    private CardFolds() {}

    /** The pilot's seldom-used sections (al-cards.js RARE), by their title. */
    static final Pattern RARE = Pattern.compile("^(Follows|Shapes|Size and turn|Carried by|Stream|Round shape|Masks|How it arrives|Its own turn drawings|In its hand|Swinging on the body|The part itself)",
            Pattern.CASE_INSENSITIVE);
    /** A section shorter than this (the pilot's 150 px) has no fold. */
    static final int SHORT_DP = 150;
    static final String PREFS = "avatar_room";

    /** Pure: does a section start folded (nothing kept for it yet)? */
    public static boolean startsShut(String title) {
        return title != null && RARE.matcher(title.trim()).find();
    }

    /** Pure: the key a section's fold is kept under: the card and the title's first part (the pilot's {@code card|name}). */
    public static String key(String card, String title) {
        String t = title == null ? "" : title.trim();
        for (char ch : new char[]{',', ':'}) {
            int cut = t.indexOf(ch);
            if (cut >= 0) t = t.substring(0, cut);
        }
        return "fold2:" + card + "|" + t.toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Folds the sections of a card just built. {@code card} names the card (the part's role and the stage). A section kept shut,
     * or one of the seldom-used ones never touched, is shut at once (no flash open); which of the others are long is read after
     * the first layout pass (a one-shot layout listener: a post can run before it, when every height is 0).
     */
    public static void apply(Context c, String card, List<TextView> sections, float dp) {
        if (sections.isEmpty()) return;
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        List<TextView> measure = new java.util.ArrayList<>();
        for (TextView lab : sections) {
            String title = String.valueOf(lab.getText());
            List<View> body = body(lab);
            if (body.isEmpty()) continue;
            String k = key(card, title);
            boolean open = prefs.contains(k) ? prefs.getBoolean(k, true) : !startsShut(title);
            if (!open || startsShut(title)) foldable(c, lab, body, k, open, prefs, dp);   // shut now, measured or not; a seldom-used one always folds (the pilot's More)
            else measure.add(lab);
        }
        if (measure.isEmpty()) return;
        View root = measure.get(0).getRootView();
        root.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                for (TextView lab : measure) {
                    if (lab.getParent() == null || lab.getTag(R.id.avatar_fold_body) != null) continue;   // (a card built again since)
                    List<View> body = body(lab);
                    int h = 0;
                    for (View v : body) h += v.getHeight();
                    if (h >= SHORT_DP * dp) foldable(c, lab, body, key(card, String.valueOf(lab.getText())), true, prefs, dp);
                }
            }
        });
    }

    private static void foldable(Context c, TextView lab, List<View> body, String k, boolean open, SharedPreferences prefs, float dp) {
        lab.setTag(R.id.avatar_fold_body, body);
        lab.setClickable(true);
        lab.setFocusable(true);
        lab.setMinHeight(Math.round(26 * dp));                                // (the pilot's .lab.fold: 26 px)
        lab.setGravity(android.view.Gravity.CENTER_VERTICAL);
        lab.setCompoundDrawablePadding(Math.round(4 * dp));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(lab, c.getString(R.string.avatar_hover_fold, String.valueOf(lab.getText())));
        show(lab, open, dp);
        lab.setOnClickListener(v -> {
            boolean now = !isOpen(lab);
            show(lab, now, dp);
            prefs.edit().putBoolean(k, now).apply();
        });
    }

    /** Opens a folded section (a shortcut's tap). */
    public static void open(View lab) {
        if (lab instanceof TextView && lab.getTag(R.id.avatar_fold_body) != null && !isOpen((TextView) lab))
            lab.performClick();
    }

    public static boolean isOpen(TextView lab) {
        return !Boolean.FALSE.equals(lab.getTag(R.id.avatar_fold_open));
    }

    @SuppressWarnings("unchecked")
    private static void show(TextView lab, boolean open, float dp) {
        lab.setTag(R.id.avatar_fold_open, open);
        Object b = lab.getTag(R.id.avatar_fold_body);
        if (b instanceof List) for (View v : (List<View>) b) v.setVisibility(open ? View.VISIBLE : View.GONE);
        Drawable d = androidx.core.content.ContextCompat.getDrawable(lab.getContext(), R.drawable.ic_expand_more);
        if (d == null) return;
        d = d.mutate();
        d.setTint(open ? Studio.INK_DIM : Studio.INK_FAINT);
        int s = Math.round(14 * dp);
        Drawable shown = d;
        if (!open) {                                                          // folded: the chevron points right, as the pilot's .shut
            RotateDrawable r = new RotateDrawable();
            r.setDrawable(d);
            r.setFromDegrees(-90);
            r.setToDegrees(-90);
            r.setLevel(10000);
            shown = r;
        }
        shown.setBounds(0, 0, s, s);
        lab.setCompoundDrawablesRelative(shown, null, null, null);
        lab.setTextColor(open ? Studio.INK_DIM : Studio.INK_FAINT);            // (the pilot's title: dim open, fainter shut)
        androidx.core.view.ViewCompat.setStateDescription(lab, lab.getContext().getString(open ? R.string.avatar_fold_open : R.string.avatar_fold_shut));
    }

    /** What a title holds: the views after it in its own group, up to the next title. */
    private static List<View> body(TextView lab) {
        List<View> out = new java.util.ArrayList<>();
        if (!(lab.getParent() instanceof ViewGroup)) return out;
        ViewGroup g = (ViewGroup) lab.getParent();
        for (int i = g.indexOfChild(lab) + 1; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (CardColumns.starts(v) || CardColumns.full(v)) break;
            if (v.getVisibility() == View.GONE) continue;                     // (hidden on its own: left alone)
            out.add(v);
        }
        return out;
    }
}
