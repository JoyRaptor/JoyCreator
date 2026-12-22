package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.scene.Scene;
import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * The scene's picture pickers (parity checklist items 37, 38, 39), the pilot's {@code .shelf} sheets in {@code al-scene-ui.js}:
 * "A new scene" is a row of picture cards, one per set (Plain, then the sets that come with the room); "Add a character" is a row
 * of the characters' picture cards, each character once (a copy in the folder stands in for the built-in one of its name, as the
 * Menu does); "Scenes" is the empty scene, yours with their pictures, and a new one. Set pictures are painted off the main thread
 * and kept for the session.
 */
final class ScenePickers {
    private ScenePickers() {
    }

    /** Set cards: the pilot's {@code .shelf.scn .sc}, 84 high; the in-strip set row is 70 x 58 ({@code .setrow button}). */
    static final int SET_W_DP = 96, SET_H_DP = 84, ROW_W_DP = 70, ROW_H_DP = 58;

    private static final android.util.LruCache<String, Bitmap> SET_PICS = new android.util.LruCache<>(8);
    /** The scene's small pictures (sets, cast cards) are painted here, never behind the folder thread's file writes. */
    static final java.util.concurrent.ExecutorService PAINT =java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    private static int px(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** One set's picture, 192 x 108 (the pilot's {@code scene.setPic}), handed to {@code to} on the main thread. */
    static void setPic(String key, java.util.function.Consumer<Bitmap> to) {
        Bitmap have = SET_PICS.get(key);
        if (have != null) {
            to.accept(have);
            return;
        }
        PAINT.execute(() -> {
            Bitmap small = null;
            try {
                Bitmap big = SetPaint.paint(key);
                small = Bitmap.createScaledBitmap(big, 192, 108, true);
                if (small != big) big.recycle();
                SET_PICS.put(key, small);
            } catch (RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("AvatarRoom", "no picture for the set " + key, e);
            }
            final Bitmap fb = small;
            if (fb != null) MAIN.post(() -> to.accept(fb));
        });
    }

