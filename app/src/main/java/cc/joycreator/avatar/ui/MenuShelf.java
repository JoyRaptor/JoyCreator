package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterDoc;

import com.fadcam.ui.faditor.Studio;

import java.util.function.Supplier;

/**
 * The Menu's picture cards (audit item 4), the pilot's {@code .sc} shelf: 96 x 124 dp, 14 dp round, the raised grey, the character
 * standing small above its name (12.5 sp bold) and a mono caption (9 sp, upper case, faint; cyan on the one that is open, which
 * also wears a 2 dp cyan ring). The "Create new" cards wear Joybot's violet gradient with a big plus. Pictures are drawn off the
 * main thread and kept for the session.
 */
final class MenuShelf {
    private MenuShelf() {}

    public static final int CARD_W_DP = RoomLook.CARD_W_DP, CARD_H_DP = RoomLook.CARD_H_DP, CARD_RADIUS_DP = RoomLook.CARD_RADIUS_DP;

    private static final android.util.LruCache<String, Bitmap> PICS = new android.util.LruCache<>(48);
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    private static int px(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** A character's card: {@code load} reads it (off the main thread) to draw its picture; {@code key} names the picture in the cache. */
    static View character(Context c, String name, String caption, boolean open, String hover, String key, Supplier<CharacterDoc> load, View.OnClickListener tap) {
        return character(c, name, caption, open, hover, key, load, false, tap);
    }

    /**
     * {@code offFolder}: {@code load} never reads the folder (a built-in character, a look worn on a copy), so the picture is drawn on
     * {@link CardPictures}' own thread and never waits behind the room's file work (AVA-u: Topps's card was empty after the room opened).
     */
    static View character(Context c, String name, String caption, boolean open, String hover, String key, Supplier<CharacterDoc> load, boolean offFolder,
            View.OnClickListener tap) {
        return character(c, name, caption, open, hover, key, load, offFolder, null, tap);
    }

    /** {@code buttonsOn}: buttons whose colour sets the picture shows (AVA-j2, a look's card); null for the plain colours. */
    static View character(Context c, String name, String caption, boolean open, String hover, String key, Supplier<CharacterDoc> load, boolean offFolder,
            java.util.Collection<String> buttonsOn, View.OnClickListener tap) {
        FrameLayout card = shell(c, open ? Studio.ARMED : 0);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        col.setPadding(px(c, 6), px(c, 6), px(c, 6), px(c, 8));
        ImageView pic = new ImageView(c);
        pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        col.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView n = RoomType.heading(new TextView(c));
        n.setText(name);
        n.setTextSize(12.5f);
        n.setTextColor(Studio.INK);
        n.setSingleLine(true);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.WordFit.bigWhenItFits(n, 11f);
        n.setGravity(Gravity.CENTER);
        col.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (caption != null) {
            TextView s = new TextView(c);
            s.setText(caption.toUpperCase(java.util.Locale.ROOT));
            s.setTextSize(9);
            s.setLetterSpacing(0.06f);
            s.setTypeface(android.graphics.Typeface.MONOSPACE);
            s.setTextColor(open ? Studio.ARMED : Studio.INK_FAINT);
            s.setGravity(Gravity.CENTER);
            s.setSingleLine(true);
            com.fadcam.ui.WordFit.bigWhenItFits(s, 8f);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.topMargin = px(c, 2);
            col.addView(s, sl);
        }
        card.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        finish(card, hover, tap);
        Bitmap have = key == null ? null : PICS.get(key);
        if (have != null) pic.setImageBitmap(have);
        else if (key != null && load != null) CardPictures.RUN.execute(() -> {
            final Bitmap kept = CardPictureFiles.read(c, key);             // drawn on an earlier visit: shown at once, the folder not read
            if (kept != null) {
                PICS.put(key, kept);
                MAIN.post(() -> pic.setImageBitmap(kept));
                return;
            }
            (offFolder ? CardPictures.RUN : CardPictures.FOLDER).execute(() -> {
            Bitmap b = null;
            try {
                CharacterDoc d = load.get();
                if (d != null && d.root != null) {
                    Thumbs t = new Thumbs();
                    t.use(d);
                    if (buttonsOn != null) t.tones(cc.joycreator.avatar.file.Tone.stopsOn(d.json, buttonsOn));
                    b = t.ofDrawing(d.root, px(c, 84));
                }
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("AvatarRoom", "no picture for the menu card " + name, e);
            }
            if (b == null) return;
            PICS.put(key, b);
            final Bitmap fb = b;
            MAIN.post(() -> pic.setImageBitmap(fb));
            CardPictureFiles.write(c, key, b);
            });
        });
        return card;
    }

    /** A "Create new ..." card: Joybot's violet gradient, a big plus, the words in white (the pilot's {@code .sc.new}). */
    static View create(Context c, String words, String hover, int wDp, int hDp, View.OnClickListener tap) {
        FrameLayout card = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Studio.ROOM_AVATAR, Studio.ORB_DEEP});
        g.setCornerRadius(px(c, CARD_RADIUS_DP));
        card.setBackground(g);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(px(c, 6), px(c, 6), px(c, 6), px(c, 8));
        TextView plus = new TextView(c);
        plus.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        plus.setText("add");
        plus.setTextSize(34);
        plus.setTextColor(0xFFFFFFFF);
        plus.setIncludeFontPadding(false);
        plus.setGravity(Gravity.CENTER);
        col.addView(plus);
        TextView n = RoomType.heading(new TextView(c));
        n.setText(words);
        n.setTextSize(12.5f);
        com.fadcam.ui.WordFit.capAt(n, 1.2f);   // the card keeps its size
        n.setTextColor(0xFFFFFFFF);
        n.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = px(c, 8);
        col.addView(n, nl);
        card.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        finish(card, hover, tap);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(c, wDp), px(c, hDp));
        lp.rightMargin = px(c, 8);
        card.setLayoutParams(lp);
        return card;
    }

    private static FrameLayout shell(Context c, int ring) {
        FrameLayout card = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(c, CARD_RADIUS_DP));
        g.setColor(Studio.RAISED);
        if (ring != 0) g.setStroke(px(c, 2), ring);                     // (.sc.on: the open one, ringed in cyan)
        card.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(c, CARD_W_DP), px(c, CARD_H_DP));
        lp.rightMargin = px(c, 8);
        card.setLayoutParams(lp);
        return card;
    }

    private static void finish(View card, String hover, View.OnClickListener tap) {
        card.setOnClickListener(tap);
        TooltipCompat.setTooltipText(card, hover);
        card.setContentDescription(hover);
        com.fadcam.ui.faditor.SheetKit.press(card);
    }
}
