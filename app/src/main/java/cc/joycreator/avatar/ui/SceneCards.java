package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneGeometry;
import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * The scene's panel for the four stages (the pilot's scene cards): Set up (name, set, what is in it, delete), Arrange (the thing in
 * hand: size, how far back, flip, another, remove; add a character), Motion (wind, haze, the thing's sway) and Perform. Plain Views,
 * rebuilt whenever something changes; every control has a hover label and one change is one undo step.
 */
final class SceneCards {
    private final SceneRoom room;
    private final Context c;
    private final float dp;

    SceneCards(SceneRoom room, Context c) {
        this.room = room;
        this.c = c;
        this.dp = c.getResources().getDisplayMetrics().density;
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    private String s(int id, Object... a) {
        return c.getString(id, a);
    }

    void fill(LinearLayout out, int stage) {
        Scene sc = room.scene();
        if (sc == null) return;
        MapHeader head = room.host().panelHead();
        if (head != null) head.sceneTile(stage <= 2 ? sceneTile() : null, stage <= 2 ? sceneLine(stage) : null);   // the Scenes tile left of the name and the four-way row, the stage's line under them (the pilot's panel head)
        if (stage <= 2) {
            if (head == null) out.addView(sceneHead(stage));             // (no panel head to stand in: the card carries them)
        } else out.addView(text(sc.name().isEmpty() ? s(R.string.avatar_sc_untitled) : sc.name(), 15, Studio.INK, true), new LinearLayout.LayoutParams(-1, -2));
        if (stage == 0) setUp(out, sc);
        else if (stage == 1) arrange(out, sc);
        else if (stage == 2) motion(out, sc);
        else perform(out, sc);
    }

    // ── Set up ──
    /** The scene's picture in the body map's place (the pilot's .scpic, 74 x 92: tap for the Scenes sheet) and the stage's line. */
    private View sceneHead(int stage) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(6), 0, px(4));
        row.addView(sceneTile(), new LinearLayout.LayoutParams(px(74), px(92)));
        TextView what = sceneLine(stage);
        what.setPadding(px(12), 0, 0, 0);
        row.addView(what, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    /** The stage's one line (the pilot's WHAT: Bring things in..., Place them..., The scene alive...). */
    private TextView sceneLine(int stage) {
        return text(s(stage == 0 ? R.string.avatar_sc_what_setup : stage == 1 ? R.string.avatar_sc_what_fit : R.string.avatar_sc_what_motion), 12.5f, Studio.INK_DIM, false);
    }

    /** The scene's own picture card, 74 x 92 (the pilot's .scpic: tap for the Scenes sheet). */
    private View sceneTile() {
        LinearLayout pic = new LinearLayout(c);
        pic.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));             // Studio's card corner (look ruling 12-11: was 12)
        g.setColor(Studio.RAISED);
        g.setStroke(Math.max(1, px(1)), Studio.LINE);
        pic.setBackground(g);
        pic.setClipToOutline(true);
        android.widget.ImageView iv = new android.widget.ImageView(c);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(Studio.SURFACE);
        android.graphics.Bitmap b = SceneThumbs.get(c, room.pathNow());
        if (b != null) iv.setImageBitmap(b);
        else {                                                           // not kept yet (never saved, no folder): the scene's set stands in
            JSONObject made = room.scene() == null ? null : room.scene().made();
            if (made != null) ScenePickers.setPic(made.optString("made"), iv::setImageBitmap);
        }
        pic.addView(iv, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView lab = text(s(R.string.avatar_sc_scenes), 10.5f, Studio.INK_DIM, true);
        lab.setGravity(android.view.Gravity.CENTER);
        lab.setPadding(0, 0, 0, 0);
        pic.addView(lab, new LinearLayout.LayoutParams(-1, px(22)));
        String hv = s(R.string.avatar_sc_scenes_hover);
        TooltipCompat.setTooltipText(pic, hv);
        pic.setContentDescription(hv);
        pic.setOnClickListener(v -> room.scenesSheet());
        com.fadcam.ui.faditor.SheetKit.press(pic);
        return pic;
    }

    /** The pilot's Set up for the scene in hand: the thing taken, Add to the scene, the set's pictures, everything in it, this scene. */
    private void setUp(LinearLayout out, Scene sc) {
        String selId = room.selected();
        JSONObject taken = selId == null ? null : sc.item(selId);
        if (taken != null) {
            label(out, Scene.kindName(taken.optString("kind")) + ": " + taken.optString("name"));
            LinearLayout row = new LinearLayout(c);
            String k = taken.optString("kind");
            if ("cast".equals(k) && room.hasDoc(selId)) {                  // AVA-e, the pilot's "Open Topps": the character alone, its own Set up
                TextView open = chip(c.getString(R.string.avatar_sc_open, taken.optString("name")), true,
                        c.getString(R.string.avatar_sc_open_hover, taken.optString("name")), () -> room.diveIn(selId, 0));
                RoomChip.icon(open, R.drawable.av_ic_person);
                row.addView(open);
            }
            if ("obj".equals(k) || "cast".equals(k)) row.addView(chip(s(R.string.avatar_sc_another), false, s(R.string.avatar_sc_another_hover), () -> {
                JSONObject n = sc.copy(selId);
                if (n != null) {
                    room.select(n.optString("id"));
                    room.castChanged();
                    room.edited();
                }
            }));
            row.addView(chip(s(R.string.avatar_sc_remove), false, s(R.string.avatar_sc_remove_hover), () -> {
                sc.remove(selId);
                room.select(null);
                room.castChanged();
                room.edited();
            }));
            out.addView(scrolled(row));
        }
        label(out, s(R.string.avatar_sc_add_label));
        LinearLayout add = new LinearLayout(c);
        // the pilot's icons (al-scene-ui.js setupCard): person, image, layers, layers (lane D's RoomChip.icon)
        TextView addCh = RoomChip.icon(chip(s(R.string.avatar_sc_character), false, s(R.string.avatar_sc_add_hover), () -> addCharacter(sc)), R.drawable.av_ic_person);
        add.addView(taken == null ? RoomChip.go(addCh) : addCh);          // (the pilot: the go chip, green, while nothing is taken: the first thing to do)
        add.addView(RoomChip.icon(chip(s(R.string.avatar_sc_pic_obj), false, s(R.string.avatar_sc_pic_obj_hover), () -> room.pick("obj")), R.drawable.av_ic_image));
        add.addView(RoomChip.icon(chip(s(R.string.avatar_sc_pic_back), false, s(R.string.avatar_sc_pic_back_hover), () -> room.pick("back")), R.drawable.av_ic_layers));
        add.addView(RoomChip.icon(chip(s(R.string.avatar_sc_pic_front), false, s(R.string.avatar_sc_pic_front_hover), () -> room.pick("front")), R.drawable.av_ic_layers));
        out.addView(scrolled(add));
        label(out, s(R.string.avatar_sc_set_label));
        out.addView(scrolled(setRow(sc)));
        label(out, s(R.string.avatar_sc_inside));
        out.addView(inScene(sc));
        label(out, s(R.string.avatar_sc_this_scene));
        LinearLayout acts = new LinearLayout(c);
        acts.addView(chip(s(R.string.avatar_sc_name_it), false, s(R.string.avatar_sc_rename_hover), () -> rename(sc)));
        acts.addView(chip(s(R.string.avatar_sc_leave), false, s(R.string.avatar_sc_leave_hover), () -> room.close(true)));
        acts.addView(chip(s(R.string.avatar_sc_delete), false, s(R.string.avatar_sc_delete_hover), () -> com.fadcam.ui.faditor.StudioDialog.danger(c).kind(DialogKind.DELETE)
                .setTitle(s(R.string.avatar_sc_delete_title, sc.name()))
                .setMessage(s(R.string.avatar_sc_delete_body))
                .setPositiveButton(s(R.string.avatar_sc_delete), (d, w) -> room.deleteScene())
                .setNegativeButton(android.R.string.cancel, null).show()));
        out.addView(scrolled(acts));
    }

    /** The set's picture cards (the pilot's .setrow: 70 x 58, the name on a dark band; the one in use cyan). */
    private LinearLayout setRow(Scene sc) {
        LinearLayout row = new LinearLayout(c);
        JSONObject made = sc.made();
        String cur = made == null ? "plain" : made.optString("made");
        for (String[] st : ScenePickers.sets(c)) {
            final String k = st[0];
            boolean plain = "plain".equals(k), on = k.equals(cur);
            android.widget.FrameLayout card = new android.widget.FrameLayout(c);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));
            bg.setColor(Studio.RAISED);
            card.setBackground(plain ? ScenePickers.plainGround(c, com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP) : bg);
            card.setClipToOutline(true);
            if (!plain) {
                final android.widget.ImageView iv = new android.widget.ImageView(c);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                card.addView(iv, new android.widget.FrameLayout.LayoutParams(-1, -1));
                ScenePickers.setPic(k, iv::setImageBitmap);
            }
            TextView name = text(st[1], 10, on ? Studio.GROUND : Studio.INK, true);
            name.setGravity(android.view.Gravity.CENTER);
            name.setPadding(px(4), px(3), px(4), px(4));
            name.setBackgroundColor(on ? Studio.ARMED : (0xB8 << 24) | (Studio.SURFACE & 0xFFFFFF));
            card.addView(name, new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
            if (on) {
                View ring = new View(c);
                GradientDrawable rg = new GradientDrawable();
                rg.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));
                rg.setStroke(px(2), Studio.ARMED);
                ring.setBackground(rg);
                card.addView(ring, new android.widget.FrameLayout.LayoutParams(-1, -1));
            }
            String hv = plain ? s(R.string.avatar_sc_set_none_hover) : s(R.string.avatar_sc_set_hover, st[1]);
            TooltipCompat.setTooltipText(card, hv);
            card.setContentDescription(hv);
            card.setOnClickListener(v -> {
                if (plain) {
                    if (sc.made() == null) return;                          // (a step that changes nothing is no step)
                    sc.clearSet();
                } else {
                    if (k.equals(cur)) return;
                    room.pictures().put("set:" + k, SetPaint.paint(k));
                    room.setPicture("set:" + k, room.pictures().get("set:" + k));
                    sc.setSet(k, "set:" + k);
                }
                room.edited();
            });
            com.fadcam.ui.faditor.SheetKit.press(card);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(ScenePickers.ROW_W_DP), px(ScenePickers.ROW_H_DP));
            lp.rightMargin = px(6);
            row.addView(card, lp);
        }
        return row;
    }

    /** Everything in the scene (the pilot's .scl): front things first, then who stands furthest forward; each with its picture and kind. */
    private View inScene(Scene sc) {
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        List<JSONObject> order = new java.util.ArrayList<>();
        JSONArray items = sc.items();
        for (int i = 0; i < items.length(); i++) if (items.optJSONObject(i) != null) order.add(items.optJSONObject(i));
        final Map<String, Integer> rank = new HashMap<>();
        rank.put("front", 0);
        rank.put("cast", 1);
        rank.put("obj", 1);
        rank.put("back", 2);
        java.util.Collections.sort(order, (p, q) -> {
            int d = Integer.compare(rank.getOrDefault(p.optString("kind"), 1), rank.getOrDefault(q.optString("kind"), 1));
            return d != 0 ? d : Double.compare(q.optDouble("y", 0), p.optDouble("y", 0));
        });
        for (JSONObject it : order) {
            final String id = it.optString("id");
            String kind = it.optString("kind");
            boolean on = id.equals(room.selected());
            LinearLayout r = new LinearLayout(c);
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            r.setPadding(px(5), px(4), px(10), px(4));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));         // Studio's row corner (look ruling 12-11: was 11)
            g.setColor(Studio.RAISED);
            if (on) g.setStroke(px(2), Studio.ARMED);
            r.setBackground(g);
            final android.widget.ImageView iv = new android.widget.ImageView(c);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            GradientDrawable w = new GradientDrawable();
            w.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));   // Studio's corner (look ruling 12-11: was 7)
            w.setColor((0x59 << 24));
            iv.setBackground(w);
            iv.setClipToOutline(true);
            android.graphics.Bitmap pic = "cast".equals(kind) ? room.castPic(id, room::refresh) : it.has("made") ? null : room.pictures().get(it.optString("img"));
            if (pic != null) iv.setImageBitmap(pic);
            else if (it.has("made")) {
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                ScenePickers.setPic(it.optString("made"), iv::setImageBitmap);
            }
            r.addView(iv, new LinearLayout.LayoutParams(px(34), px(34)));
            TextView n = text(it.optString("name"), 13, Studio.INK, false);
            n.setPadding(px(9), 0, px(6), 0);
            n.setSingleLine(true);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView tag = text(Scene.kindName(kind).toUpperCase(java.util.Locale.ROOT), 9, Studio.INK_FAINT, false);
            tag.setTypeface(android.graphics.Typeface.MONOSPACE);
            tag.setLetterSpacing(0.06f);
            tag.setPadding(0, 0, 0, 0);
            r.addView(tag);
            String hv = s(R.string.avatar_sc_item_hover, it.optString("name"));
            TooltipCompat.setTooltipText(r, hv);
            r.setContentDescription(hv);
            r.setOnClickListener(v -> room.select(on ? null : id));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(42));
            lp.bottomMargin = px(4);
            list.addView(r, lp);
        }
        if (order.isEmpty()) list.addView(text(s(R.string.avatar_sc_nothing_yet), 12, Studio.INK_DIM, false));
        return list;
    }

    private void rename(Scene sc) {
        final EditText e = new EditText(c);
        e.setText(sc.name());
        e.setSingleLine();
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.NAME).setTitle(s(R.string.avatar_sc_rename)).setView(e)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    sc.rename(e.getText().toString());
                    room.edited();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    // ── Arrange ──
    private void arrange(LinearLayout out, Scene sc) {
        String id = room.selected();
        JSONObject it = id == null ? null : sc.item(id);
        out.addView(addRow(sc));
        if (it == null) {
            out.addView(text(s(R.string.avatar_sc_arrange_hint), 12, Studio.INK_DIM, false));
            return;
        }
        boolean back = "back".equals(it.optString("kind")) || "front".equals(it.optString("kind"));
        label(out, it.optString("name"));
        out.addView(slider(s(R.string.avatar_sc_size), s(R.string.avatar_sc_size_hover), (int) Math.round(it.optDouble("s", 1) * 100), 20, 300, "%", v -> set(sc, id, "s", v / 100.0)));
        if (!back) {
            out.addView(slider(s(R.string.avatar_sc_back), s(R.string.avatar_sc_back_hover), (int) Math.round(SceneGeometry.clamp(sc.backOf(it.optDouble("y")), 0, 100)), 0, 100, "", v -> set(sc, id, "y", sc.yForBack(v))));
        }
        LinearLayout row = new LinearLayout(c);
        row.addView(chip(s(R.string.avatar_sc_flip), it.optBoolean("flip"), s(R.string.avatar_sc_flip_hover), () -> set(sc, id, "flip", !it.optBoolean("flip"))));
        if (!back) row.addView(chip(s(R.string.avatar_sc_another), false, s(R.string.avatar_sc_another_hover), () -> {
            JSONObject n = sc.copy(id);
            if (n != null) {
                room.select(n.optString("id"));
                room.castChanged();
                room.edited();
            }
        }));
        row.addView(chip(s(R.string.avatar_sc_remove), false, s(R.string.avatar_sc_remove_hover), () -> {
            sc.remove(id);
            room.select(null);
            room.castChanged();
            room.edited();
        }));
        out.addView(scrolled(row));
    }

    private View addRow(Scene sc) {
        LinearLayout row = new LinearLayout(c);
        row.addView(chip("+ " + s(R.string.avatar_sc_character), false, s(R.string.avatar_sc_add_hover), () -> addCharacter(sc)));
        row.addView(chip("+ " + s(R.string.avatar_sc_pic_back), false, s(R.string.avatar_sc_pic_back_hover), () -> room.pick("back")));
        row.addView(chip("+ " + s(R.string.avatar_sc_pic_obj), false, s(R.string.avatar_sc_pic_obj_hover), () -> room.pick("obj")));
        row.addView(chip("+ " + s(R.string.avatar_sc_pic_front), false, s(R.string.avatar_sc_pic_front_hover), () -> room.pick("front")));
        return scrolled(row);
    }

    /**
     * Who comes in: picture cards, each character once (ScenePickers.addCharacter). The sheet opens at once with the characters that
     * come with the room, and your own join when the folder has listed them (the folder thread may be busy writing the scene).
     */
    void addCharacter(Scene sc) {
        ScenePickers.addCharacter(c, w -> {
            JSONObject it = sc.addCast(w.name, w.uid, w.stock);
            if (it != null) {
                room.select(it.optString("id"));
                room.castChanged();
                room.edited();
            }
        });
    }

    private void set(Scene sc, String id, String key, Object v) {
        Map<String, Object> m = new HashMap<>();
        m.put(key, v);
        sc.set(id, m, null);
        room.edited();
    }

    // ── Motion ──
    private void motion(LinearLayout out, Scene sc) {
        out.addView(slider(s(R.string.avatar_sc_wind), s(R.string.avatar_sc_wind_hover), (int) Math.round((sc.doc.has("wind") ? sc.doc.optDouble("wind") : 0.5) * 100), 0, 100, "", v -> doc(sc, "wind", v / 100.0)));
        out.addView(slider(s(R.string.avatar_sc_haze), s(R.string.avatar_sc_haze_hover), (int) Math.round((sc.doc.has("haze") ? sc.doc.optDouble("haze") : 0.5) * 100), 0, 100, "", v -> doc(sc, "haze", v / 100.0)));
        String id = room.selected();
        JSONObject it = id == null ? null : sc.item(id);
        if (it != null && "obj".equals(it.optString("kind"))) {
            out.addView(slider(s(R.string.avatar_sc_sway), s(R.string.avatar_sc_sway_hover), (int) Math.round(it.optDouble("sway", 0) * 100), 0, 100, "", v -> set(sc, id, "sway", v / 100.0)));
        } else {
            out.addView(text(s(R.string.avatar_sc_motion_hint), 12, Studio.INK_DIM, false));
        }
    }

    private void doc(Scene sc, String key, double v) {
        try {
            sc.edit("Change the " + key, d -> d.put(key, v));
        } catch (RuntimeException ignored) {
        }
        room.edited();
    }

    // ── Perform ──
    private void perform(LinearLayout out, Scene sc) {
        // Perform is the room's own panel once someone is in hand (the room shows it in place of this card). An empty scene has one
        // action: bring someone in (parity audit item 8; it used to say performing in a scene "comes next").
        if (sc.cast().isEmpty()) {
            out.addView(text(s(R.string.avatar_sc_perform_hint), 12, Studio.INK_DIM, false));
            LinearLayout row = new LinearLayout(c);
            row.addView(chip("+ " + s(R.string.avatar_sc_character), false, s(R.string.avatar_sc_add_hover), () -> addCharacter(sc)));
            out.addView(row);
            return;
        }
        label(out, s(R.string.avatar_sc_inside));
        for (JSONObject it : sc.cast()) {
            final String id = it.optString("id");
            out.addView(rowOf(it.optString("name"), id.equals(room.selected()), s(R.string.avatar_sc_item_hover, it.optString("name")), () -> room.select(id)));
        }
    }

    // ── small pieces ──
    private TextView text(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(null, android.graphics.Typeface.BOLD);
        v.setPadding(0, px(4), 0, px(6));
        return v;
    }

    private void label(LinearLayout out, String t) {
        out.addView(MotionSections.label(c, t, c.getResources().getDisplayMetrics().density));   // the room's section label (Studio's greys, not a green)
    }

    private TextView chip(String t, boolean on, String hover, Runnable fn) {
        TextView v = RoomChip.make(c, t, on, hover, x -> fn.run());       // the room's chip (Studio's 32 dp pill, fully round)
        // the same words carry the pilot's icon wherever they are (al-scene-ui.js: Another one plus, Remove and Delete trash, Name it note)
        if (t.equals(s(R.string.avatar_sc_another))) RoomChip.icon(v, R.drawable.av_ic_plus);
        else if (t.equals(s(R.string.avatar_sc_remove)) || t.equals(s(R.string.avatar_sc_delete))) RoomChip.icon(v, R.drawable.av_ic_trash);
        else if (t.equals(s(R.string.avatar_sc_name_it))) RoomChip.icon(v, R.drawable.av_ic_note);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(32));
        lp.rightMargin = px(6);
        v.setLayoutParams(lp);
        return v;
    }

    private View scrolled(LinearLayout row) {
        android.widget.HorizontalScrollView h = RoomChip.fadeEdges(new android.widget.HorizontalScrollView(c));   // (fades at its edge as Studio's rows)
        h.setHorizontalScrollBarEnabled(false);
        h.addView(row);
        return h;
    }

    private View rowOf(String t, boolean on, String hover, Runnable fn) {
        TextView v = text(t, 13, on ? Studio.GROUND : Studio.INK, false);
        v.setPadding(px(10), px(8), px(10), px(8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(8));                                    // (Studio's row corner)
        g.setColor(on ? Studio.ARMED : Studio.RAISED);
        v.setBackground(g);
        TooltipCompat.setTooltipText(v, hover);
        v.setContentDescription(hover);
        v.setOnClickListener(x -> fn.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = px(4);
        v.setLayoutParams(lp);
        return v;
    }

    private interface IntFn {
        void run(int v);
    }

    /** A slider with its name and number; one drag is one undo step (the change lands when the finger lifts). */
    private View slider(String name, String hover, int value, int min, int max, String unit, IntFn fn) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(name + "  " + value + unit, 12, Studio.INK, false);
        box.addView(t);
        SeekBar b = new SeekBar(c);
        b.setMax(max - min);
        b.setProgress(value - min);
        TooltipCompat.setTooltipText(b, hover);
        b.setContentDescription(hover);
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean user) {
                t.setText(name + "  " + (p + min) + unit);
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                fn.run(sb.getProgress() + min);
            }
        });
        box.addView(b);
        return CardHands.slider(box, name, min, max, 1, value, value + unit, v -> fn.run((int) Math.round(v)));
    }
}
