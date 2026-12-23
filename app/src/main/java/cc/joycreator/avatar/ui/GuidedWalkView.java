package cc.joycreator.avatar.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONObject;

import java.util.Map;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.GuidedWalk;
import cc.joycreator.avatar.file.StarterOps;
import cc.joycreator.avatar.file.StarterSet;

/**
 * AVA-i path B (owner 12-10): Joybot walks a person with no art through it, body, then face, then hair (if it has some), then colours, one question at a time,
 * and they can stop any time. Joybot sits at the lower left, always animating (his real JoybotView, as in the pop-ups), with a
 * frosted bubble beside him: the three steps as chips (the one asked lit solid cyan), his question, a row of choice cards, and Keep
 * this one / Stop here. Each pick goes in through the room's own checked edit as ONE named undo step ("Body: Pip"), so one Undo
 * takes it back; the order is {@link GuidedWalk}, the choices {@link StarterSet} (the seam for AVA-i2), the edits {@link StarterOps}.
 *
 * <p>Like the first-run card, it lies over the room in the window's content frame: the character keeps moving behind it.</p>
 */
public final class GuidedWalkView {
    private static final String TAG = "AvatarRoom";
    /** The walk's layer is found by this tag (the emulator test too). */
    public static final String LAYER_TAG = "avatar_guided_walk";
    private static final android.util.LruCache<String, Bitmap> THUMBS = new android.util.LruCache<>(40);

    private final Activity a;
    private final FirstRunDoor.Room room;
    private final float dp;
    private final GuidedWalk walk = new GuidedWalk();
    private final FrameLayout layer;
    private final LinearLayout bubble;
    private boolean busy;