    /** The plain dark stage as a card's ground (the pilot's radial dark: no set behind). */
    static GradientDrawable plainGround(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[]{Studio.RAISED, Studio.SURFACE, Studio.GROUND});
        g.setGradientRadius(px(c, 60));
        g.setGradientCenter(0.5f, 0.38f);
        g.setCornerRadius(px(c, radiusDp));
        return g;
    }

    /**
     * A picture card of a sheet: the picture on top (cropped to fill), its name under it (12.5 sp bold), the raised grey, 14 dp round,
     * a 2 dp cyan ring on the one in use. {@code pic} null with {@code plain}: the plain dark stage; null otherwise: the picture
     * comes later through the returned card's {@link ImageView} (tag "pic").
     */
    static View card(Context c, Bitmap pic, boolean plain, String name, String caption, boolean on, String hover, int wDp, int hDp, View.OnClickListener tap) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(c, 6), px(c, 6), px(c, 6), px(c, 7));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(c, RoomLook.CARD_RADIUS_DP));
        g.setColor(Studio.RAISED);
        if (on) g.setStroke(px(c, 2), Studio.ARMED);
        card.setBackground(g);
        ImageView iv = new ImageView(c);
        iv.setTag("pic");
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setClipToOutline(true);
        if (plain) iv.setBackground(plainGround(c, 8));
        else {
            GradientDrawable w = new GradientDrawable();
            w.setCornerRadius(px(c, 8));
            w.setColor(Studio.GROUND);
            iv.setBackground(w);
        }
        if (pic != null) iv.setImageBitmap(pic);
        card.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView n = RoomType.heading(new TextView(c));
        n.setText(name);
        n.setTextSize(12.5f);
        n.setTextColor(Studio.INK);
        n.setSingleLine(true);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        n.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = px(c, 5);
        card.addView(n, nl);
        if (caption != null) {
            TextView s = new TextView(c);
            s.setText(caption.toUpperCase(Locale.ROOT));
            s.setTextSize(9);
            s.setLetterSpacing(0.06f);
            s.setTypeface(android.graphics.Typeface.MONOSPACE);
            s.setTextColor(on ? Studio.ARMED : Studio.INK_FAINT);
            s.setGravity(Gravity.CENTER);
            s.setSingleLine(true);
            card.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        card.setOnClickListener(tap);
        TooltipCompat.setTooltipText(card, hover);
        card.setContentDescription(hover);
        com.fadcam.ui.faditor.SheetKit.press(card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(c, wDp), px(c, hDp));
        lp.rightMargin = px(c, 8);
        card.setLayoutParams(lp);
        return card;
    }

    /** A sheet's body: the row of cards (scrolls sideways, fading at its edges) and the pilot's note under it. */
    private static View body(Context c, LinearLayout row, String note) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(c, 20), px(c, 4), 0, 0);                         // (AVA-q: the row runs to the sheet's edge, so the next card peeks, as the pilot's)
        HorizontalScrollView h = RoomChip.fadeEdges(new HorizontalScrollView(c));
        h.setHorizontalScrollBarEnabled(false);
        row.setPadding(0, px(c, 2), 0, px(c, 4));
        h.addView(row);
        box.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView t = new TextView(c);
        t.setText(note);
        t.setTextSize(13);
        t.setTextColor(Studio.INK_DIM);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(px(c, 2), px(c, 12), px(c, 20), px(c, 4));
        box.addView(t);
        return box;
    }

    /** The set keys in the pilot's order for its pickers: Plain (no set) first, then the room's sets. */
    static List<String[]> sets(Context c) {
        List<String[]> l = new ArrayList<>();
        l.add(new String[]{"plain", c.getString(R.string.avatar_sc_set_none)});
        for (int i = 0; i < Scene.SET_KEYS.length; i++) l.add(new String[]{Scene.SET_KEYS[i], Scene.SET_NAMES[i]});
        return l;
    }

    /** "A new scene": one picture card per set; {@code pick} gets the set's key ("plain" for none). */
    static void newScene(Context c, boolean bringsCharacter, java.util.function.Consumer<String> pick) {
        final LinearLayout row = new LinearLayout(c);
        final android.app.Dialog[] shown = new android.app.Dialog[1];
        for (String[] s : sets(c)) {
            final String key = s[0];
            boolean plain = "plain".equals(key);
            View card = card(c, null, plain, s[1], null, false, plain ? c.getString(R.string.avatar_sc_new_plain_hover) : c.getString(R.string.avatar_sc_new_set_hover, s[1]),
                    SET_W_DP, SET_H_DP, v -> {
                        if (shown[0] != null) shown[0].dismiss();
                        pick.accept(key);
                    });
            if (!plain) {
                final ImageView iv = card.findViewWithTag("pic");
                setPic(key, iv::setImageBitmap);
            }
            row.addView(card);
        }
        String note = c.getString(bringsCharacter ? R.string.avatar_sc_new_note_walks : R.string.avatar_sc_new_note);
        shown[0] = com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.PICK).setTitle(R.string.avatar_sc_new_title).setView(body(c, row, note))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** One character the add sheet offers: its name, and either its file's uid (yours) or a stock key ("topps", "pip": StarterSet ids). */
    static final class Who {
        final String name, uid, stock, path;
        final long modified;

        Who(String name, String uid, String stock, String path, long modified) {
            this.name = name;
            this.uid = uid;
            this.stock = stock;
            this.path = path;
            this.modified = modified;
        }
    }

    /** The built-in characters with their asset files (stock key, name, asset). */
    private static String[][] builtIn(Context c) {
        List<String[]> out = new ArrayList<>();
        for (cc.joycreator.avatar.file.StarterSet.Entry e : CharacterAssets.set(c).characters()) out.add(new String[]{e.id, CharacterAssets.name(c, e), e.asset});
        return out.toArray(new String[0][]);
    }

    /**
     * Who the add sheet shows, in the pilot's order (yours first, then the built-in ones), each once: a character of yours with a
     * built-in one's name stands in for it (the Menu's rule). Pure, so the rule is checked on its own.
     */
    static List<Who> dedupe(List<Who> mine, List<Who> stock) {
        List<Who> out = new ArrayList<>();
        java.util.Set<String> names = new java.util.HashSet<>();
        java.util.Set<String> uids = new java.util.HashSet<>();
        for (Who w : mine) {
            if (w.uid != null && !uids.add(w.uid)) continue;             // (one file listed twice is one character)
            names.add(w.name.trim().toLowerCase(Locale.ROOT));
            out.add(w);
        }
        for (Who w : stock) if (!names.contains(w.name.trim().toLowerCase(Locale.ROOT))) out.add(w);
        return out;
    }

    /**
     * "Add a character": the built-in characters at once, your own joining when the folder has listed them (read off the main thread:
     * the folder thread may be busy writing the scene). {@code put} gets the chosen one.
     */
    static void addCharacter(Context c, java.util.function.Consumer<Who> put) {
        final LinearLayout row = new LinearLayout(c);
        final android.app.Dialog[] shown = new android.app.Dialog[1];
        final List<Who> stock = new ArrayList<>();
        for (String[] b : builtIn(c)) stock.add(new Who(b[1], null, b[0], null, 0));
        final java.util.function.Consumer<List<Who>> fill = mine -> {
            row.removeAllViews();
            for (Who w : dedupe(mine, stock)) {
                String asset = null;
                for (String[] b : builtIn(c)) if (b[0].equals(w.stock)) asset = b[2];
                final String fa = asset;
                java.util.function.Supplier<CharacterDoc> load = fa != null ? () -> {
                    try {
                        return CharacterAssets.load(c, fa);
                    } catch (Exception e) {
                        return null;
                    }
                } : () -> CharacterStore.read(c, w.path);
                String key = fa != null ? "asset:" + fa : "file:" + w.path + "@" + w.modified;
                row.addView(MenuShelf.character(c, w.name, fa != null ? c.getString(R.string.avatar_card_built_in) : null, false,
                        c.getString(R.string.avatar_sc_add_one_hover, w.name), key, load, fa != null, v -> {
                            if (shown[0] != null) shown[0].dismiss();
                            put.accept(w);
                        }));
            }
        };
        fill.accept(new ArrayList<>());
        shown[0] = com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.PICK).setTitle(R.string.avatar_sc_add_title)
                .setView(body(c, row, c.getString(R.string.avatar_sc_add_note)))
                .setNegativeButton(android.R.string.cancel, null).show();
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            final List<Who> mine = new ArrayList<>();
            for (CharacterStore.Entry e : CharacterStore.list(c)) {
                CharacterDoc d = CharacterStore.read(c, e.path);
                String u = d == null ? "" : d.json.optString("uid", "");
                if (!u.isEmpty()) mine.add(new Who(e.name, u, null, e.path, e.modified));
            }
            if (!mine.isEmpty()) MAIN.post(() -> fill.accept(mine));     // (none of yours: the cards shown stay, their pictures keep coming)
        });
    }

    /** "Scenes": the empty scene first (it cannot be deleted), yours with their pictures, then a new one. */
    static void scenes(Context c, List<SceneStore.Entry> list, String current, Runnable empty, java.util.function.Consumer<String> open, Runnable fresh) {
        final LinearLayout row = new LinearLayout(c);
        final android.app.Dialog[] shown = new android.app.Dialog[1];
        String inUse = c.getString(R.string.avatar_sc_in_use);
        row.addView(card(c, null, true, c.getString(R.string.avatar_sc_empty), current == null ? inUse : null, current == null,
                c.getString(R.string.avatar_sc_empty_hover), SET_W_DP, SET_H_DP, v -> {
                    shown[0].dismiss();
                    empty.run();
                }));
        for (SceneStore.Entry e : list) {
            boolean on = e.path.equals(current);
            row.addView(card(c, SceneThumbs.get(c, e), false, e.name, on ? inUse : null, on, c.getString(R.string.avatar_sc_scene_hover, e.name), SET_W_DP, SET_H_DP, v -> {
                shown[0].dismiss();
                if (!on) open.accept(e.path);
            }));
        }
        row.addView(MenuShelf.create(c, c.getString(R.string.avatar_sc_new), c.getString(R.string.avatar_sc_new_hover), SET_W_DP, SET_H_DP, v -> {
            shown[0].dismiss();
            fresh.run();
        }));
        shown[0] = com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.PICK).setTitle(R.string.avatar_sc_scenes_title)
                .setView(body(c, row, c.getString(R.string.avatar_sc_scenes_note)))
                .setNegativeButton(android.R.string.cancel, null).show();
    }
}
