package com.fadcam.vislab.studio;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.KeyframeDiamondControl;
import com.fadcam.ui.faditor.ObjectMenuSheet;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.VisLabKeys;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.vislab.model.KeyKnobs;
import com.fadcam.ui.faditor.tools.PipDrawerTabs;
import com.fadcam.vislab.room.LookStripPictures;
import com.fadcam.vislab.room.Ui;
import com.fadcam.vislab.room.VisLabSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The visualizer drawer's Style tab with VisLab in it (VISLAB_SPEC section 7, S2 + S4; owner
 * 10-18: VisLab looks are a section of the Rolodex, integrate, not override; 10-22: the look
 * itself keyframable, near the top). Top to bottom:
 * <ul>
 *   <li>the look row: Studio's keyframe control ({@code ‹ ◆ ›}) for WHICH look shows from when
 *       (held keys: the look changes at a key, no blend), then Classic and every VisLab look,
 *       the one showing at the playhead solid cyan;</li>
 *   <li>Classic at the playhead: the classic Rolodex, as it always was;</li>
 *   <li>a VisLab look: Reactivity and Fade, keyframable rows with Studio's diamond, then
 *       "Edit in VisLab" (the room opens on that look).</li>
 * </ul>
 * Every change is one undo step through the host. While the look is keyed, picking a look
 * writes a key at the playhead (as a keyed slider does); otherwise it sets the item's look.
 */
public final class VisLabStyleTab {

    /** What the editor gives the tab. */
    public interface Host {
        long playheadMs();

        void seek(long timelineMs);

        /** A value changed: repaint the preview and the timeline, schedule a save. */
        void changed();

        void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo);

        /** A fresh classic Rolodex for this item (rebuilt whenever Classic comes back). */
        @NonNull
        View classicRolodex();

        /** Open the VisLab room on this look. */
        void openVisLab(@NonNull String lookId);

        /** True when the visualizer's source clip has a transcript (a lyrics look's words). */
        boolean hasTranscriptWords();

        /** Studio objects a look layer can follow (R8), dummies first: each {id, name}. */
        @NonNull
        default List<String[]> followables() { return new ArrayList<>(); }

        /** The object with this id, to follow, or null when it is gone. */
        @Nullable
        default com.fadcam.ui.faditor.model.LinkPose followable(@NonNull String id) { return null; }

        /**
         * What a look's picture layer can show (R9): pictures, titles, sprites, videos and the
         * main video, each {id, name}.
         */
        @NonNull
        default List<String[]> showables() { return new ArrayList<>(); }

        /** The item a picture layer shows by this id (as {@code Timeline.showableById}), or null. */
        @Nullable
        default Object showable(@NonNull String id) { return null; }