    /** Starts the walk over the room (nothing happens if it is already there). */
    public static GuidedWalkView start(Activity a, FirstRunDoor.Room room) {
        ViewGroup content = a.findViewById(android.R.id.content);
        if (content == null || content.findViewWithTag(LAYER_TAG) != null) return null;
        GuidedWalkView w = new GuidedWalkView(a, room);
        content.addView(w.layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        w.paint();
        w.bubble.setAlpha(0f);                                               // (once the first card has faded: it would be in the blurred copy)
        w.bubble.postDelayed(() -> FirstRunDoor.frostUp(a, w.bubble, w.dp), FirstRunDoor.CLOSE_MS + 40);
        return w;
    }

    /** Is the walk on the screen? */
    public static boolean showing(Activity a) {
        View content = a.findViewById(android.R.id.content);
        return content != null && content.findViewWithTag(LAYER_TAG) != null;
    }

    private GuidedWalkView(Activity a, FirstRunDoor.Room room) {
        this.a = a;
        this.room = room;
        dp = a.getResources().getDisplayMetrics().density;
        layer = new FrameLayout(a);                                          // not clickable: the stage behind stays live
        layer.setTag(LAYER_TAG);
        layer.setClipChildren(false);
        boolean land = a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;

        LinearLayout row = new LinearLayout(a);                              // Joybot at the lower left, his bubble beside him
        row.setGravity(Gravity.BOTTOM);
        row.setClipChildren(false);
        final DialogJoybot bot = new DialogJoybot(a);
        bot.play("talk");
        bot.setClickable(false);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(px(64), px(64));
        bl.rightMargin = px(4);
        row.addView(bot, bl);
        bubble = new LinearLayout(a);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(px(12), px(10), px(10), px(10));
        bubble.setBackground(FirstRunDoor.glass(a, dp, RoomLook.SHEET_ALPHA_NO_BLUR));
        bubble.setClickable(true);
        row.addView(bubble, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(land ? px(460) : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        lp.leftMargin = px(8);
        lp.rightMargin = px(12);
        lp.bottomMargin = px(12);
        layer.addView(row, lp);
        bot.post(() -> {
            Rect seat = new Rect();
            bot.getGlobalVisibleRect(seat);
            bot.arrive(DialogKind.Arrival.POP, null, seat, null);
        });
    }

    /** The bubble for where the walk is. */
    private void paint() {
        bubble.removeAllViews();
        GuidedWalk.Step at = walk.at();
        boolean hair = lookAtHair();

        LinearLayout steps = new LinearLayout(a);                            // Body / Face / Colours: the one asked lit
        String hover = a.getString(R.string.avatar_walk_step_hover);
        steps.addView(RoomChip.make(a, a.getString(R.string.avatar_walk_step_body), at == GuidedWalk.Step.BODY, hover, null));
        steps.addView(RoomChip.make(a, a.getString(R.string.avatar_walk_step_face), at == GuidedWalk.Step.FACE, hover, null));
        if (hair) steps.addView(RoomChip.make(a, a.getString(R.string.avatar_walk_step_hair), at == GuidedWalk.Step.HAIR, hover, null));
        steps.addView(RoomChip.make(a, a.getString(R.string.avatar_walk_step_colours), at == GuidedWalk.Step.COLOURS, hover, null));
        bubble.addView(steps);

        TextView ask = FirstRunDoor.words(a, a.getString(question(at)), 14, Studio.DRAWER_INK);
        ask.setPadding(0, px(8), 0, px(8));
        bubble.addView(RoomType.heading(ask));

        if (at == GuidedWalk.Step.DONE) {
            LinearLayout foot = new LinearLayout(a);
            foot.addView(RoomChip.make(a, a.getString(R.string.avatar_walk_close), false, a.getString(R.string.avatar_walk_close_hover), v -> close()));
            bubble.addView(foot);
            return;
        }

        HorizontalScrollView scroll = RoomChip.fadeEdges(new HorizontalScrollView(a));
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout cards = new LinearLayout(a);
        String now = current(at);
        for (StarterSet.Entry e : CharacterAssets.set(a).of(at)) cards.addView(choice(e, e.id.equals(now)));
        scroll.addView(cards);
        bubble.addView(scroll);

        TextView note = FirstRunDoor.words(a, a.getString(R.string.avatar_walk_note), 11, Studio.INK_FAINT);
        note.setPadding(0, px(6), 0, px(6));
        bubble.addView(note);
        LinearLayout foot = new LinearLayout(a);
        foot.addView(RoomChip.make(a, a.getString(R.string.avatar_walk_keep), false, a.getString(R.string.avatar_walk_keep_hover), v -> {
            if (busy) return;
            lookAtHair();
            walk.keep();
            paint();
        }));
        foot.addView(RoomChip.make(a, a.getString(R.string.avatar_walk_stop), false, a.getString(R.string.avatar_walk_stop_hover), v -> {
            walk.stop();
            close();
        }));
        bubble.addView(foot);
    }

    private static int question(GuidedWalk.Step s) {
        switch (s) {
            case BODY: return R.string.avatar_walk_body_ask;
            case FACE: return R.string.avatar_walk_face_ask;
            case HAIR: return R.string.avatar_walk_hair_ask;
            case COLOURS: return R.string.avatar_walk_colours_ask;
            default: return R.string.avatar_walk_done;
        }
    }

    /** Tells the walk whether the character has hair to ask about (an Undo may have changed who is on the stage). */
    private boolean lookAtHair() {
        CharacterDoc d = room.doc();
        boolean has = d != null && StarterOps.hasHair(d.json);
        walk.hair(has);
        return has;
    }

    /** The entry the character wears now for this question (the walk's record in the file, or the built-in one it is). */
    private String current(GuidedWalk.Step s) {
        CharacterDoc d = room.doc();
        JSONObject st = d == null ? null : d.json.optJSONObject(StarterOps.STARTER);
        String key = s == GuidedWalk.Step.BODY ? "body" : s == GuidedWalk.Step.FACE ? "face" : s == GuidedWalk.Step.HAIR ? "hair" : "colour";
        if (st != null && st.has(key)) return st.optString(key);
        if (s == GuidedWalk.Step.COLOURS) return "as-drawn";
        if (s == GuidedWalk.Step.HAIR) return "hair-natural";
        StarterSet set = CharacterAssets.set(a);
        StarterSet.Entry is = d == null ? null : set.character(d.json.optString("demo"));
        if (is == null || s == GuidedWalk.Step.BODY) return is == null ? null : is.id;
        for (StarterSet.Entry f : set.of(GuidedWalk.Step.FACE)) if (f.asset.equals(is.asset)) return f.id;     // (its own face)
        return null;
    }

    /** The colour on a choice's swatch. */
    private int swatch(StarterSet.Entry e) {
        if (e.kind == GuidedWalk.Step.COLOURS) {
            int[] c = {SWATCH};
            StarterOps.hueShift(c, e.colour);
            return c[0];
        }
        CharacterDoc d = room.doc();
        return 0xFF000000 | (e.colour >= 0 ? e.colour : Math.max(0, d == null ? 0 : StarterOps.hairColour(d.json)));
    }

    /** One choice card: the body standing, the face, or the colour as a swatch; its name under it. */
    private View choice(final StarterSet.Entry e, boolean on) {
        final String name = CharacterAssets.name(a, e);
        FrameLayout card = new FrameLayout(a);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(RoomLook.CARD_RADIUS_DP));
        g.setColor(Studio.RAISED);
        if (on) g.setStroke(px(2), Studio.ARMED);                           // (the one it wears now, ringed as the Menu's open card)
        card.setBackground(g);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        col.setPadding(px(6), px(6), px(6), px(8));
        View pic;
        if (e.asset == null) {
            View sw = new View(a);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(swatch(e));
            dot.setStroke(px(1), Studio.LINE);
            sw.setBackground(dot);
            FrameLayout f = new FrameLayout(a);
            f.addView(sw, new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER));
            pic = f;
        } else {
            ImageView iv = new ImageView(a);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            thumb(e, iv);
            pic = iv;
        }
        col.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView n = RoomType.heading(FirstRunDoor.words(a, name, 12.5f, Studio.INK));
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.setOnClickListener(v -> pick(e, name));
        SheetKit.label(card, a.getString(R.string.avatar_walk_pick_hover, name));
        SheetKit.press(card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(84), px(108));
        lp.rightMargin = px(8);
        card.setLayoutParams(lp);
        return card;
    }

    /** Topps's coral, the swatch every colour turns. */
    private static final int SWATCH = 0xFFF0805E;

    private void thumb(final StarterSet.Entry e, final ImageView iv) {
        Bitmap have = THUMBS.get(e.id);
        if (have != null) {
            iv.setImageBitmap(have);
            return;
        }
        final Context app = a.getApplicationContext();
        final int size = px(72);
        FirstRunDoor.PICTURES.execute(() -> {                                  // (its own thread: never behind the room's file work)
            Bitmap b = null;
            try {
                CharacterDoc d = CharacterAssets.load(app, e.asset);
                CharacterDoc.Node n = d.root;
                if (e.kind == GuidedWalk.Step.FACE) {
                    final CharacterDoc.Node[] head = {null};
                    d.walk((k, depth, parent) -> { if (head[0] == null && "head".equals(k.role)) head[0] = k; });
                    if (head[0] != null) n = head[0];
                }
                Thumbs t = new Thumbs();
                t.use(d);
                b = t.ofDrawing(n, size);
            } catch (Exception | OutOfMemoryError x) {
                Log.w(TAG, "walk-through: no picture for " + e.id, x);
            }
            if (b == null) return;
            THUMBS.put(e.id, b);
            final Bitmap fb = b;
            iv.post(() -> iv.setImageBitmap(fb));
        });
    }

    // ── a pick: one named undo step through the room ──

    private void pick(final StarterSet.Entry e, final String name) {
        if (busy || !walk.open() || e.kind != walk.at()) return;
        final CharacterDoc d = room.doc();
        if (d == null) return;
        busy = true;
        final Context app = a.getApplicationContext();
        if (e.kind == GuidedWalk.Step.HAIR) {
            final Map<String, StarterOps.Dye> need = StarterOps.neededHair(d.json, e.colour);
            if (!need.isEmpty()) say(a.getString(R.string.avatar_walk_working));
            JoyFolderHome.io().execute(() -> {
                final Map<String, String> made = StarterPaint.dyeAll(need, e.colour);
                a.runOnUiThread(() -> done(e, room.step(a.getString(R.string.avatar_step_walk_hair, name),
                        doc -> StarterOps.recolourHair(doc.json, e.colour, made, e.id))));
            });
            return;
        }
        if (e.kind == GuidedWalk.Step.COLOURS) {
            final Map<String, String> need = StarterOps.needed(d.json, e.colour);       // (cheap: which pictures the colour lacks)
            if (!need.isEmpty()) say(a.getString(R.string.avatar_walk_working));
            JoyFolderHome.io().execute(() -> {
                final Map<String, String> made = StarterPaint.turnAll(need, e.colour);
                a.runOnUiThread(() -> done(e, room.step(a.getString(R.string.avatar_step_walk_colours, name),
                        doc -> StarterOps.recolour(doc.json, e.colour, made, e.id))));
            });
            return;
        }
        JoyFolderHome.io().execute(() -> {
            JSONObject src = null;
            try {
                src = CharacterAssets.load(app, e.asset).json;
            } catch (Exception x) {
                Log.w(TAG, "walk-through: " + e.asset + " did not open", x);
            }
            final JSONObject s = src;
            a.runOnUiThread(() -> {
                if (s == null) {
                    done(e, false);
                    return;
                }
                boolean ok = e.kind == GuidedWalk.Step.BODY
                        ? room.step(a.getString(R.string.avatar_step_walk_body, name), doc -> StarterOps.useBody(doc.json, s, a.getString(R.string.avatar_walk_name), e.id))
                        : room.step(a.getString(R.string.avatar_step_walk_face, name), doc -> StarterOps.useFace(doc.json, s, e.id));
                done(e, ok);
            });
        });
    }

    private void done(StarterSet.Entry e, boolean ok) {
        busy = false;
        if (a.isFinishing() || a.isDestroyed() || layer.getParent() == null) return;
        if (!ok) {
            JoyToast.error(a, R.string.avatar_walk_failed, Toast.LENGTH_SHORT).show();
            paint();
            return;
        }
        lookAtHair();
        walk.picked(e.kind);
        paint();
    }

    /** Joybot's line while he works (the question's place). */
    private void say(String s) {
        if (bubble.getChildCount() > 1 && bubble.getChildAt(1) instanceof TextView) ((TextView) bubble.getChildAt(1)).setText(s);
    }

    private void close() {
        layer.setTag(null);
        layer.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            if (layer.getParent() instanceof ViewGroup) ((ViewGroup) layer.getParent()).removeView(layer);
        }).start();
    }

    /** The walk's own state (the emulator test reads it). */
    public GuidedWalk walk() {
        return walk;
    }

    private int px(float v) {
        return Math.round(v * dp);
    }
}
