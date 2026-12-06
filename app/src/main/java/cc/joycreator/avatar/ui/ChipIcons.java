package cc.joycreator.avatar.ui;

import java.util.HashMap;
import java.util.Map;

/**
 * Which pilot icon a card chip carries (audit item 16): the pilot's own choices, by the chip's words, as {@code AL.picFor} does
 * (al-icons.js CHIP and SEG, "Flip elbow / knee") plus the {@code icon:} the pilot's cards pass for their Set up chips (al-cards.js,
 * al-facepins.js). Same words in the pilot = same icon on the phone. The names are the pilot's with "-" as "_"
 * ({@code R.drawable.av_ic_<name>}). Pure Java; {@link #applyTo} puts them on a built card through {@link RoomChip#icon}.
 */
public final class ChipIcons {
    private ChipIcons() {
    }

    private static final Map<String, String> BY_WORDS = new HashMap<>();

    private static void put(String icon, String... words) {
        for (String w : words) BY_WORDS.put(w, icon);
    }

    static {
        // the cards' own icon: choices (al-cards.js armCard, bodyCard, headCard angleTools; al-facepins.js)
        put("star", "Resting pose");
        put("wand", "Guess pins again");
        put("play", "Try this drawing");
        put("plus", "Copy this angle", "Copy this arm", "Copy this leg", "Add a hand, or a thing to hold", "Add a foot or shoe", "Add a drawing…",
                "Give the body its own angles");
        put("move", "Move the whole arm", "Move the whole leg");
        put("flip", "See it flipped");
        put("wand", "From a picture…");
        put("plus", "Add by hand");
        put("fwd", "Ground and walking");
        put("pin", "Face pins");
        put("flip_bend", "Flip elbow", "Flip knee");
        // AL.picFor CHIP
        put("fit_box", "Move, turn, resize", "Move it");
        put("fit_pins", "Reshape with pins");
        put("tile_under", "Back one");
        put("tile_over", "Forward one");
        put("tile_bottom", "Very back");
        put("tile_top", "Very front");
        put("stand", "As when standing", "On two legs");
        put("legs_four", "On four legs");
        put("ground_line", "Ground", "On a ground line");
        put("swing_bendy", "Bendy");
        put("swing_stiff", "Stiff");
        put("bounce", "Settles with a bounce");
        put("mirror_make", "Mirror the other side");
        put("breathe", "Breathes");
        // AL.picFor SEG (the phone draws some of these as chip rows)
        put("bend_hose_pins", "Like a hose");
        put("depth_front_reach", "In front");
        put("depth_behind_reach", "Behind");
        put("depth_half", "Half and half");
        put("turn_smooth", "Smooth");
        put("turn_snap", "Instant");
        put("turn_card", "A card");
        put("lids_cut", "Invisible");
        put("lids_drawn", "Drawn");
        put("mouth_hinge", "Hinge");
        put("mouth_squash", "Squash");
        put("mouth_swap", "Swap only");
        put("ground_any", "Walking anywhere");
    }

    /** The icon name for a chip's words, or null. "Face pins (3)" is Face pins; "At the elbow" is the joint picture. */
    public static String forWords(String words) {
        if (words == null) return null;
        String w = words.trim();
        String hit = BY_WORDS.get(w);
        if (hit != null) return hit;
        if (w.startsWith("Face pins")) return "pin";
        if (w.startsWith("At the ")) return "bend_joint_pins";
        return null;
    }

    /**
     * Every chip on {@code card} that has none yet gets the pilot's icon for its words (section titles and words that are not a
     * chip's are left alone). Returns how many it gave.
     */
    static int applyTo(android.view.ViewGroup card) {
        int n = 0;
        for (int i = 0; i < card.getChildCount(); i++) {
            android.view.View v = card.getChildAt(i);
            if (v instanceof android.view.ViewGroup) n += applyTo((android.view.ViewGroup) v);
            else if (v instanceof android.widget.TextView && v.isClickable() && v.getTag(com.fadcam.R.id.avatar_section_start) == null) {
                android.widget.TextView t = (android.widget.TextView) v;
                if (t.getCompoundDrawablesRelative()[0] != null || t.getCompoundDrawables()[0] != null) continue;
                String name = forWords(String.valueOf(t.getText()));
                if (name == null) continue;
                int id = t.getResources().getIdentifier("av_ic_" + name, "drawable", t.getContext().getPackageName());
                if (id != 0) {
                    RoomChip.icon(t, id);
                    n++;
                }
            }
        }
        return n;
    }
}