        /**
         * W1-P007: the objects a knob here can follow (titles, pictures, sprites), with their
         * readings by timeline ms, as the FX drawers get them. Empty hides the row.
         */
        @NonNull
        default List<com.fadcam.ui.faditor.tools.KnobFollow.Source> followSources() { return new ArrayList<>(); }
    }

    private static final long ON_KEY_MS = 66;   // as Studio's own keyed rows

    private final Context c;
    private final WaveformOverlayInstance wf;
    private final Host host;
    private final List<String> ids;
    private final List<String> names;
    private final LinearLayout root;
    private final LinearLayout chips;
    private final HorizontalScrollView chipScroll;
    private final KeyframeDiamondControl lookDiamond;
    private final FrameLayout body;
    private final List<Runnable> rowRefresh = new ArrayList<>();
    /** The brand colours this visualizer came from MusicScape with (else those on there now), or null; and those the chips' stills are in. */
    @Nullable private String brought, stillsIn;
    private final Map<String, android.widget.ImageView> stills = new java.util.HashMap<>();
    /** What the body shows, and which chip is lit: null = nothing yet, "" = classic, else a look id. */
    @Nullable private String bodyFor, chipFor;

    @NonNull
    public static View build(@NonNull Context c, @NonNull WaveformOverlayInstance wf, @NonNull Host host) {
        return new VisLabStyleTab(c, wf, host).root;
    }

    private VisLabStyleTab(@NonNull Context c, @NonNull WaveformOverlayInstance wf, @NonNull Host host) {
        this.c = c;
        this.wf = wf;
        this.host = host;
        VisLabSession session = VisLabSession.get(c);
        ids = session.lookIds();
        names = session.lookNames();

        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout lookRow = new LinearLayout(c);
        lookRow.setOrientation(LinearLayout.HORIZONTAL);
        lookRow.setGravity(Gravity.CENTER_VERTICAL);
        lookRow.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 2));
        lookDiamond = new KeyframeDiamondControl(c);
        lookDiamond.bind(lookProp(), new KeyframeDiamondControl.Host() {
            @Override public long playheadMs() { return host.playheadMs(); }
            @Override public void onFocus() { }
            @Override public void onAction() { refresh(); }
        });
        lookRow.addView(lookDiamond);
        chipScroll = new HorizontalScrollView(c);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(c);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chipScroll.addView(chips);
        brought = wf.getVisBrand() != null ? wf.getVisBrand() : com.fadcam.ui.faditor.roomsend.RoomSend.brand(c);
        lookRow.addView(chipScroll, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(lookRow);
        addChip(null, c.getString(R.string.vl_style_classic), c.getString(R.string.vl_style_classic_tip));
        for (int i = 0; i < ids.size(); i++) {
            addChip(ids.get(i), names.get(i), c.getString(R.string.vl_style_look_tip, names.get(i)));
        }

        body = new FrameLayout(c);
        root.addView(body);
        // The drawer re-reads its rows when the playhead moves or an undo lands.
        root.setTag(R.id.faditor_tag_row_refresh, (Runnable) this::refresh);
        refresh();
        root.post(this::scrollToChosen);
    }

    // ------------------------------------------------------------------ the look row

    /** A chip's still, in px (the chip is 96 x 54 dp; the same stills cache as VisLab's strip and DOC-1m's row). */
    private static final int STILL_W = 192, STILL_H = 108;

    /**
     * PREVIEW-1 (12-11): every look chip shows a still of the look, its name across the bottom (the owner's "a tiny
     * preview beside every part"). The still comes from {@link LookStripPictures}: one shared preview renderer, drawn
     * one look at a time and cached, so a long row never holds a renderer per look; a look that does not answer keeps
     * the plain chip. Classic has no VisLab look, so it stays a word. The chosen chip gets a cyan ring (see refresh).
     */
    private void addChip(@Nullable String id, @NonNull String name, @NonNull String hover) {
        String json = id == null ? null : VisLabSession.get(c).lookJson(id);
        FrameLayout cell = new FrameLayout(c);
        cell.setTag(id == null ? VisLabKeys.CLASSIC : id);
        int ring = Ui.dp(c, 2);
        cell.setPadding(ring, ring, ring, ring);
        if (json != null) {
            android.widget.ImageView still = new android.widget.ImageView(c);
            still.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            still.setBackground(Ui.round(Studio.RAISED, Ui.dp(c, 6)));
            still.setClipToOutline(true);
            cell.addView(still, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            stills.put(id, still);
            stillsIn = wf.getVisBrand();
            LookStripPictures.show(c, LooksCarried.worn(wf, json), still, STILL_W, STILL_H);
        }
        TextView t = Ui.text(c, name, 11.5f, Studio.INK_DIM, false, 600);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTag(WORD);
        if (json != null) {
            t.setShadowLayer(4f, 0f, 1f, 0xCC000000);   // readable on any still
            t.setGravity(Gravity.BOTTOM | Gravity.START);
            t.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), Ui.dp(c, 4));
        } else {
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
        }
        cell.addView(t, new FrameLayout.LayoutParams(
                json != null ? FrameLayout.LayoutParams.MATCH_PARENT : FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        Ui.label(cell, hover);
        cell.setOnClickListener(v -> pick(id));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                json != null ? Ui.dp(c, 96) : LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(c, 54));
        lp.setMarginStart(Ui.dp(c, 6));
        chips.addView(cell, lp);
    }

    /** The tag of a chip's name, so refresh can colour it whatever else the chip holds. */
    private static final String WORD = "vl_style_chip_word";

    /** Classic ({@code id} null) or a VisLab look, at the playhead: one undo step. */
    private void pick(@Nullable String id) {
        State before = snap();
        VisLabKeys k = wf.getVisKeys();
        if (k.hasLookKeys()) {
            long local = local(host.playheadMs());
            Long at = near(k.lookKeys(), local);
            k.lookKeys().put(at != null ? at : local, id == null ? VisLabKeys.CLASSIC : id);
        } else {
            wf.setVisLook(id);
        }
        commit(c.getString(id == null ? R.string.vl_style_undo_classic : R.string.vl_style_undo_look), before);
    }

    /** The look's keyframe control: held keys of which look shows (no slider, no easing). */
    @NonNull
    private ObjectMenuSheet.Prop lookProp() {
        VisLabKeys k = wf.getVisKeys();
        return new ObjectMenuSheet.Prop("vis_look", c.getString(R.string.vl_style_look_label), 0f, 1f, v -> "", ms -> 0f, (v, ms) -> { },
                ms -> near(k.lookKeys(), local(ms)) != null,
                () -> {
                    State before = snap();
                    long local = local(host.playheadMs());
                    String now = wf.visLookAt(host.playheadMs());
                    k.lookKeys().put(local, now == null ? VisLabKeys.CLASSIC : now);
                    commit(c.getString(R.string.studio_label_add_keyframe), before);
                },
                () -> jump(new ArrayList<>(k.lookKeys().keySet()), false),
                () -> jump(new ArrayList<>(k.lookKeys().keySet()), true),
                () -> {
                    Long at = near(k.lookKeys(), local(host.playheadMs()));
                    if (at == null) return;
                    State before = snap();
                    k.lookKeys().remove(at);
                    commit(c.getString(R.string.studio_label_delete_keyframe), before);
                },
                k::hasLookKeys, null, null);
    }

    private void scrollToChosen() {
        View on = chips.findViewWithTag(shownTag());
        if (on != null) chipScroll.smoothScrollTo(Math.max(0, on.getLeft() - Ui.dp(c, 24)), 0);
    }

    // ------------------------------------------------------------------ the body

    @NonNull
    private View visBody(@NonNull String lookId) {
        rowRefresh.clear();
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(c, 14), Ui.dp(c, 4), Ui.dp(c, 14), Ui.dp(c, 10));
        // A lyrics look shows the clip's transcript: say where the words come from while there are none.
        if (StudioWords.lookNeedsSongWords(VisLabSession.get(c).lookJson(lookId))) {
            TextView note = com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.note(c,
                    c.getString(R.string.vl_style_words_note));
            v.addView(note);
            rowRefresh.add(() -> note.setVisibility(host.hasTranscriptWords() ? View.GONE : View.VISIBLE));
        }
        if (brought != null) v.addView(brandTick());
        rowRefresh.add(PipDrawerTabs.addPropRow(c, v, valueProp(VisLabKeys.REACT, c.getString(R.string.vl_style_react), 0f, 2f,   // Reactivity; the row's label fits ~7 letters
                x -> Math.round(x * 100f) + "%"), rowHost));
        rowRefresh.add(PipDrawerTabs.addPropRow(c, v, valueProp(VisLabKeys.FADE, c.getString(R.string.vl_style_fade), 0f, 1f,
                x -> Math.round(x * 100f) + "%"), rowHost));
        // The look's own key knobs, look-wide (every layer's Brightness / Colour shift / size /
        // speeds together): what most looks need in a timeline, with the rest in VisLab.
        rowRefresh.add(PipDrawerTabs.addPropRow(c, v, valueProp(VisLabKeys.BRIGHT, c.getString(R.string.vl_style_bright), 0f, 2f,
                x -> Math.round(x * 100f) + "%"), rowHost));
        rowRefresh.add(PipDrawerTabs.addPropRow(c, v, valueProp(VisLabKeys.HUE, c.getString(R.string.vl_style_colour), 0f, 1f,
                x -> Math.round(x * 100f) + "%"), rowHost));
        rowRefresh.add(PipDrawerTabs.addPropRow(c, v, valueProp(VisLabKeys.SIZE, c.getString(R.string.vl_style_size), 0.25f, 2.5f,
                x -> Math.round(x * 100f) + "%"), rowHost));
        rowRefresh.add(PipDrawerTabs.addPropRow(c, v, valueProp(VisLabKeys.SPEED, c.getString(R.string.vl_style_speed), 0f, 3f,
                x -> Math.round(x * 100f) + "%"), rowHost));
        keyKnobRows(v, lookId);
        knobFollowRow(v, lookId);
        followRows(v, lookId);
        TextView edit = Ui.text(c, c.getString(R.string.vl_style_edit), 12f, Studio.INK, false, 600);
        edit.setGravity(Gravity.CENTER);
        edit.setMinHeight(Ui.dp(c, 36));
        edit.setPadding(Ui.dp(c, 16), Ui.dp(c, 8), Ui.dp(c, 16), Ui.dp(c, 8));
        edit.setBackground(Ui.round(Studio.RAISED, Ui.dp(c, 999)));
        Ui.label(edit, R.string.vl_style_edit_tip);
        edit.setOnClickListener(x -> host.openVisLab(lookId));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 8);
        lp.gravity = Gravity.START;
        v.addView(edit, lp);
        return v;
    }

    /** MusicScape's brand colours, or each look's own. */
    @NonNull
    private View brandTick() {
        android.widget.CheckBox t = new android.widget.CheckBox(c);
        t.setText(R.string.vl_style_brand);
        com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.styleCheck(t);
        Ui.label(t, R.string.vl_style_brand_tip);
        t.setOnClickListener(x -> {
            State before = snap();
            wf.setVisBrand(t.isChecked() ? brought : null);
            commit(c.getString(R.string.vl_style_brand), before);
        });
        rowRefresh.add(() -> t.setChecked(wf.getVisBrand() != null));
        return t;
    }

    /** This look's own three or four sliders ({@link KeyKnobs}): 100% is the look as made; each keys like the rest. */
    private void keyKnobRows(@NonNull LinearLayout v, @NonNull String lookId) {
        List<KeyKnobs.Pick> picks;
        try {
            com.google.gson.JsonObject look = com.google.gson.JsonParser
                    .parseString(VisLabSession.get(c).lookJson(lookId)).getAsJsonObject();
            picks = KeyKnobs.of(look, com.fadcam.vislab.VisLab.get(c).types());
        } catch (RuntimeException e) {
            return;
        }
        if (picks.isEmpty()) return;
        TextView head = Ui.text(c, c.getString(R.string.vl_style_knobs_head), 11f, Studio.INK_DIM, false, 600);
        head.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 2));
        Ui.label(head, R.string.vl_style_knobs_tip);
        v.addView(head);
        for (KeyKnobs.Pick pick : picks) {
            rowRefresh.add(PipDrawerTabs.addPropRow(c, v, valueProp(VisLabKeys.knobKey(pick.name), pick.label, 0f, 2f,
                    x -> Math.round(x * 100f) + "%"), rowHost));
        }
    }

    /**
     * W1-P007: "a knob follows an object", as in the FX drawers. One row for the whole tab (a row
     * under each of its six to ten knobs would bury them on a phone): the chip lists the knobs,
     * each with the objects and what of them to follow. Baked into ordinary keys on that knob over
     * the time both are on screen ({@link VisKnobFollow}), one undo step; the keys stay editable.
     */
    private void knobFollowRow(@NonNull LinearLayout v, @NonNull String lookId) {
        if (host.followSources().isEmpty()) return;
        final List<String[]> knobs = new ArrayList<>();   // {key, label}
        knobs.add(new String[]{VisLabKeys.REACT, c.getString(R.string.vl_style_react)});
        knobs.add(new String[]{VisLabKeys.FADE, c.getString(R.string.vl_style_fade)});
        knobs.add(new String[]{VisLabKeys.BRIGHT, c.getString(R.string.vl_style_bright)});
        knobs.add(new String[]{VisLabKeys.HUE, c.getString(R.string.vl_style_colour)});
        knobs.add(new String[]{VisLabKeys.SIZE, c.getString(R.string.vl_style_size)});
        knobs.add(new String[]{VisLabKeys.SPEED, c.getString(R.string.vl_style_speed)});
        try {
            com.google.gson.JsonObject look = com.google.gson.JsonParser
                    .parseString(VisLabSession.get(c).lookJson(lookId)).getAsJsonObject();
            for (KeyKnobs.Pick pick : KeyKnobs.of(look, com.fadcam.vislab.VisLab.get(c).types())) {
                knobs.add(new String[]{VisLabKeys.knobKey(pick.name), pick.label});
            }
        } catch (RuntimeException ignored) {
            // the look's own knobs are optional here; the six above always follow
        }
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 36));
        row.addView(Ui.text(c, c.getString(R.string.vl_style_knob_follow_head), 12f, Studio.INK, false, 500),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView pick = Ui.text(c, c.getString(R.string.fx_follow_pick), 11.5f, Studio.INK_DIM, false, 600);
        pick.setGravity(Gravity.CENTER);
        pick.setMinHeight(Ui.dp(c, 30));
        pick.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6));
        pick.setBackground(Ui.round(Studio.RAISED, Ui.dp(c, 999)));
        Ui.label(pick, R.string.vl_style_knob_follow_tip);
        pick.setOnClickListener(x -> pickKnobFollow(pick, knobs));
        row.addView(pick);
        v.addView(row);
    }

    private void pickKnobFollow(@NonNull View anchor, @NonNull List<String[]> knobs) {
        final List<com.fadcam.ui.faditor.tools.KnobFollow.Source> sources = host.followSources();
        final String[] words = {
                c.getString(R.string.fx_follow_across), c.getString(R.string.fx_follow_up),
                c.getString(R.string.fx_follow_size), c.getString(R.string.fx_follow_turn)};
        android.widget.PopupMenu menu = new android.widget.PopupMenu(c, anchor);
        for (int k = 0; k < knobs.size(); k++) {
            android.view.SubMenu sub = menu.getMenu().addSubMenu(knobs.get(k)[1]);
            for (int s = 0; s < sources.size(); s++) {
                for (int p = 0; p < words.length; p++) {
                    sub.add(0, (k * 64 + s) * 8 + p, s * 8 + p, sources.get(s).label + ": " + words[p]);
                }
            }
        }
        menu.setOnMenuItemClickListener(item -> {
            if (item.hasSubMenu()) return false;
            int id = item.getItemId();
            String[] knob = knobs.get(id / 8 / 64);
            com.fadcam.ui.faditor.tools.KnobFollow.Source src = sources.get((id / 8) % 64);
            int prop = id % 8;
            State before = snap();
            int n = VisKnobFollow.apply(wf.getVisKeys(), knob[0], VisLabKeys.minOf(knob[0]), VisLabKeys.maxOf(knob[0]),
                    src, prop, wf.getStartMs(), wf.getEndMs());
            com.fadcam.FLog.i("VisKnobFollow", knob[0] + " follows " + src.label + " " + com.fadcam.ui.faditor.tools.KnobFollow.PROPS[prop] + ": " + n);
            if (n == VisKnobFollow.APART) {
                JoyToast.warn(c, c.getString(R.string.vl_style_knob_follow_apart, src.label),
                        JoyToast.LENGTH_SHORT).show();
            } else if (n == VisKnobFollow.STILL) {
                JoyToast.warn(c, c.getString(R.string.fx_follow_still, src.label, words[prop]),
                        JoyToast.LENGTH_SHORT).show();
            } else {
                commit(c.getString(R.string.fx_follow_undo, knob[1], src.label), before);
            }
            return true;
        });
        menu.show();
    }

    /**
     * "Follows": each layer of the look can follow a Studio object (R8: animate a dummy and the
     * logo inside the look goes with it). One row per layer, its name and a pill naming what it
     * follows; tapping the pill lists the project's objects, dummies first. One undo step a pick.
     */
    private void followRows(@NonNull LinearLayout v, @NonNull String lookId) {
        com.google.gson.JsonArray layers;
        try {
            com.google.gson.JsonObject look = com.google.gson.JsonParser
                    .parseString(VisLabSession.get(c).lookJson(lookId)).getAsJsonObject();
            layers = look.getAsJsonArray("layers");
        } catch (RuntimeException e) {
            return;
        }
        if (layers == null || layers.size() == 0) return;
        TextView head = Ui.text(c, c.getString(R.string.vl_style_follow_head), 11f, Studio.INK_DIM, false, 600);
        head.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 2));
        v.addView(head);
        for (int i = 0; i < layers.size(); i++) {
            if (!layers.get(i).isJsonObject()) continue;
            com.google.gson.JsonObject L = layers.get(i).getAsJsonObject();
            String name = L.has("name") && L.get("name").isJsonPrimitive() ? L.get("name").getAsString()
                    : L.has("type") ? L.get("type").getAsString() : c.getString(R.string.vl_style_layer_n, i + 1);
            String key = WaveformOverlayInstance.visFollowKey(lookId, i);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(c, 36));
            row.addView(Ui.text(c, name, 12f, Studio.INK, false, 500),
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView pill = Ui.text(c, "", 11.5f, Studio.INK_DIM, false, 600);
            pill.setGravity(Gravity.CENTER);
            pill.setMinHeight(Ui.dp(c, 30));
            pill.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6));
            Ui.label(pill, c.getString(R.string.vl_style_follow_pick_tip, name));
            pill.setOnClickListener(x -> pickFollow(pill, key));
            row.addView(pill);
            // How it follows: snap onto the object (the default), or keep its place and move as
            // the object moves. Shown once the layer follows something.
            TextView how = Ui.text(c, "", 11.5f, Studio.INK_DIM, false, 600);
            how.setGravity(Gravity.CENTER);
            how.setMinHeight(Ui.dp(c, 30));
            how.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6));
            how.setBackground(Ui.round(Studio.RAISED, Ui.dp(c, 999)));
            Ui.label(how, c.getString(R.string.vl_style_how_tip, name));
            how.setOnClickListener(x -> toggleKeepPlace(key));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hlp.leftMargin = Ui.dp(c, 6);
            row.addView(how, hlp);
            v.addView(row);
            // What it copies, as Studio's link sheet: Position, Size, Rotation (all by default).
            LinearLayout copies = new LinearLayout(c);
            copies.setOrientation(LinearLayout.HORIZONTAL);
            copies.setGravity(Gravity.CENTER_VERTICAL);
            copies.setMinimumHeight(Ui.dp(c, 36));
            copies.setPadding(Ui.dp(c, 12), 0, 0, 0);
            copies.addView(Ui.text(c, c.getString(R.string.vl_style_copies), 11.5f, Studio.INK_DIM, false, 500),
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            final char[] parts = {VisFollow.POSITION, VisFollow.SIZE, VisFollow.ROTATION};
            final String[] partNames = {c.getString(R.string.vl_style_position), c.getString(R.string.vl_style_size),
                    c.getString(R.string.vl_style_rotation)};
            final int[] partTips = {R.string.vl_style_copy_position_tip, R.string.vl_style_copy_size_tip,
                    R.string.vl_style_copy_rotation_tip};
            final TextView[] partChips = new TextView[parts.length];
            for (int p = 0; p < parts.length; p++) {
                final char part = parts[p];
                TextView chip = Ui.text(c, partNames[p], 11.5f, Studio.INK_DIM, false, 600);
                chip.setGravity(Gravity.CENTER);
                chip.setMinHeight(Ui.dp(c, 30));
                chip.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6));
                Ui.label(chip, c.getString(partTips[p], name));
                chip.setOnClickListener(x -> toggleFollowPart(key, part));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                clp.leftMargin = Ui.dp(c, 6);
                copies.addView(chip, clp);
                partChips[p] = chip;
            }
            v.addView(copies);
            Runnable show = () -> {
                String id = wf.getVisFollow().get(key);
                boolean on = id != null;
                pill.setText(on ? nameOf(id) : c.getString(R.string.vl_style_nothing));
                pill.setBackground(Ui.round(on ? Studio.ARMED : Studio.RAISED, Ui.dp(c, 999)));
                pill.setTextColor(on ? Studio.GROUND : Studio.INK_DIM);
                how.setVisibility(on ? View.VISIBLE : View.GONE);
                how.setText(wf.getVisFollowBase().containsKey(key) ? c.getString(R.string.vl_style_keeps_place) : c.getString(R.string.vl_style_snaps));
                copies.setVisibility(on ? View.VISIBLE : View.GONE);
                String has = wf.getVisFollowParts().get(key);
                for (int p = 0; p < parts.length; p++) {
                    boolean copied = VisFollow.copies(has, parts[p]);
                    partChips[p].setBackground(Ui.round(copied ? Studio.ARMED : Studio.RAISED, Ui.dp(c, 999)));
                    partChips[p].setTextColor(copied ? Studio.GROUND : Studio.INK_DIM);
                }
            };
            show.run();
            rowRefresh.add(show);
            // R9: a picture layer (a picture or a video clip) can show a Studio item instead.
            String type = L.has("type") ? L.get("type").getAsString() : "";
            if ("image".equals(type) || "video".equals(type)) {
                showRow(v, name, key);
            }
        }
    }

    /** "Shows": which picture a look's picture layer shows (its own, or a Studio item). */
    private void showRow(@NonNull LinearLayout v, @NonNull String layerName, @NonNull String key) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 36));
        row.setPadding(Ui.dp(c, 12), 0, 0, 0);
        row.addView(Ui.text(c, c.getString(R.string.vl_style_shows), 11.5f, Studio.INK_DIM, false, 500),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView pill = Ui.text(c, "", 11.5f, Studio.INK_DIM, false, 600);
        pill.setGravity(Gravity.CENTER);
        pill.setMinHeight(Ui.dp(c, 30));
        pill.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6));
        Ui.label(pill, c.getString(R.string.vl_style_show_tip, layerName));
        pill.setOnClickListener(x -> pickShow(pill, key));
        row.addView(pill);
        v.addView(row);
        Runnable show = () -> {
            String id = wf.getVisShow().get(key);
            boolean on = id != null;
            pill.setText(on ? nameOfShown(id) : c.getString(R.string.vl_style_own_picture));
            pill.setBackground(Ui.round(on ? Studio.ARMED : Studio.RAISED, Ui.dp(c, 999)));
            pill.setTextColor(on ? Studio.GROUND : Studio.INK_DIM);
        };
        show.run();
        rowRefresh.add(show);
    }

    private void pickShow(@NonNull View anchor, @NonNull String key) {
        List<String[]> items = host.showables();
        android.widget.PopupMenu menu = new android.widget.PopupMenu(c, anchor);
        menu.getMenu().add(0, 0, 0, c.getString(R.string.vl_style_own_picture));
        for (int i = 0; i < items.size(); i++) menu.getMenu().add(0, i + 1, i + 1, items.get(i)[1]);
        if (items.isEmpty()) {
            menu.getMenu().add(0, -1, 1, c.getString(R.string.vl_style_no_showables)).setEnabled(false);
        }
        menu.setOnMenuItemClickListener(item -> {
            int at = item.getItemId();
            if (at < 0) return true;
            State before = snap();
            if (at == 0) {
                wf.getVisShow().remove(key);
                wf.getVisShowRefs().remove(key);
            } else {
                String id = items.get(at - 1)[0];
                wf.getVisShow().put(key, id);
                Object shown = host.showable(id);
                if (shown != null) wf.getVisShowRefs().put(key, shown);
            }
            commit(c.getString(at == 0 ? R.string.vl_style_undo_own_picture : R.string.vl_style_undo_studio_item), before);
            return true;
        });
        menu.show();
    }

    /** A shown item's name in the "shows" pill (R9). */
    @NonNull
    private String nameOfShown(@NonNull String id) {
        for (String[] f : host.showables()) if (f[0].equals(id)) return f[1];
        return c.getString(R.string.vl_style_gone);
    }

    @NonNull
    private String nameOf(@NonNull String id) {
        for (String[] f : host.followables()) if (f[0].equals(id)) return f[1];
        return c.getString(R.string.vl_style_gone);
    }

    /** Switch a follow between snapping onto its object and keeping its place (one undo step). */
    private void toggleKeepPlace(@NonNull String key) {
        String id = wf.getVisFollow().get(key);
        if (id == null) return;
        State before = snap();
        boolean keep = !wf.getVisFollowBase().containsKey(key);
        if (keep) {
            com.fadcam.ui.faditor.model.LinkPose p = host.followable(id);
            if (p == null) return;
            // Its pose now is where "no movement" starts.
            wf.getVisFollowBase().put(key, VisFollow.capture(p, host.playheadMs()));
        } else {
            wf.getVisFollowBase().remove(key);
        }
        commit(c.getString(keep ? R.string.vl_style_undo_keep_place : R.string.vl_style_undo_snap), before);
    }

    /**
     * Switch whether a follow copies the object's position, size or rotation (one undo step). The
     * last one stays on: a follow that copies nothing is stopped with "Nothing" instead.
     */
    private void toggleFollowPart(@NonNull String key, char part) {
        if (!wf.getVisFollow().containsKey(key)) return;
        String parts = VisFollow.toggled(wf.getVisFollowParts().get(key), part);
        if (parts != null && parts.isEmpty()) {
            JoyToast.selectFirst(c, c.getString(R.string.vl_style_copies_one),
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        State before = snap();
        if (parts == null) wf.getVisFollowParts().remove(key);
        else wf.getVisFollowParts().put(key, parts);
        commit(c.getString(VisFollow.copies(parts, part) ? R.string.vl_style_undo_copy : R.string.vl_style_undo_stop_copy), before);
    }

    private void pickFollow(@NonNull View anchor, @NonNull String key) {
        List<String[]> all = host.followables();
        android.widget.PopupMenu menu = new android.widget.PopupMenu(c, anchor);
        menu.getMenu().add(0, 0, 0, c.getString(R.string.vl_style_nothing));
        for (int i = 0; i < all.size(); i++) menu.getMenu().add(0, i + 1, i + 1, all.get(i)[1]);
        if (all.isEmpty()) {
            menu.getMenu().add(0, -1, 1, c.getString(R.string.vl_style_no_objects)).setEnabled(false);
        }
        menu.setOnMenuItemClickListener(item -> {
            int at = item.getItemId();
            if (at < 0) return true;
            State before = snap();
            if (at == 0) {
                wf.getVisFollow().remove(key);
                wf.getVisFollowRefs().remove(key);
                wf.getVisFollowBase().remove(key);
                wf.getVisFollowParts().remove(key);
            } else {
                String id = all.get(at - 1)[0];
                wf.getVisFollow().put(key, id);
                com.fadcam.ui.faditor.model.LinkPose p = host.followable(id);
                if (p != null && p != wf) wf.getVisFollowRefs().put(key, p);
                else wf.getVisFollowRefs().remove(key);
                // A follow that keeps its place starts again from the new object's pose now.
                if (wf.getVisFollowBase().containsKey(key)) {
                    if (p != null && p != wf) wf.getVisFollowBase().put(key, VisFollow.capture(p, host.playheadMs()));
                    else wf.getVisFollowBase().remove(key);
                }
            }
            commit(c.getString(at == 0 ? R.string.vl_style_undo_stop_follow : R.string.vl_style_undo_follow), before);
            return true;
        });
        menu.show();
    }

    /** Reactivity or Fade as a keyframable row: a key at the playhead once its track has keys. */
    @NonNull
    private ObjectMenuSheet.Prop valueProp(@NonNull String key, @NonNull String label, float min, float max,
                                           @NonNull ObjectMenuSheet.ValueFormat fmt) {
        VisLabKeys k = wf.getVisKeys();
        ObjectMenuSheet.Getter get = ms -> wf.visValueAt(key, ms);
        return new ObjectMenuSheet.Prop(key, label, min, max, fmt, get,
                (v, ms) -> {
                    KeyframeTrack tr = k.keys().get(key);
                    if (tr != null && !tr.isEmpty()) tr.put(local(ms), v, Easing.EASE_IN_OUT);
                    else k.set(key, v);
                    host.changed();
                },
                ms -> nearKey(k.keys().get(key), local(ms)) != null,
                () -> {
                    State before = snap();
                    long ph = host.playheadMs();
                    k.keys().getOrCreate(key).put(local(ph), get.at(ph), Easing.EASE_IN_OUT);
                    commit(c.getString(R.string.studio_label_add_keyframe), before);
                },
                () -> jump(times(k.keys().get(key)), false),
                () -> jump(times(k.keys().get(key)), true),
                () -> {
                    Long at = nearKey(k.keys().get(key), local(host.playheadMs()));
                    if (at == null) return;
                    State before = snap();
                    k.keys().removeKey(key, at);
                    commit(c.getString(R.string.studio_label_delete_keyframe), before);
                },
                () -> {
                    KeyframeTrack tr = k.keys().get(key);
                    return tr != null && !tr.isEmpty();
                },
                ms -> {
                    Keyframe owner = owner(k.keys().get(key), local(ms));
                    return owner != null ? owner.easing : null;
                },
                (e, ms) -> {
                    Keyframe owner = owner(k.keys().get(key), local(ms));
                    if (owner == null) return;
                    State before = snap();
                    owner.easing = e;
                    commit(c.getString(R.string.studio_label_ease_curve), before);
                });
    }

    private final PipDrawerTabs.Host rowHost = new PipDrawerTabs.Host() {
        @Nullable private State editBefore;

        @Override public long playheadMs() { return host.playheadMs(); }
        @Override public void onChanged() { host.changed(); }
        @Override public void pickColorFromPreview(@NonNull PipDrawerTabs.ColorPicked cb) { cb.onPicked(null); }
        @Override public boolean canPickColor() { return false; }
        @Override public void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo) {
            host.recordUndo(label, redo, undo);
        }
        @Override public void beginEdit() { editBefore = snap(); }
        @Override public void endEdit(@NonNull String label) {
            if (editBefore != null) commit(label, editBefore);
            editBefore = null;
        }
    };

    // ------------------------------------------------------------------ state

    /** Re-read everything at the playhead: chips, the look's diamond, the body and its rows. */
    private void refresh() {
        String tag = shownTag();
        if (!tag.equals(chipFor)) {   // the playhead re-reads this often: restyle only on a change
            chipFor = tag;
            for (int i = 0; i < chips.getChildCount(); i++) {
                View v = chips.getChildAt(i);
                boolean on = tag.equals(v.getTag());
                TextView word = v.findViewWithTag(WORD);
                boolean hasStill = v instanceof android.view.ViewGroup && ((android.view.ViewGroup) v).getChildCount() > 1;
                // a still chip: a cyan ring round the picture; the word chip (Classic): filled cyan, as before
                v.setBackground(Ui.round(on ? Studio.ARMED : (hasStill ? 0 : Studio.RAISED), Ui.dp(c, 8)));
                if (word != null) word.setTextColor(hasStill ? (on ? 0xFFFFFFFF : 0xFFE4E4E7)
                        : (on ? Studio.GROUND : Studio.INK_DIM));
            }
        }
        if (!java.util.Objects.equals(stillsIn, wf.getVisBrand())) {
            stillsIn = wf.getVisBrand();
            if (stillsIn != null) brought = stillsIn;
            for (Map.Entry<String, android.widget.ImageView> e : stills.entrySet()) {
                String json = LooksCarried.worn(wf, VisLabSession.get(c).lookJson(e.getKey()));
                if (json != null) LookStripPictures.show(c, json, e.getValue(), STILL_W, STILL_H);
            }
        }
        lookDiamond.refresh(host.playheadMs());
        if (!tag.equals(bodyFor)) {
            bodyFor = tag;
            body.removeAllViews();
            if (tag.isEmpty()) {
                rowRefresh.clear();
                body.addView(host.classicRolodex());
            } else {
                body.addView(visBody(tag));
            }
        }
        for (Runnable r : rowRefresh) r.run();
    }

    /** The chip tag of the look at the playhead: a look id, or "" for Classic. */
    @NonNull
    private String shownTag() {
        String id = wf.visLookAt(host.playheadMs());
        return id == null ? VisLabKeys.CLASSIC : id;
    }

    private static final class State {
        @Nullable final String look, brand;
        @NonNull final VisLabKeys keys;
        /**
         * Which look layers follow which object (R8) and from which pose those that keep their
         * place, what each copies, and which show a Studio item (R9).
         */
        @NonNull final java.util.TreeMap<String, String> follow, followBase, followParts, show;

        State(@Nullable String look, @Nullable String brand, @NonNull VisLabKeys keys, @NonNull java.util.TreeMap<String, String> follow,
              @NonNull java.util.TreeMap<String, String> followBase,
              @NonNull java.util.TreeMap<String, String> followParts,
              @NonNull java.util.TreeMap<String, String> show) {
            this.look = look;
            this.brand = brand;
            this.keys = keys;
            this.follow = follow;
            this.followBase = followBase;
            this.followParts = followParts;
            this.show = show;
        }

        boolean same(@NonNull State o) {
            return (look == null ? o.look == null : look.equals(o.look)) && java.util.Objects.equals(brand, o.brand) && keys.equals(o.keys)
                    && follow.equals(o.follow) && followBase.equals(o.followBase)
                    && followParts.equals(o.followParts) && show.equals(o.show);
        }
    }

    @NonNull
    private State snap() {
        return new State(wf.getVisLook(), wf.getVisBrand(), wf.getVisKeys().copy(), new java.util.TreeMap<>(wf.getVisFollow()),
                new java.util.TreeMap<>(wf.getVisFollowBase()), new java.util.TreeMap<>(wf.getVisFollowParts()),
                new java.util.TreeMap<>(wf.getVisShow()));
    }

    private void restore(@NonNull State s) {
        wf.setVisLook(s.look);
        wf.setVisBrand(s.brand);
        wf.getVisKeys().copyFrom(s.keys);
        wf.getVisFollow().clear();
        wf.getVisFollow().putAll(s.follow);
        wf.getVisFollowBase().clear();
        wf.getVisFollowBase().putAll(s.followBase);
        wf.getVisFollowParts().clear();
        wf.getVisFollowParts().putAll(s.followParts);
        wf.getVisFollowRefs().clear();
        for (Map.Entry<String, String> e : s.follow.entrySet()) {
            com.fadcam.ui.faditor.model.LinkPose p = host.followable(e.getValue());
            if (p != null && p != wf) wf.getVisFollowRefs().put(e.getKey(), p);
        }
        wf.getVisShow().clear();
        wf.getVisShow().putAll(s.show);
        wf.getVisShowRefs().clear();
        for (Map.Entry<String, String> e : s.show.entrySet()) {
            Object shown = host.showable(e.getValue());
            if (shown != null) wf.getVisShowRefs().put(e.getKey(), shown);
        }
        host.changed();
        refresh();
    }

    /** One undo step from {@code before} to now (nothing when nothing changed). */
    private void commit(@NonNull String label, @NonNull State before) {
        State after = snap();
        if (before.same(after)) return;
        host.recordUndo(label, () -> restore(after), () -> restore(before));
        host.changed();
        refresh();
    }

    // ------------------------------------------------------------------ time

    private long local(long timelineMs) {
        return Math.max(0L, timelineMs - wf.getStartMs());
    }

    @Nullable
    private static Long near(@NonNull Map<Long, String> keys, long local) {
        for (Long t : keys.keySet()) if (Math.abs(t - local) <= ON_KEY_MS) return t;
        return null;
    }

    @Nullable
    private static Long nearKey(@Nullable KeyframeTrack tr, long local) {
        if (tr == null) return null;
        for (Keyframe k : tr.keyframes) if (Math.abs(k.timeMs - local) <= ON_KEY_MS) return k.timeMs;
        return null;
    }

    /** The key whose segment holds {@code local} (the last at or before it). */
    @Nullable
    private static Keyframe owner(@Nullable KeyframeTrack tr, long local) {
        if (tr == null) return null;
        Keyframe owner = null;
        for (Keyframe k : tr.keyframes) {
            if (k.timeMs <= local) owner = k;
            else break;
        }
        return owner;
    }

    @NonNull
    private static List<Long> times(@Nullable KeyframeTrack tr) {
        List<Long> out = new ArrayList<>();
        if (tr != null) for (Keyframe k : tr.keyframes) out.add(k.timeMs);
        return out;
    }

    /** Move the playhead to the previous or next key (item-local times). */
    private void jump(@NonNull List<Long> keys, boolean forward) {
        long local = local(host.playheadMs());
        Long best = null;
        for (long t : keys) {
            if (forward ? t > local + ON_KEY_MS : t < local - ON_KEY_MS) {
                if (best == null || (forward ? t < best : t > best)) best = t;
            }
        }
        if (best != null) host.seek(wf.getStartMs() + best);
    }
}
