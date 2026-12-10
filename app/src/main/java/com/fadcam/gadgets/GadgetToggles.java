package com.fadcam.gadgets;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns an old "coming soon" gadget row into the gadget's on/off toggle (P090). Works on the rows
 * as they are drawn (Capture's side menu and the classic Settings cards), so their layouts stay.
 *
 * <p>ON is solid cyan with the icon punched out of it (the house rule for a chosen chip); OFF is the
 * plain icon. The old "Soon" badge reads On or Off, the old arrow goes (it is a switch now, not a
 * door), and the row gets a hover label that says what a tap will do.</p>
 */
public final class GadgetToggles {

    private GadgetToggles() {}

    /** A Capture side-menu row ({@code row_mini_app_<id>}): icon, title, maybe badge, description, arrow. */
    public static void bindRow(@Nullable View row, @NonNull String gadget) {
        if (!(row instanceof ViewGroup) || !GadgetPrefs.isGadget(gadget)) return;
        Context c = row.getContext();
        String soon = c.getString(R.string.mini_app_coming_soon);
        List<TextView> texts = new ArrayList<>();
        List<ImageView> images = new ArrayList<>();
        collect(row, texts, images);
        if (texts.isEmpty()) return;
        TextView icon = texts.get(0);
        TextView title = null, desc = null, badge = null;
        for (int i = 1; i < texts.size(); i++) {
            TextView t = texts.get(i);
            if (badge == null && soon.contentEquals(t.getText())) badge = t;
            else if (title == null) title = t;
            else if (desc == null) desc = t;
        }
        View arrow = images.isEmpty() ? null : images.get(images.size() - 1);
        bind(row, icon, title, desc, badge, arrow, gadget);
    }

    /** A classic Settings mini card ({@code group_mini_<id>}, ids {@code mini_card_*}). */
    public static void bindCard(@Nullable View card, @NonNull String gadget) {
        if (card == null || !GadgetPrefs.isGadget(gadget)) return;
        bind(card, card.findViewById(R.id.mini_card_icon), card.findViewById(R.id.mini_card_title),
                card.findViewById(R.id.mini_card_desc), card.findViewById(R.id.mini_card_badge), null, gadget);
    }

    private static void bind(@NonNull View row, @Nullable TextView icon, @Nullable TextView title,
                             @Nullable TextView desc, @Nullable TextView badge, @Nullable View arrow,
                             @NonNull String gadget) {
        Context c = row.getContext();
        if (title != null) title.setText(titleOf(gadget));
        if (desc != null) desc.setText(descOf(gadget));
        if (arrow != null) arrow.setVisibility(View.GONE);
        if (icon != null && icon.getTag(R.id.mini_card_icon) == null) {
            icon.setTag(R.id.mini_card_icon, icon.getCurrentTextColor());   // its OFF colour
        }
        show(row, icon, badge, gadget, GadgetPrefs.isOn(c, gadget));
        row.setOnClickListener(v -> {
            boolean now = !GadgetPrefs.isOn(c, gadget);
            GadgetPrefs.setOn(c, gadget, now);
            show(row, icon, badge, gadget, now);
            String name = c.getString(titleOf(gadget));
            com.fadcam.ui.dialogkit.JoyToast.makeText(c, c.getString(now ? R.string.gadget_toast_on : R.string.gadget_toast_off, name),
                    android.widget.Toast.LENGTH_SHORT).show();
        });
    }

    private static void show(@NonNull View row, @Nullable TextView icon, @Nullable TextView badge,
                             @NonNull String gadget, boolean on) {
        Context c = row.getContext();
        float dp = c.getResources().getDisplayMetrics().density;
        int cyan = ContextCompat.getColor(c, R.color.s_armed);
        int ground = ContextCompat.getColor(c, R.color.s_ground);
        if (icon != null) {
            if (on) {
                GradientDrawable chip = new GradientDrawable();
                chip.setColor(cyan);
                chip.setCornerRadius(6 * dp);
                icon.setBackground(chip);
                icon.setTextColor(ground);   // the icon punched out of the cyan
            } else {
                icon.setBackground(null);
                Object off = icon.getTag(R.id.mini_card_icon);
                if (off instanceof Integer) icon.setTextColor((Integer) off);
            }
        }
        if (badge != null) {
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(4 * dp);
            if (on) {
                pill.setColor(cyan);
                badge.setTextColor(ground);
            } else {
                pill.setColor(ContextCompat.getColor(c, R.color.s_raised));
                badge.setTextColor(ContextCompat.getColor(c, R.color.s_ink_dim));
            }
            badge.setBackground(pill);
            badge.setText(on ? R.string.gadget_on : R.string.gadget_off);
            badge.setVisibility(View.VISIBLE);
        }
        String name = c.getString(titleOf(gadget));
        String hover = c.getString(on ? R.string.gadget_hover_on : R.string.gadget_hover_off, name);
        TooltipCompat.setTooltipText(row, hover);
        row.setContentDescription(name + ", " + c.getString(on ? R.string.gadget_on : R.string.gadget_off));
    }

    public static int titleOf(@NonNull String gadget) {
        switch (gadget) {
            case GadgetPrefs.COMPASS: return R.string.gadget_compass_title;
            case GadgetPrefs.SOUND_METER: return R.string.gadget_sound_meter_title;
            case GadgetPrefs.LEVEL: return R.string.gadget_level_title;
            default: return R.string.gadget_metal_title;
        }
    }

    public static int descOf(@NonNull String gadget) {
        switch (gadget) {
            case GadgetPrefs.COMPASS: return R.string.gadget_compass_desc;
            case GadgetPrefs.SOUND_METER: return R.string.gadget_sound_meter_desc;
            case GadgetPrefs.LEVEL: return R.string.gadget_level_desc;
            default: return R.string.gadget_metal_desc;
        }
    }

    private static void collect(View v, List<TextView> texts, List<ImageView> images) {
        if (v instanceof TextView) {
            texts.add((TextView) v);
        } else if (v instanceof ImageView) {
            images.add((ImageView) v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), texts, images);
        }
    }
}
