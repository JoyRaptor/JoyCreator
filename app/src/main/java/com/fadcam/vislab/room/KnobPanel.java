package com.fadcam.vislab.room;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import com.fadcam.R;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.motion.Motion;
import com.fadcam.vislab.audio.Signals;
import com.fadcam.vislab.model.VisKnob;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The VisLab editor, built entirely from the knob registry (types.json), so a new primitive
 * shows up here with no UI code. Tabs: Layers (the stack and the chosen layer's knobs),
 * Finish, Echo and Colours. Every knob has a ♪ that makes it follow a part of the music.
 * Choices are fully rounded pills (the drawer rule); the tabs use the room's slant row.
 */
final class KnobPanel extends LinearLayout {

    interface Host {
        @Nullable VisScene scene();

        /** The look's tree is about to change by hand: one undo step per gesture. */
        void beginEdit(@NonNull String what);

        /** The look's tree changed. */
        void edited();

        /** Playing and not silent: the music-only knobs only show anything then. */
        boolean hearingMusic();

        /** Step back / forward. Returns false when there is nothing to step to. */
        boolean undo();

        boolean redo();

        /** Brand lock: re-colour every look with these stops, or null to stop. */
        void brand(@Nullable String[] stops);

        /** The brand colours every look is in now, or null (each look's own). */
        @Nullable String[] brandNow();

        /** Let the person choose a picture for this image layer (a logo, album art). */
        void pickPicture(@NonNull JsonObject layer);

        /** Let the person choose one of their videos to play in this image layer (R12). */
        default void pickVideo(@NonNull JsonObject layer) {
            pickPicture(layer);
        }

        /** Choose a TextLab look and type the words this picture layer shows in it (T15). */
        default void pickWordsLook(@NonNull JsonObject layer) {
        }

        /** The TextLab look's own sliders and colours for the words this picture layer shows (TX-02). */
        default void wordsLookSliders(@NonNull JsonObject layer) {
        }

        /** Let the person choose which Sprite Lab sheet this Sprite layer plays. */
        void pickSheet(@NonNull JsonObject layer);

        // This look's own actions: the footer under every tab.

        /** Where the look's file is in the Joy Creator folder, or null before its first write. */
        @Nullable String lookFile();

        boolean lookIsBuiltIn();

        /** A built-in look changed from its factory version (Revert to default has work to do). */
        boolean lookIsCustomised();

        /** FX1-c: this look into a Studio project (Joybot asks which). */
        void useInStudio();

        void duplicateLook();

        void renameLook();

        /** Asks first: it replaces every change made to the look. */
        void revertLook();

        /** Asks first; undo brings it back. Only the person's own looks. */
        void deleteLook();

        /** Every look in the room, for the parts shelf (each layer of each look is a part). */
        @NonNull java.util.List<VisScene> allLooks();

        /** The person's own saved parts, newest first. */
        @NonNull java.util.List<com.fadcam.vislab.model.VisPart> myParts();

        /** Ask for a name and save this layer as one of the person's parts. */
        void saveLayerAsPart(@NonNull JsonObject layer);

        /** The wide window's layout switches in the drawer's head (TAB-1): beside / along the bottom. */
        void toggleBeside();

        /** Beside only: the editing desk or the tall column. */
        void toggleColumn();

        /** The drawer's one place button (owner 12-11): move it to {@code to}. */
        void moveDrawerTo(@NonNull com.fadcam.ui.faditor.tools.DrawerSpot to);

        /** Parts that came in Joy packs, each with its pack's name (PACK-1). */
        @NonNull
        default java.util.List<PackLooks.Part> packParts() {
            return java.util.Collections.emptyList();
        }
    }

    private static final String[][] PALETTES = {
            {"Neon", "#00F0FF", "#3D5AFE", "#B517FF", "#FF2BD6", "#FF7A1A"},
            {"Aurora", "#23F0C7", "#2AC9A0", "#5B8CFF", "#9B5CFF", "#E0AAFF"},
            {"Sunset", "#FFE66D", "#FF9A3C", "#FF2E63", "#B4166B", "#5B1FA8"},
            {"Ember", "#FFF3B0", "#FFBA08", "#F48C06", "#DC2F02", "#6A040F"},
            {"Ice", "#F0F9FF", "#7DD3FC", "#0EA5E9", "#2563EB", "#312E81"},
            {"Toxic", "#F5FFDD", "#CCFF00", "#39FF14", "#00C853", "#00695C"},
            {"Vapor", "#FF71CE", "#B967FF", "#01CDFE", "#05FFA1", "#FFFB96"},
            {"Gold", "#FFF6E0", "#F2D49B", "#D4A256", "#A67C52", "#5C4033"},
            {"Mono", "#FFFFFF", "#D4D4D8", "#A1A1AA", "#71717A", "#3F3F46"},
            {"Joy", "#35F6BF", "#97FE8B", "#FAA03D", "#FF008C", "#CC27FF"},
            {"Ocean", "#E9D8A6", "#94D2BD", "#0A9396", "#005F73", "#2B2D84"},
            {"Rose", "#FFE4EC", "#F48FB1", "#EC407A", "#C2185B", "#6A1B4D"},
            {"Spectrum", "#FF2D55", "#FF9500", "#FFE600", "#34C759", "#5AC8FA"},
    };

    private final VisTypes types;
    private final Host host;
    private final SlantRow tabs;
    private final LinearLayout body;
    /** The head's second line while the drawer stands beside the look: too narrow for everything on one. */
    private final LinearLayout head, actions;
    private final PlaceButtons places;
    private int tab;
    private int selLayer;
    /** "+ Add a layer" is open (kept over a rebuild; closed again once a layer is added). */
    private boolean addOpen;
    @Nullable private LinearLayout footer;

    private String musicHint() {
        return getContext().getString(R.string.vl_knob_music_hint);
    }
    /** How faint a music-only row is while nothing plays. */
    private static final float QUIET = 0.55f;
    /** The music-only rows now on show, and whether the sound they need is there. */
    private final List<View> musicRows = new ArrayList<>();
    private boolean hearing = true;
    private final Runnable musicPoll = new Runnable() {
        @Override
        public void run() {
            refreshMusicDim();
            postDelayed(this, 1000);   // once a second is plenty: no per-frame work
        }
    };

    KnobPanel(@NonNull Context c, @NonNull VisTypes types, @NonNull Host host) {
        super(c);
        this.types = types;
        this.host = host;
        setOrientation(VERTICAL);
        setBackground(Ui.topRounded(Ui.DRAWER, Ui.dp(c, 16)));
        int pad = Ui.dp(c, 14);
        setPadding(pad, Ui.dp(c, 10), pad, 0);
        tabs = new SlantRow(c, Ui.VIZ_A, Ui.VIZ_B);
        tabs.add("layers", c.getString(R.string.vl_knob_tab_layers), c.getString(R.string.vl_knob_tab_layers_tip));
        tabs.add("auto_awesome", c.getString(R.string.vl_knob_tab_finish), c.getString(R.string.vl_knob_tab_finish_tip));
        tabs.add("blur_on", c.getString(R.string.vl_knob_tab_echo), c.getString(R.string.vl_knob_tab_echo_tip));
        tabs.add("palette", c.getString(R.string.vl_knob_tab_colours), c.getString(R.string.vl_knob_tab_colours_tip));
        tabs.setSelected(0);
        tabs.setOnPick(i -> {
            tab = i;
            rebuild();
        });
        head = new LinearLayout(c);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tabs, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        actions = new LinearLayout(c);
        actions.setOrientation(HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        places = new PlaceButtons(c, host::moveDrawerTo);
        actions.addView(places);
        actions.addView(iconButton(c, "undo", Studio.INK_DIM, c.getString(R.string.vl_knob_undo), v -> {
            if (host.undo()) rebuild();
        }));
        actions.addView(iconButton(c, "redo", Studio.INK_DIM, c.getString(R.string.vl_knob_redo), v -> {
            if (host.redo()) rebuild();
        }));
        head.addView(actions, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(head, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(c);
        body.setOrientation(VERTICAL);
        body.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 28));
        scroll.addView(body);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
    }

    /**
     * How the drawer stands now (TAB-1): the switches show on a wide window, and beside the look (a 360 dp column)
     * they and undo / redo take their own line over the tabs.
     */
    void setPlace(boolean wide, boolean beside, boolean column) {
        places.show(wide, beside, column);
        boolean own = actions.getParent() == this;
        if (beside == own) return;
        ((android.view.ViewGroup) actions.getParent()).removeView(actions);
        if (beside) addView(actions, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        else head.addView(actions, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postDelayed(musicPoll, 1000);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(musicPoll);
        super.onDetachedFromWindow();
    }

    /**
     * Music-only knobs (types.json "music") do nothing without sound: dim their rows while the
     * look is paused or the sound is silent. Called about once a second and on pause / play.
     */
    void refreshMusicDim() {
        boolean now = host.hearingMusic();
        if (now == hearing) return;
        hearing = now;
        for (View r : musicRows) {
            if (isShown()) r.animate().alpha(now ? 1f : QUIET).setDuration(250).start();
            else r.setAlpha(now ? 1f : QUIET);
        }
    }

    void rebuild() {
        body.removeAllViews();
        musicRows.clear();
        hearing = host.hearingMusic();
        VisScene s = host.scene();
        if (s == null) return;
        if (tab == 0) buildLayers(s);
        else if (tab == 1) buildKnobs(types.post, block(s.json(), "post"));
        else if (tab == 2) buildEcho(s);
        else buildColours(s);
        buildFooter();
    }

    /**
     * Under every tab: copy, rename, and the way back (the owner's supplies ruling: "Revert to
     * default" near the bottom, with a warning), plus where the look's file lives.
     */
    private void buildFooter() {
        footer = new LinearLayout(getContext());
        footer.setOrientation(VERTICAL);
        body.addView(footer);
        fillFooter();
    }

    /** After an edit: Revert appears once the look differs from its factory version. */
    void refreshFooter() {
        if (footer != null && footer.getParent() == body) fillFooter();
    }

    private void fillFooter() {
        Context c = getContext();
        LinearLayout body = footer;
        body.removeAllViews();
        body.addView(section(c, c.getString(R.string.vl_knob_this_look)));
        WrapLayout w = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
        w.addView(footerPill(c, c.getString(R.string.room_send_use_in_studio), c.getString(R.string.room_send_use_in_studio_tip), host::useInStudio));
        w.addView(footerPill(c, c.getString(R.string.vl_knob_duplicate), c.getString(R.string.vl_knob_duplicate_tip), host::duplicateLook));
        w.addView(footerPill(c, c.getString(R.string.vl_knob_rename), c.getString(R.string.vl_knob_rename_tip), host::renameLook));
        if (!host.lookIsBuiltIn()) {
            w.addView(footerPill(c, c.getString(R.string.vl_knob_delete), c.getString(R.string.vl_knob_delete_tip), host::deleteLook));
        } else if (host.lookIsCustomised()) {
            w.addView(footerPill(c, c.getString(R.string.vl_knob_revert), c.getString(R.string.vl_knob_revert_tip), host::revertLook));
        }
        body.addView(w);
        String f = host.lookFile();
        TextView where = Ui.text(c, f != null ? c.getString(R.string.vl_knob_kept_as, f)
                : c.getString(R.string.vl_knob_kept_soon), 10.5f, Studio.INK_FAINT, false, 400);
        where.setPadding(0, Ui.dp(c, 8), 0, 0);
        body.addView(where);
    }

    @NonNull
    private TextView footerPill(@NonNull Context c, @NonNull String text, @NonNull String hover, @NonNull Runnable run) {
        TextView p = pill(c, text, false);
        Ui.label(p, hover);
        p.setOnClickListener(v -> {
            Motion.press(v);
            run.run();
        });
        return p;
    }

    void resetSelection() {
        selLayer = 0;
    }

    /** Open on the Layers tab (a new look starts there, with "+ Add a layer" open). */
    void showLayers() {
        tab = 0;
        tabs.setSelected(0);
    }

    // ------------------------------------------------------------------ tabs

    private void buildLayers(@NonNull VisScene s) {
        Context c = getContext();
        JsonArray layers = s.layers();
        if (selLayer >= layers.size()) selLayer = Math.max(0, layers.size() - 1);
        for (int i = 0; i < layers.size(); i++) {
            if (!layers.get(i).isJsonObject()) continue;
            body.addView(layerRow(s, layers.get(i).getAsJsonObject(), i));
        }
        TextView add = pill(c, c.getString(R.string.vl_knob_add_layer), false);
        Ui.label(add, R.string.vl_knob_add_layer_tip);
        LinearLayout addBox = new LinearLayout(c);
        addBox.setOrientation(VERTICAL);
        // An empty look: the parts are the point. Stays open over a rebuild (a pack element just turned on).
        addBox.setVisibility(layers.size() == 0 || addOpen ? VISIBLE : GONE);
        add.setOnClickListener(v -> {
            Motion.press(v);
            addOpen = addBox.getVisibility() != VISIBLE;
            addBox.setVisibility(addOpen ? VISIBLE : GONE);
        });
        LayoutParams alp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(c, 6);
        body.addView(add, alp);
        myParts(c, s, addBox);
        packParts(c, s, addBox);
        PackElementShelf.fill(c, addBox, new PackElementShelf.Actions() {
            @Override
            public void add(@NonNull com.fadcam.vislab.packs.PackElement e) {
                addLayer(s, e.type, e.packName);
            }

            @Override
            public void switched() {
                s.touch();   // a layer that names it draws (or stops) now, not at the next edit
                rebuild();
            }
        });
        partsFromLooks(c, s, addBox);
        for (VisTypes.Family fam : types.families) {
            addBox.addView(section(c, fam.label));
            WrapLayout w = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
            for (VisType t : types.types.values()) {
                if (!t.family.equals(fam.id)) continue;
                TextView p = pill(c, t.label, false);
                Ui.label(p, t.about);
                p.setOnClickListener(v -> {
                    Motion.press(v);
                    addLayer(s, t, null);
                });
                w.addView(p);
            }
            addBox.addView(w);
        }
        body.addView(addBox);
        if (layers.size() == 0 || !layers.get(selLayer).isJsonObject()) return;
        JsonObject L = layers.get(selLayer).getAsJsonObject();
        VisType t = types.type(str(L, "type"));
        if (t == null) {
            PackElementShelf.needs(c, body, L);   // a pack element that is off or not installed: say which pack
            return;
        }
        body.addView(section(c, c.getString(R.string.vl_knob_layer_section, name(L, t))));
        TextView save = pill(c, c.getString(R.string.vl_room_part_title), false);
        Ui.label(save, R.string.vl_knob_save_part_tip);
        save.setOnClickListener(v -> {
            Motion.press(v);
            host.saveLayerAsPart(L);
        });
        LayoutParams slp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = Ui.dp(c, 4);
        body.addView(save, slp);
        // The controls every layer has (types.json "layer"): Opacity, Reactivity, Softness here,
        // the Place group after the layer's own knobs.
        VisKnob add2 = new VisKnob("add", c.getString(R.string.vl_knob_light_paint), -1, 0, 1, 1, 0, false, false, null, null);
        for (VisKnob k : types.layer.knobs) if (k.group == null) body.addView(knobRow(c, k, L));
        body.addView(knobRow(c, add2, L));
        body.addView(toggleRow(c, c.getString(R.string.vl_knob_under_echo), !(L.has("echo") && L.get("echo").isJsonPrimitive() && !L.get("echo").getAsBoolean()),
                c.getString(R.string.vl_knob_under_echo_tip), on -> {
                    host.beginEdit("Under echo");
                    L.addProperty("echo", on);
                    host.edited();
                }));
        if (VisType.DRAW_WORDS.equals(t.draw)) {
            yourWords(c, L);
            wordsFont(c, L);
        }
        layerColours(c, s, L);
        if (VisType.DRAW_IMAGE.equals(t.draw)) pictureRow(c, t, L);
        // Particles born off a picture (TX-i): the same picture row as a Logo layer, once that choice is made.
        if (VisType.DRAW_PARTICLES.equals(t.draw) && bornFromPicture(t, L)) pictureRow(c, t, L);
        if (VisType.DRAW_SPRITE.equals(t.draw) || spriteParticles(t, L)) spriteSheet(c, L);
        buildKnobs(t, knobsOf(L));
        String group = null;
        for (VisKnob k : types.layer.knobs) {
            if (k.group == null) continue;
            if (!k.group.equals(group)) {
                body.addView(section(c, k.group));
                group = k.group;
            }
            body.addView(knobRow(c, k, L));
        }
    }

    /** A fresh layer of this type at the top; {@code pack}: the pack it came from, kept so a look can say what it needs. */
    private void addLayer(@NonNull VisScene s, @NonNull VisType t, @Nullable String pack) {
        host.beginEdit("Add " + t.label);
        JsonObject lo = new JsonObject();
        lo.addProperty("type", t.id);
        lo.addProperty("name", t.label);
        if (pack != null) lo.addProperty(PackElementShelf.PACK_KEY, pack);
        lo.add("p", new JsonObject());
        s.layers().add(lo);
        selLayer = s.layers().size() - 1;
        addOpen = false;
        host.edited();
        rebuild();
    }

    private void buildEcho(@NonNull VisScene s) {
        Context c = getContext();
        JsonObject echo = s.json().has("echo") && s.json().get("echo").isJsonObject() ? s.json().getAsJsonObject("echo") : null;
        boolean on = s.echoOn() != null;
        body.addView(toggleRow(c, c.getString(R.string.vl_knob_tab_echo), on, c.getString(R.string.vl_knob_echo_tip), v -> {
            host.beginEdit("Echo");
            JsonObject e = s.json().has("echo") && s.json().get("echo").isJsonObject() ? s.json().getAsJsonObject("echo") : new JsonObject();
            e.addProperty("on", v);
            if (!e.has("p")) e.add("p", new JsonObject());
            s.json().add("echo", e);
            host.edited();
            rebuild();
        }));
        TextView about = Ui.text(c, types.echo.about, 11.5f, Studio.INK_FAINT, false, 400);
        about.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
        body.addView(about);
        if (on && echo != null) buildKnobs(types.echo, block(s.json(), "echo"));
    }

    private void buildColours(@NonNull VisScene s) {
        Context c = getContext();
        body.addView(section(c, c.getString(R.string.vl_knob_palette_section)));
        WrapLayout w = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
        for (String[] p : PALETTES) {
            View chip = paletteChip(c, p, false);
            Ui.label(chip, c.getString(R.string.vl_knob_palette_use_tip, p[0]));
            chip.setOnClickListener(v -> {
                Motion.press(v);
                host.beginEdit("Palette " + p[0]);
                JsonArray a = new JsonArray();
                for (int i = 1; i < p.length; i++) a.add(p[i]);
                s.json().add("palette", a);
                host.edited();
            });
            w.addView(chip);
        }
        body.addView(w);
        body.addView(section(c, c.getString(R.string.vl_knob_brand_section)));
        WrapLayout b = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
        String[] now = host.brandNow();
        TextView off = pill(c, c.getString(R.string.vl_knob_off), now == null);
        Ui.label(off, R.string.vl_knob_brand_off_tip);
        off.setOnClickListener(v -> {
            host.brand(null);
            rebuild();
        });
        b.addView(off);
        for (String[] p : PALETTES) {
            View chip = paletteChip(c, p, now != null && samePalette(now, p));
            Ui.label(chip, c.getString(R.string.vl_knob_brand_pick_tip, p[0]));
            chip.setOnClickListener(v -> {
                Motion.press(v);
                String[] stops = new String[5];
                System.arraycopy(p, 1, stops, 0, 5);
                host.brand(stops);
                rebuild();
            });
            b.addView(chip);
        }
        body.addView(b);
        body.addView(toggleRow(c, c.getString(R.string.vl_knob_see_through), s.background() == null,
                c.getString(R.string.vl_knob_see_through_tip), on -> {
                    host.beginEdit("See-through");
                    if (on) s.json().add("background", com.google.gson.JsonNull.INSTANCE);
                    else s.json().addProperty("background", "#000000");
                    host.edited();
                }));
    }

    /** The person's own parts first: layers they saved (Supplies/Looks/<Name>.vispart.json). */
    private void myParts(@NonNull Context c, @NonNull VisScene s, @NonNull LinearLayout addBox) {
        java.util.List<com.fadcam.vislab.model.VisPart> mine = host.myParts();
        if (mine.isEmpty()) return;
        partPills(c, s, addBox, c.getString(R.string.vl_knob_my_parts), mine);
    }

    /** Then the parts that came in Joy packs, one row per pack, under the pack's name. */
    private void packParts(@NonNull Context c, @NonNull VisScene s, @NonNull LinearLayout addBox) {
        java.util.Map<String, java.util.List<com.fadcam.vislab.model.VisPart>> byPack = new java.util.LinkedHashMap<>();
        for (PackLooks.Part p : host.packParts()) {
            java.util.List<com.fadcam.vislab.model.VisPart> l = byPack.get(p.pack);
            if (l == null) byPack.put(p.pack, l = new java.util.ArrayList<>());
            l.add(p.part);
        }
        for (java.util.Map.Entry<String, java.util.List<com.fadcam.vislab.model.VisPart>> e : byPack.entrySet()) {
            partPills(c, s, addBox, e.getKey(), e.getValue());
        }
    }

    private void partPills(@NonNull Context c, @NonNull VisScene s, @NonNull LinearLayout addBox, @NonNull String title,
                           @NonNull java.util.List<com.fadcam.vislab.model.VisPart> list) {
        addBox.addView(section(c, title));
        WrapLayout w = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
        for (com.fadcam.vislab.model.VisPart part : list) {
            VisType t = types.type(str(part.layer, "type"));
            TextView p = pill(c, part.name, false);
            p.setCompoundDrawablePadding(Ui.dp(c, 6));
            p.setCompoundDrawablesRelativeWithIntrinsicBounds(stripDrawable(c, part.layer, s.palette(), 18, 18), null, null, null);
            Ui.label(p, (t != null ? t.label : c.getString(R.string.vl_knob_a_layer)) + (part.from.isEmpty() ? "" : c.getString(R.string.vl_knob_part_from, part.from)));
            p.setOnClickListener(v -> {
                Motion.press(v);
                host.beginEdit("Add " + part.name);
                JsonObject lo = part.layer.deepCopy();
                lo.addProperty("name", part.name);
                s.layers().add(lo);
                selLayer = s.layers().size() - 1;
                host.edited();
                rebuild();
            });
            w.addView(p);
        }
        addBox.addView(w);
    }

    /**
     * The parts shelf (owner, 10-18: "a library people can browse and shop"): every layer of
     * every other look, ready to drop in ("Aurora · Northern Lights"). Behind one pill, since
     * there are dozens. A part with no colours of its own keeps its home look's palette, so it
     * looks the same here; "Colours of this layer" changes it.
     */
    private void partsFromLooks(@NonNull Context c, @NonNull VisScene s, @NonNull LinearLayout addBox) {
        LinearLayout shelf = new LinearLayout(c);
        shelf.setOrientation(VERTICAL);
        shelf.setVisibility(GONE);
        TextView open = pill(c, c.getString(R.string.vl_knob_parts_all), false);
        Ui.label(open, R.string.vl_knob_parts_all_tip);
        open.setOnClickListener(v -> {
            Motion.press(v);
            shelf.setVisibility(shelf.getVisibility() == VISIBLE ? GONE : VISIBLE);
        });
        LayoutParams olp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        olp.topMargin = Ui.dp(c, 8);
        addBox.addView(open, olp);
        WrapLayout w = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
        for (VisScene from : host.allLooks()) {
            if (from.id().equals(s.id())) continue;
            JsonArray fl = from.layers();
            for (int i = 0; i < fl.size(); i++) {
                if (!fl.get(i).isJsonObject()) continue;
                JsonObject src = fl.get(i).getAsJsonObject();
                VisType t = types.type(str(src, "type"));
                if (t == null) continue;
                String label = name(src, t) + " · " + from.name();
                TextView p = pill(c, label, false);
                Ui.label(p, c.getString(R.string.vl_knob_part_of_look_tip, t.label, from.name(), t.about));
                p.setOnClickListener(v -> {
                    Motion.press(v);
                    host.beginEdit("Add " + label);
                    JsonObject part = src.deepCopy();
                    if (!part.has("palette")) {
                        String[] home = from.palette();
                        if (home != null) {
                            JsonArray a = new JsonArray();
                            for (String hex : home) a.add(hex);
                            part.add("palette", a);
                        }
                    }
                    s.layers().add(part);
                    selLayer = s.layers().size() - 1;
                    host.edited();
                    rebuild();
                });
                w.addView(p);
            }
        }
        shelf.addView(w);
        addBox.addView(shelf);
    }

    /**
     * Which words a Words layer shows: the song's (its lyrics, a transcript) or the person's own,
     * typed and kept in the look ("text"), one per beat, round and round: a slogan, a name.
     */
    private void yourWords(@NonNull Context c, @NonNull JsonObject L) {
        JsonElement te = L.get("text");
        String text = te != null && te.isJsonPrimitive() ? te.getAsString() : "";
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 36));
        row.addView(Ui.text(c, c.getString(R.string.vl_knob_words), 12, Studio.INK_DIM, false, 500), new LayoutParams(Ui.dp(c, 98), LayoutParams.WRAP_CONTENT));
        TextView song = pill(c, c.getString(R.string.vl_knob_words_song), text.isEmpty());
        Ui.label(song, R.string.vl_knob_words_song_tip);
        song.setOnClickListener(v -> {
            if (text.isEmpty()) return;
            Motion.press(v);
            host.beginEdit("The song's words");
            L.remove("text");
            host.edited();
            rebuild();
        });
        row.addView(song);
        TextView mine = pill(c, text.isEmpty() ? c.getString(R.string.vl_knob_words_mine) : "\u201C" + (text.length() > 18 ? text.substring(0, 17) + "\u2026" : text) + "\u201D", !text.isEmpty());
        Ui.label(mine, R.string.vl_knob_words_mine_tip);
        mine.setOnClickListener(v -> {
            Motion.press(v);
            LookSheets.askName(c, c.getString(R.string.vl_knob_words_mine), text, c.getString(R.string.vl_knob_words_show), typedIn -> {
                host.beginEdit("Your words");
                if (typedIn.trim().isEmpty()) L.remove("text");
                else L.addProperty("text", typedIn.trim());
                host.edited();
                rebuild();
            });
        });
        LayoutParams mlp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        mlp.leftMargin = Ui.dp(c, 6);
        row.addView(mine, mlp);
        body.addView(row);
    }

    /**
     * The font this Words layer draws in (roadmap R1): VisLab's own, Studio's text fonts and the
     * person's imported fonts, each pill written in its own font so it can be chosen by eye.
     */
    private void wordsFont(@NonNull Context c, @NonNull JsonObject L) {
        JsonElement fe = L.get("font");
        String font = fe != null && fe.isJsonPrimitive() ? fe.getAsString() : "";
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 36));
        row.addView(Ui.text(c, c.getString(R.string.vl_knob_font), 12, Studio.INK_DIM, false, 500), new LayoutParams(Ui.dp(c, 98), LayoutParams.WRAP_CONTENT));
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout pills = new LinearLayout(c);
        pills.setOrientation(HORIZONTAL);
        TextView chosen = null;
        for (String[] f : com.fadcam.vislab.words.VisFonts.choices(c)) {
            String key = f[0];
            boolean on = key.equals(font);
            TextView p = pill(c, f[1], on);
            p.setTypeface(com.fadcam.vislab.words.VisFonts.typeface(c, key));
            Ui.label(p, c.getString(R.string.vl_knob_font_tip, f[1]));
            p.setOnClickListener(v -> {
                if (key.equals(font)) return;
                Motion.press(v);
                host.beginEdit("Font");
                if (key.isEmpty()) L.remove("font");
                else L.addProperty("font", key);
                host.edited();
                rebuild();
            });
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            if (pills.getChildCount() > 0) lp.leftMargin = Ui.dp(c, 6);
            pills.addView(p, lp);
            if (on) chosen = p;
        }
        scroll.addView(pills);
        row.addView(scroll, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        body.addView(row);
        TextView show = chosen;
        if (show != null) scroll.post(() -> scroll.scrollTo(Math.max(0, show.getLeft() - Ui.dp(c, 24)), 0));
    }

    /**
     * A Sprite layer's sheet (a Sprite Lab sheet, or the built-in Joy record) and, when the sheet
     * has animations, which one plays: every frame, or one of them.
     */
    /**
     * A picture layer's picture: the person's own picture, one of their videos playing in it
     * (R12; the Video element offers that first), or back to the Joy emblem.
     */
    /** A Particles layer whose Born from is Picture outline or Picture (filled). */
    private static boolean bornFromPicture(@NonNull VisType t, @NonNull JsonObject L) {
        int i = t.indexOf("emitter");
        if (i < 0) return false;
        JsonObject p = L.has("p") && L.get("p").isJsonObject() ? L.getAsJsonObject("p") : null;
        float v = p != null && p.has("emitter") && p.get("emitter").isJsonPrimitive() ? p.get("emitter").getAsFloat() : t.knobs.get(i).def;
        return v > 8.5f;
    }

    private void pictureRow(@NonNull Context c, @NonNull VisType t, @NonNull JsonObject L) {
        boolean own = L.has("image") && L.get("image").isJsonPrimitive() && !L.get("image").getAsString().isEmpty();
        boolean videoFirst = "video".equals(t.id);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 36));
        row.addView(Ui.text(c, c.getString(videoFirst ? R.string.vl_knob_video : R.string.vl_knob_picture), 12, Studio.INK_DIM, false, 500),
                new LayoutParams(Ui.dp(c, 98), LayoutParams.WRAP_CONTENT));
        WrapLayout pills = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
        TextView pic = pill(c, c.getString(R.string.vl_knob_use_picture), false);
        Ui.label(pic, R.string.vl_knob_use_picture_tip);
        pic.setOnClickListener(v -> {
            Motion.press(v);
            host.pickPicture(L);
        });
        TextView vid = pill(c, c.getString(R.string.vl_knob_use_video), false);
        Ui.label(vid, R.string.vl_knob_use_video_tip);
        vid.setOnClickListener(v -> {
            Motion.press(v);
            host.pickVideo(L);
        });
        pills.addView(videoFirst ? vid : pic);
        pills.addView(videoFirst ? pic : vid);
        boolean words = own && WordsPicture.is(L.get("image").getAsString());
        TextView look = pill(c, c.getString(words ? R.string.vl_knob_words_change : R.string.vl_knob_words_in_look), false);
        Ui.label(look, words ? R.string.vl_knob_words_change_tip : R.string.vl_knob_words_in_look_tip);
        look.setOnClickListener(v -> {
            Motion.press(v);
            host.pickWordsLook(L);
        });
        pills.addView(look);
        if (words) {
            TextView sliders = pill(c, c.getString(R.string.vl_knob_look_sliders), false);
            Ui.label(sliders, R.string.vl_knob_look_sliders_tip);
            sliders.setOnClickListener(v -> {
                Motion.press(v);
                host.wordsLookSliders(L);
            });
            pills.addView(sliders);
        }
        if (own) {
            TextView back = pill(c, c.getString(R.string.vl_knob_joy_emblem), false);
            Ui.label(back, R.string.vl_knob_joy_emblem_tip);
            back.setOnClickListener(v -> {
                Motion.press(v);
                host.beginEdit("Picture");
                L.remove("image");
                host.edited();
                rebuild();
            });
            pills.addView(back);
        }
        row.addView(pills, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        body.addView(row);
    }

    /** A Particles layer whose Look is Sprite: it keeps a sheet as a Sprite layer does. */
    private static boolean spriteParticles(@NonNull VisType t, @NonNull JsonObject L) {
        if (!VisType.DRAW_PARTICLES.equals(t.draw)) return false;
        VisKnob look = t.knob("look");
        return look != null && com.fadcam.vislab.gl.ParticleSpriteFrames.isSpriteLook(base(knobsOf(L), look));
    }

    private void spriteSheet(@NonNull Context c, @NonNull JsonObject L) {
        JsonElement se = L.get("sheet");
        JsonObject sheet = se != null && se.isJsonObject() ? se.getAsJsonObject() : null;
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 36));
        row.addView(Ui.text(c, c.getString(R.string.vl_knob_sheet), 12, Studio.INK_DIM, false, 500), new LayoutParams(Ui.dp(c, 98), LayoutParams.WRAP_CONTENT));
        boolean gone = SheetCopies.missing(sheet);
        JsonElement ce0 = L.get("clip");
        String clip0 = ce0 != null && ce0.isJsonPrimitive() ? ce0.getAsString() : "";
        // Longer than a Sprite layer holds: say it plays the first part, never cut it silently.
        boolean tooLong = !gone && Sprites.uniqueFrames(sheet, clip0) > Sprites.MAX_FRAMES;
        TextView pick = pill(c, gone
                ? c.getString(R.string.vl_knob_sheet_missing, SheetShelf.nameOf(sheet))
                : tooLong ? c.getString(R.string.vl_knob_sheet_long, SheetShelf.nameOf(sheet), Sprites.MAX_FRAMES)
                : SheetShelf.nameOf(sheet), false);
        Ui.label(pick, gone ? R.string.vl_knob_sheet_missing_tip : R.string.vl_knob_sheet_tip);
        pick.setOnClickListener(v -> {
            Motion.press(v);
            host.pickSheet(L);
        });
        row.addView(pick);
        body.addView(row);
        java.util.LinkedHashMap<String, String> clips = SheetShelf.clips(sheet);
        if (clips.isEmpty()) return;
        JsonElement ce = L.get("clip");
        String clip = ce != null && ce.isJsonPrimitive() ? ce.getAsString() : "";
        LinearLayout crow = new LinearLayout(c);
        crow.setOrientation(HORIZONTAL);
        crow.setGravity(Gravity.CENTER_VERTICAL);
        crow.setMinimumHeight(Ui.dp(c, 36));
        crow.addView(Ui.text(c, c.getString(R.string.vl_knob_animation), 12, Studio.INK_DIM, false, 500), new LayoutParams(Ui.dp(c, 98), LayoutParams.WRAP_CONTENT));
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout pills = new LinearLayout(c);
        pills.setOrientation(HORIZONTAL);
        java.util.List<String[]> choices = new java.util.ArrayList<>();
        choices.add(new String[]{"", c.getString(R.string.vl_knob_every_frame)});
        for (java.util.Map.Entry<String, String> e : clips.entrySet()) choices.add(new String[]{e.getKey(), e.getValue()});
        TextView chosen = null;
        for (String[] ch : choices) {
            String id = ch[0];
            boolean on = id.equals(clip);
            TextView p = pill(c, ch[1], on);
            Ui.label(p, id.isEmpty() ? c.getString(R.string.vl_knob_every_frame_tip) : c.getString(R.string.vl_knob_clip_tip, ch[1]));
            p.setOnClickListener(v -> {
                if (id.equals(clip)) return;
                Motion.press(v);
                host.beginEdit("Animation");
                if (id.isEmpty()) L.remove("clip");
                else L.addProperty("clip", id);
                host.edited();
                rebuild();
            });
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            if (pills.getChildCount() > 0) lp.leftMargin = Ui.dp(c, 6);
            pills.addView(p, lp);
            if (on) chosen = p;
        }
        scroll.addView(pills);
        crow.addView(scroll, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        body.addView(crow);
        TextView show = chosen;
        if (show != null) scroll.post(() -> scroll.scrollTo(Math.max(0, show.getLeft() - Ui.dp(c, 24)), 0));
    }

    /**
     * This layer's colours: the look's, or a palette of its own (the aurora in Ember inside an
     * Ice look). The brand lock still puts everything in the brand.
     */
    private void layerColours(@NonNull Context c, @NonNull VisScene s, @NonNull JsonObject L) {
        String[] own = VisScene.stops(L.get("palette"));
        body.addView(section(c, c.getString(R.string.vl_knob_layer_colours)));
        WrapLayout w = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
        String[] looks = new String[6];
        looks[0] = c.getString(R.string.vl_knob_the_looks);
        String[] sp = s.palette();
        for (int i = 0; i < 5; i++) looks[i + 1] = sp != null && i < sp.length ? sp[i] : "#808080";
        View mine = paletteChip(c, looks, own == null);
        Ui.label(mine, R.string.vl_knob_the_looks_tip);
        mine.setOnClickListener(v -> {
            if (!L.has("palette")) return;
            Motion.press(v);
            host.beginEdit("Layer colours");
            L.remove("palette");
            host.edited();
            rebuild();
        });
        w.addView(mine);
        for (String[] p : PALETTES) {
            boolean on = own != null && samePalette(own, p);
            View chip = paletteChip(c, p, on);
            Ui.label(chip, c.getString(R.string.vl_knob_layer_palette_tip, p[0]));
            chip.setOnClickListener(v -> {
                Motion.press(v);
                host.beginEdit("Layer colours " + p[0]);
                JsonArray a = new JsonArray();
                for (int i = 1; i < p.length; i++) a.add(p[i]);
                L.add("palette", a);
                host.edited();
                rebuild();
            });
            w.addView(chip);
        }
        body.addView(w);
    }

    /** The brand colours changed elsewhere (Joybot, undo): show it where they are chosen. */
    void brandChanged() {
        if (tab == 3) rebuild();
    }

    private static boolean samePalette(@NonNull String[] stops, @NonNull String[] named) {
        if (stops.length != named.length - 1) return false;
        for (int i = 0; i < stops.length; i++) if (!stops[i].equalsIgnoreCase(named[i + 1])) return false;
        return true;
    }

    // ------------------------------------------------------------------ rows

    private View layerRow(@NonNull VisScene s, @NonNull JsonObject L, int index) {
        Context c = getContext();
        VisType t = types.type(str(L, "type"));
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 6);
        row.setPadding(p, p, p, p);
        boolean sel = index == selLayer;
        row.setBackground(Ui.round(sel ? Studio.PRESSED : (0xA6 << 24 | (Studio.RAISED & 0xFFFFFF)), Ui.dp(c, 12)));
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 5);
        row.setLayoutParams(lp);
        boolean on = !(L.has("on") && L.get("on").isJsonPrimitive() && !L.get("on").getAsBoolean());
        TextView eye = iconButton(c, on ? "visibility" : "visibility_off", on ? Studio.INK : Studio.INK_FAINT,
                c.getString(R.string.vl_knob_layer_eye), v -> {
                    host.beginEdit(on ? "Hide layer" : "Show layer");
                    L.addProperty("on", !on);
                    host.edited();
                    rebuild();
                });
        row.addView(eye);
        row.addView(colourStrip(c, L, s.palette(), 22, 28));
        LinearLayout names = new LinearLayout(c);
        names.setOrientation(VERTICAL);
        names.setPadding(Ui.dp(c, 6), 0, 0, 0);
        names.addView(Ui.text(c, name(L, t), 12.5f, sel ? Studio.INK : Studio.LABEL, false, 600));
        names.addView(Ui.text(c, t != null ? t.label : PackElementShelf.missingLabel(c, L, str(L, "type")), 10.5f, Studio.INK_FAINT, false, 400));
        row.addView(names, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        row.addView(iconButton(c, "arrow_upward", Studio.INK_DIM, c.getString(R.string.vl_knob_layer_up), v -> move(s, index, 1)));
        row.addView(iconButton(c, "arrow_downward", Studio.INK_DIM, c.getString(R.string.vl_knob_layer_down), v -> move(s, index, -1)));
        row.addView(iconButton(c, "content_copy", Studio.INK_DIM, c.getString(R.string.vl_knob_layer_copy), v -> {
            host.beginEdit("Duplicate layer");
            JsonObject copy = L.deepCopy();
            copy.addProperty("seed", (int) (Math.random() * 1000));
            insert(s.layers(), index + 1, copy);
            selLayer = index + 1;
            host.edited();
            rebuild();
        }));
        row.addView(iconButton(c, "close", Studio.INK_DIM, c.getString(R.string.vl_knob_layer_remove), v -> {
            host.beginEdit("Remove layer");
            s.layers().remove(index);
            selLayer = Math.max(0, index - 1);
            host.edited();
            rebuild();
        }));
        row.setOnClickListener(v -> {
            selLayer = index;
            rebuild();
        });
        Ui.label(row, c.getString(R.string.vl_knob_layer_edit, name(L, t)));
        return row;
    }

    private void move(@NonNull VisScene s, int index, int dir) {
        JsonArray a = s.layers();
        int to = index + dir;
        if (to < 0 || to >= a.size()) return;
        host.beginEdit("Move layer");
        JsonElement e = a.remove(index);
        insert(a, to, e);
        selLayer = to;
        host.edited();
        rebuild();
    }

    private static void insert(@NonNull JsonArray a, int at, @NonNull JsonElement e) {
        JsonArray copy = new JsonArray();
        for (int i = 0; i < a.size(); i++) {
            if (i == at) copy.add(e);
            copy.add(a.get(i));
        }
        if (at >= a.size()) copy.add(e);
        while (a.size() > 0) a.remove(0);
        for (JsonElement x : copy) a.add(x);
    }

    private void buildKnobs(@NonNull VisType t, @NonNull JsonObject holder) {
        Context c = getContext();
        String group = null;
        for (VisKnob k : t.knobs) {
            // A scene's own controls appear only with that scene.
            if (k.showKnob != null) {
                VisKnob drv = t.knob(k.showKnob);
                if (drv != null && !k.shownAt(Math.round(base(holder, drv)))) continue;
            }
            if (k.group != null && !k.group.equals(group)) {
                body.addView(section(c, k.group));
                group = k.group;
            }
            boolean drives = false;
            for (VisKnob o : t.knobs) if (k.id.equals(o.showKnob)) { drives = true; break; }
            body.addView(knobRow(c, k, holder, drives));
        }
    }

    /** One knob: label, slider (or pills for a choice), value, and the ♪ music link. */
    @NonNull
    private View knobRow(@NonNull Context c, @NonNull VisKnob k, @NonNull JsonObject holder) {
        return knobRow(c, k, holder, false);
    }

    /** {@code drives}: other knobs show or hide with this one, so a change redraws the list. */
    @NonNull
    private View knobRow(@NonNull Context c, @NonNull VisKnob k, @NonNull JsonObject holder, boolean drives) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(VERTICAL);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 34));
        TextView label = Ui.text(c, k.label, 12, Studio.INK_DIM, false, 500);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.WordFit.bigWhenItFits(label, 12f);
        row.addView(k.music ? musicLabel(c, label) : label, new LayoutParams(Ui.dp(c, 98), LayoutParams.WRAP_CONTENT));
        wrap.addView(row);
        if (k.music) {
            Ui.label(wrap, musicHint());
            musicRows.add(wrap);
            if (!hearing) wrap.setAlpha(QUIET);
        }
        if (k.options != null || k.toggle) {
            WrapLayout pills = new WrapLayout(c, Ui.dp(c, 5), Ui.dp(c, 5));
            String[] opts = k.options != null ? k.options : new String[]{c.getString(R.string.vl_knob_off), c.getString(R.string.vl_knob_on)};
            int cur = Math.round(base(holder, k));
            for (int i = 0; i < opts.length; i++) {
                final int value = i;
                TextView p = pill(c, opts[i], i == cur);
                Ui.label(p, k.label + ": " + opts[i]);
                p.setOnClickListener(v -> {
                    Motion.press(v);
                    host.beginEdit(k.label);
                    holder.addProperty(k.id, value);
                    host.edited();
                    for (int j = 0; j < pills.getChildCount(); j++) stylePill((TextView) pills.getChildAt(j), j == value);
                    if (drives) post(this::rebuild);
                });
                pills.addView(p);
            }
            row.addView(pills, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            return wrap;
        }
        GhostSeekBar bar = new GhostSeekBar(c);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(Ui.VIZ_A));
        bar.setThumbTintList(ColorStateList.valueOf(Ui.VIZ_A));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Studio.LINE));
        bar.setProgress(Math.round(toSlider(k, base(holder, k)) * 1000));
        Ui.label(bar, k.music ? k.label + ". " + musicHint() : k.label);
        row.addView(bar, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView val = Ui.text(c, fmt(base(holder, k)), 11, Studio.INK_FAINT, false, 400);
        val.setGravity(Gravity.END);
        val.setSingleLine(true);                            // at the biggest text 0.75 stood as 0.7 over 5 (ACC-1f)
        float big = Math.max(1f, c.getResources().getConfiguration().fontScale);
        if (big > 1f) com.fadcam.ui.WordFit.bigWhenItFits(val, 11f);
        row.addView(val, new LayoutParams(Ui.dp(c, Math.round(40 * Math.min(big, 1.6f))), LayoutParams.WRAP_CONTENT));
        boolean hasMod = mods(holder, k.id) != null;
        TextView note = Ui.icon(c, "music_note", 16, hasMod ? Studio.GROUND : Studio.INK_FAINT);
        note.setBackground(hasMod ? Ui.round(Ui.VIZ_A, Ui.dp(c, 14)) : null);
        int np = Ui.dp(c, 5);
        note.setPadding(np, np, np, np);
        Ui.label(note, c.getString(R.string.vl_knob_react_tip, k.label));
        row.addView(note);
        WrapLayout modBox = new WrapLayout(c, Ui.dp(c, 5), Ui.dp(c, 5));
        modBox.setVisibility(GONE);
        modBox.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 8));
        wrap.addView(modBox);
        note.setOnClickListener(v -> {
            Motion.press(v);
            modBox.setVisibility(modBox.getVisibility() == VISIBLE ? GONE : VISIBLE);
            fillMods(c, modBox, k, holder, note);
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            /** Made when a drag starts (so "where it was" is the value at touch-down); null for key / TalkBack steps. */
            @Nullable private SnapSlider snap;
            private float last = Float.NaN;

            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser) return;
                float v = fromSlider(k, p / 1000f);
                if (snap != null) {
                    // Soft magnet: near 0, the default, the start or an angle mark, stick to it exactly.
                    int a = snap.pull(p / 1000f);
                    if (a >= 0) {
                        v = snap.value(a);
                        int stuck = Math.round(snap.pos(a) * 1000);
                        if (stuck != p) sb.setProgress(stuck);
                        if (snap.entered()) sb.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    }
                }
                if (v == last) return;   // held on a magnet: nothing changed
                // A key or TalkBack step has no touch-down, so nothing opened a step for it: each
                // press is its own (before 11-24 these changed the look with no undo step).
                if (snap == null) host.beginEdit(k.label);
                last = v;
                setBase(holder, k.id, v);
                val.setText(fmt(v));
                host.edited();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                last = base(holder, k);
                snap = new SnapSlider(k, last);
                bar.showWas(snap.startPos());
                host.beginEdit(k.label);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                snap = null;
                bar.hideWas();
            }
        });
        return wrap;
    }

    /** The knob's name with a small note right after it: this one needs sound to show anything. */
    @NonNull
    private static View musicLabel(@NonNull Context c, @NonNull TextView label) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        label.setMaxWidth(Ui.dp(c, 82));   // room for the note inside the 98dp name column
        String hint = c.getString(R.string.vl_knob_music_hint);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(label, hint);
        box.addView(label, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        TextView note = Ui.icon(c, "music_note", 12, Studio.INK_FAINT);
        note.setPadding(Ui.dp(c, 3), 0, 0, 0);
        Ui.label(note, hint);
        box.addView(note, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        return box;
    }

    private void fillMods(@NonNull Context c, @NonNull WrapLayout box, @NonNull VisKnob k,
                          @NonNull JsonObject holder, @NonNull TextView note) {
        box.removeAllViews();
        JsonObject m = mods(holder, k.id);
        for (VisTypes.Signal sig : types.signals) {
            if (Signals.indexOf(sig.id) < 0) continue;
            boolean on = m != null && m.has(sig.id);
            TextView p = pill(c, on ? sig.label + "  " + fmt(m.get(sig.id).getAsFloat()) : sig.label, on);
            Ui.label(p, on ? c.getString(R.string.vl_knob_signal_change_tip, sig.label, k.label)
                    : c.getString(R.string.vl_knob_signal_react_tip, sig.label));
            p.setOnClickListener(v -> {
                Motion.press(v);
                host.beginEdit(k.label + " follows " + sig.label);
                JsonObject mm = ensureMods(holder, k);
                if (!mm.has(sig.id)) mm.addProperty(sig.id, 0.25f);
                else {
                    // Step through useful strengths: gentle, medium, strong, inverted.
                    float a = mm.get(sig.id).getAsFloat();
                    float next = a >= 0.99f ? -0.25f : (a < 0 ? 0.1f : (a < 0.2f ? 0.25f : (a < 0.4f ? 0.5f : 1f)));
                    mm.addProperty(sig.id, next);
                }
                host.edited();
                fillMods(c, box, k, holder, note);
            });
            p.setOnLongClickListener(v -> {
                host.beginEdit(k.label + " stops following " + sig.label);
                JsonObject mm = mods(holder, k.id);
                if (mm != null) {
                    mm.remove(sig.id);
                    if (mm.size() == 0) setPlain(holder, k);
                }
                host.edited();
                fillMods(c, box, k, holder, note);
                return true;
            });
            box.addView(p);
        }
        boolean hasMod = mods(holder, k.id) != null;
        note.setTextColor(hasMod ? Studio.GROUND : Studio.INK_FAINT);
        note.setBackground(hasMod ? Ui.round(Ui.VIZ_A, Ui.dp(c, 14)) : null);
    }

    private View toggleRow(@NonNull Context c, @NonNull String label, boolean on, @NonNull String hover,
                           @NonNull java.util.function.Consumer<Boolean> set) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 36));
        row.addView(Ui.text(c, label, 12, Studio.INK_DIM, false, 500), new LayoutParams(Ui.dp(c, 98), LayoutParams.WRAP_CONTENT));
        TextView p = pill(c, c.getString(on ? R.string.vl_knob_on : R.string.vl_knob_off), on);
        Ui.label(p, hover);
        final boolean[] state = {on};
        p.setOnClickListener(v -> {
            Motion.press(v);
            state[0] = !state[0];
            p.setText(state[0] ? R.string.vl_knob_on : R.string.vl_knob_off);
            stylePill(p, state[0]);
            set.accept(state[0]);
        });
        row.addView(p);
        return row;
    }

    // ------------------------------------------------------------------ bits

    @NonNull
    static TextView section(@NonNull Context c, @NonNull String s) {
        TextView t = Ui.text(c, s.toUpperCase(Locale.ROOT), 10.5f, Studio.INK_FAINT, false, 600);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, Ui.dp(c, 14), 0, Ui.dp(c, 4));
        return t;
    }

    /** A fully rounded pill (the drawer rule for choices). */
    @NonNull
    static TextView pill(@NonNull Context c, @NonNull String s, boolean on) {
        TextView t = Ui.text(c, s, 11.5f, Studio.INK, false, 600);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(c, 30));
        t.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6));
        stylePill(t, on);
        return t;
    }

    private static void stylePill(@NonNull TextView t, boolean on) {
        Context c = t.getContext();
        t.setBackground(Ui.round(on ? Studio.ARMED : Studio.RAISED, Ui.dp(c, 999)));
        t.setTextColor(on ? Studio.GROUND : Studio.INK_DIM);
    }

    /** PREVIEW-1: the colours this layer draws with, as a small strip (its own palette, else the look's). */
    @NonNull
    private static View colourStrip(@NonNull Context c, @NonNull JsonObject L, @Nullable String[] scene, int wDp, int hDp) {
        View v = new View(c);
        v.setBackground(stripDrawable(c, L, scene, wDp, hDp));
        v.setLayoutParams(new LayoutParams(Ui.dp(c, wDp), Ui.dp(c, hDp)));
        v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    @NonNull
    private static android.graphics.drawable.GradientDrawable stripDrawable(@NonNull Context c, @NonNull JsonObject L,
                                                                          @Nullable String[] scene, int wDp, int hDp) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, com.fadcam.vislab.model.LayerSwatch.colours(L, scene));
        g.setCornerRadius(Ui.dp(c, 5));
        g.setSize(Ui.dp(c, wDp), Ui.dp(c, hDp));
        return g;
    }

    @NonNull
    private static View paletteChip(@NonNull Context c, @NonNull String[] p, boolean on) {
        LinearLayout chip = new LinearLayout(c);
        chip.setOrientation(VERTICAL);
        int pad = Ui.dp(c, 6);
        chip.setPadding(pad, pad, pad, pad);
        chip.setBackground(Ui.round(on ? Studio.ARMED : Studio.RAISED, Ui.dp(c, 10)));
        LinearLayout sw = new LinearLayout(c);
        sw.setOrientation(HORIZONTAL);
        sw.setClipToOutline(true);
        sw.setBackground(Ui.round(Color.BLACK, Ui.dp(c, 3)));
        for (int i = 1; i < p.length; i++) {
            View v = new View(c);
            v.setBackgroundColor(Ui.parse(p[i], Color.GRAY));
            sw.addView(v, new LayoutParams(Ui.dp(c, 16), Ui.dp(c, 10)));
        }
        chip.addView(sw);
        TextView name = Ui.text(c, p[0], 10.5f, on ? Studio.GROUND : Studio.INK_DIM, false, 600);
        name.setPadding(0, Ui.dp(c, 4), 0, 0);
        chip.addView(name);
        return chip;
    }

    @NonNull
    private TextView iconButton(@NonNull Context c, @NonNull String lig, int color, @NonNull String hover,
                                @NonNull View.OnClickListener l) {
        TextView t = Ui.icon(c, lig, 18, color);
        int s = Ui.dp(c, 32);
        t.setLayoutParams(new LayoutParams(s, s));
        Ui.label(t, hover);
        t.setOnClickListener(v -> {
            Motion.press(v);
            l.onClick(v);
        });
        return t;
    }

    // ------------------------------------------------------------------ JSON

    @NonNull
    private static JsonObject block(@NonNull JsonObject root, @NonNull String key) {
        JsonObject b = root.has(key) && root.get(key).isJsonObject() ? root.getAsJsonObject(key) : null;
        if (b == null) {
            b = new JsonObject();
            root.add(key, b);
        }
        return knobsOf(b);
    }

    @NonNull
    private static JsonObject knobsOf(@NonNull JsonObject block) {
        JsonObject p = block.has("p") && block.get("p").isJsonObject() ? block.getAsJsonObject("p") : null;
        if (p == null) {
            p = new JsonObject();
            block.add("p", p);
        }
        return p;
    }

    private static float base(@NonNull JsonObject holder, @NonNull VisKnob k) {
        JsonElement e = holder.get(k.id);
        if (e == null || e.isJsonNull()) return k.def;
        if (e.isJsonPrimitive()) {
            JsonPrimitive p = e.getAsJsonPrimitive();
            if (p.isNumber()) return p.getAsFloat();
            if (p.isBoolean()) return p.getAsBoolean() ? 1 : 0;
            return k.def;
        }
        if (e.isJsonObject() && e.getAsJsonObject().has("v")) return e.getAsJsonObject().get("v").getAsFloat();
        return k.def;
    }

    private static void setBase(@NonNull JsonObject holder, @NonNull String id, float v) {
        JsonElement e = holder.get(id);
        float r = Math.round(v * 10000f) / 10000f;
        if (e != null && e.isJsonObject()) e.getAsJsonObject().addProperty("v", r);
        else holder.addProperty(id, r);
    }

    @Nullable
    private static JsonObject mods(@NonNull JsonObject holder, @NonNull String id) {
        JsonElement e = holder.get(id);
        if (e == null || !e.isJsonObject()) return null;
        JsonElement m = e.getAsJsonObject().get("mod");
        return m != null && m.isJsonObject() && m.getAsJsonObject().size() > 0 ? m.getAsJsonObject() : null;
    }

    @NonNull
    private static JsonObject ensureMods(@NonNull JsonObject holder, @NonNull VisKnob k) {
        JsonElement e = holder.get(k.id);
        JsonObject o;
        if (e != null && e.isJsonObject()) o = e.getAsJsonObject();
        else {
            o = new JsonObject();
            o.addProperty("v", base(holder, k));
            holder.add(k.id, o);
        }
        if (!o.has("mod") || !o.get("mod").isJsonObject()) o.add("mod", new JsonObject());
        return o.getAsJsonObject("mod");
    }

    private static void setPlain(@NonNull JsonObject holder, @NonNull VisKnob k) {
        holder.addProperty(k.id, base(holder, k));
    }

    static float toSlider(@NonNull VisKnob k, float v) {
        if (k.log && k.min > 0) return (float) (Math.log(v / k.min) / Math.log(k.max / k.min));
        return k.max == k.min ? 0 : (v - k.min) / (k.max - k.min);
    }

    private static float fromSlider(@NonNull VisKnob k, float s) {
        float v = k.log && k.min > 0 ? (float) (k.min * Math.pow(k.max / k.min, s)) : k.min + s * (k.max - k.min);
        if (k.step > 0) v = Math.round(v / k.step) * k.step;
        return v;
    }

    @NonNull
    private static String fmt(float v) {
        float a = Math.abs(v);
        if (a >= 100) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, a < 0.1f ? "%.3f" : "%.2f", v);
    }

    @NonNull
    private static String str(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    @NonNull
    private String name(@NonNull JsonObject L, @Nullable VisType t) {
        String n = str(L, "name");
        return !n.isEmpty() ? n : (t != null ? t.label : getContext().getString(R.string.vl_knob_layer));
    }

}
