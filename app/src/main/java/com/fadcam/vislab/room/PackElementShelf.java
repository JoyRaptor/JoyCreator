package com.fadcam.vislab.room;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.motion.Motion;
import com.fadcam.vislab.packs.ElementIds;
import com.fadcam.vislab.packs.PackElement;
import com.fadcam.vislab.packs.PackElements;
import com.fadcam.vislab.packs.TestVerdict;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Elements from Joy packs in the editor's "+ Add a layer" list (W1-P038): one row per pack, under the pack's name.
 * An element that is on is a pill like the built-in ones (tap to add it) beside its switch, solid cyan with the icon
 * punched out (tap to turn it off). One that is off is dimmed beside "Turn on", which tests it first; a failed test
 * leaves it off and says so in plain words. Also the words for a layer whose element is off or not installed.
 */
final class PackElementShelf {

    /** A layer added from a pack keeps the pack's name here, so the look can say what it needs once it is gone. */
    static final String PACK_KEY = "pack";

    interface Actions {
        /** Add a layer of this (turned-on) element. */
        void add(@NonNull PackElement e);

        /** An element was turned on or off: redraw the list, and the look. */
        void switched();
    }

    private PackElementShelf() {}

    static void fill(@NonNull Context c, @NonNull LinearLayout addBox, @NonNull Actions actions) {
        PackElements pe = PackElements.get(c);
        Map<String, List<PackElement>> byPack = new LinkedHashMap<>();
        for (PackElement e : pe.all()) {
            List<PackElement> l = byPack.get(e.packName);
            if (l == null) byPack.put(e.packName, l = new ArrayList<>());
            l.add(e);
        }
        for (Map.Entry<String, List<PackElement>> en : byPack.entrySet()) {
            addBox.addView(KnobPanel.section(c, c.getString(R.string.vl_pack_el_section, en.getKey())));
            WrapLayout w = new WrapLayout(c, Ui.dp(c, 6), Ui.dp(c, 6));
            for (PackElement e : en.getValue()) w.addView(item(c, pe, e, actions));
            addBox.addView(w);
            for (PackElement e : en.getValue()) {
                TestVerdict.Outcome o = pe.lastFailure(e);
                if (o == null) continue;
                TextView note = Ui.text(c, c.getString(o == TestVerdict.Outcome.TOO_SLOW
                        ? R.string.vl_pack_el_failed_slow : R.string.vl_pack_el_failed, e.type.label), 11f, Studio.INK_DIM, false, 400);
                note.setPadding(0, Ui.dp(c, 4), 0, 0);
                addBox.addView(note);
            }
        }
    }

    @NonNull
    private static View item(@NonNull Context c, @NonNull PackElements pe, @NonNull PackElement e, @NonNull Actions actions) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean on = pe.isOn(e);
        String name = e.type.label;
        TextView pill = KnobPanel.pill(c, name, false);
        if (on) {
            label(pill, c.getString(R.string.vl_pack_el_add_tip, name, e.packName));
            pill.setOnClickListener(v -> {
                Motion.press(v);
                actions.add(e);
            });
        } else {
            pill.setAlpha(0.5f);
            label(pill, c.getString(R.string.vl_pack_el_off_tip, name, e.packName));
        }
        row.addView(pill);
        View sw = on ? onSwitch(c, pe, e, actions) : offSwitch(c, pe, e, actions);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Ui.dp(c, 4));
        row.addView(sw, lp);
        if (!on) pill.setOnClickListener(v -> sw.performClick());   // the name tests it too
        return row;
    }

    /** ON: solid cyan, the power icon punched out (the house ON state). Tap to turn it off. */
    @NonNull
    private static View onSwitch(@NonNull Context c, @NonNull PackElements pe, @NonNull PackElement e, @NonNull Actions actions) {
        TextView t = Ui.icon(c, "power_settings_new", 16, Studio.GROUND);
        t.setBackground(Ui.round(Studio.ARMED, Ui.dp(c, 999)));
        t.setMinWidth(Ui.dp(c, 30));
        t.setMinHeight(Ui.dp(c, 30));
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        t.setSelected(true);
        label(t, c.getString(R.string.vl_pack_el_on_tip, e.type.label));
        t.setOnClickListener(v -> {
            Motion.press(v);
            pe.turnOff(e);
            actions.switched();
        });
        return t;
    }

    /** OFF: "Turn on", which tests the element first ("Testing..." while it runs). */
    @NonNull
    private static View offSwitch(@NonNull Context c, @NonNull PackElements pe, @NonNull PackElement e, @NonNull Actions actions) {
        boolean testing = pe.isTesting(e);
        TextView t = KnobPanel.pill(c, c.getString(testing ? R.string.vl_pack_el_testing : R.string.vl_pack_el_turn_on), false);
        label(t, testing ? c.getString(R.string.vl_pack_el_testing_tip)
                : c.getString(R.string.vl_pack_el_turn_on_tip, e.type.label, e.packName));
        if (testing) return t;
        t.setOnClickListener(v -> {
            Motion.press(v);
            t.setText(R.string.vl_pack_el_testing);
            label(t, c.getString(R.string.vl_pack_el_testing_tip));
            t.setOnClickListener(null);
            pe.turnOn(e, verdict -> actions.switched());
        });
        return t;
    }

    /** Under a selected layer whose element is off or not installed: which pack it needs, and what to do. */
    static void needs(@NonNull Context c, @NonNull LinearLayout body, @NonNull JsonObject layer) {
        String type = str(layer, "type");
        if (!ElementIds.isPackType(type)) return;
        PackElement e = PackElements.get(c).find(type);
        String element = e != null ? e.type.label : nameOf(layer, type);
        String pack = e != null ? e.packName : packOf(layer, type);
        TextView t = Ui.text(c, c.getString(e != null ? R.string.vl_pack_el_needs_off : R.string.vl_pack_el_needs_missing,
                element, pack), 12f, Studio.INK_DIM, false, 400);
        t.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 4));
        body.addView(t);
    }

    /** The small line under a layer's name when its type is unknown: the pack it needs, else the type as written. */
    @NonNull
    static String missingLabel(@NonNull Context c, @NonNull JsonObject layer, @NonNull String type) {
        if (!ElementIds.isPackType(type)) return type;
        PackElement e = PackElements.get(c).find(type);
        return c.getString(R.string.vl_pack_el_needs_short, e != null ? e.packName : packOf(layer, type));
    }

    @NonNull
    private static String packOf(@NonNull JsonObject layer, @NonNull String type) {
        String kept = str(layer, PACK_KEY);
        if (!kept.isEmpty()) return kept;
        String slug = ElementIds.packSlugOf(type);
        return slug != null ? slug : type;
    }

    @NonNull
    private static String nameOf(@NonNull JsonObject layer, @NonNull String type) {
        String n = str(layer, "name");
        return n.isEmpty() ? type.substring(type.lastIndexOf('.') + 1) : n;
    }

    /** Every button gets a hover label (stylus and mouse), and TalkBack reads it. */
    private static void label(@NonNull View v, @NonNull String what) {
        Ui.label(v, what);
        TooltipCompat.setTooltipText(v, what);
    }

    @NonNull
    private static String str(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }
}
