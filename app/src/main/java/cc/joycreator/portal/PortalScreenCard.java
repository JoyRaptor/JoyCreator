package cc.joycreator.portal;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** What Joybot can set on the live screen, in the form of portal/LOOK.md, "What Joybot can set". */
final class PortalScreenCard {

    static class Now {
        String name = "";
        /** There are others whose screen can be seen. */
        boolean more;
        boolean lefty, map, hide, lock, reversed;
        int pace;
        /** Which of its screens is seen, from 1; 0 when it has only one. */
        int screen;
        PortalZones[] zones = {};
        List<String> zoneNames = new ArrayList<>();
    }

    private PortalScreenCard() { }

    @NonNull static JSONObject make(@NonNull Context c, @NonNull Now n) {
        try {
            JSONArray rows = new JSONArray();
            rows.put(toggle(c, "lefty", R.string.portal_side_lefty, n.lefty).put("note", c.getString(R.string.portal_side_lefty_note)));
            JSONArray speeds = new JSONArray();
            for (int s : PortalPace.STEPS) speeds.put(new JSONArray().put(String.valueOf(s)).put(s + "%"));
            boolean known = false;
            for (int s : PortalPace.STEPS) known |= s == n.pace;
            if (!known) speeds.put(new JSONArray().put(String.valueOf(n.pace)).put(n.pace + "%"));
            rows.put(row("choice", "pace", c.getString(R.string.portal_pace)).put("now", String.valueOf(n.pace)).put("all", speeds)
                    .put("note", c.getString(R.string.portal_side_pace_note)));
            JSONArray places = new JSONArray(), does = new JSONArray();
            for (PortalZones z : PortalZones.values()) does.put(new JSONArray().put(z.id).put(n.zoneNames.get(z.ordinal())));
            int[] which = {R.string.portal_zone_top, R.string.portal_zone_middle, R.string.portal_zone_bottom};
            for (int i = 0; i < n.zones.length; i++) {
                places.put(row("choice", "zone" + i, c.getString(which[i])).put("now", n.zones[i].id).put("all", does));
            }
            rows.put(row("group", "zones", c.getString(R.string.portal_zone_all)).put("rows", places));
            PortalLook look = PortalLook.of(c);
            rows.put(row("level", "wall", c.getString(R.string.portal_side_wall)).put("now", String.valueOf(Math.round(look.wall * 100))));
            rows.put(row("level", "wallc", c.getString(R.string.portal_side_wall_color)).put("now", String.valueOf(Math.round(look.wallColor * 100))));
            if (n.more) rows.put(row("do", "jump", c.getString(R.string.portal_side_jump)));
            if (n.screen > 0) rows.put(row("do", "screen", c.getString(R.string.portal_side_screen, n.screen)));
            rows.put(row("do", "whole", c.getString(R.string.portal_live_whole)));
            rows.put(row("do", "turn", c.getString(R.string.portal_side_turn)));
            rows.put(toggle(c, "map", R.string.portal_live_map, n.map));
            rows.put(toggle(c, "reverse", R.string.portal_omni_reverse, n.reversed));
            rows.put(toggle(c, "hide", R.string.portal_live_hide, n.hide));
            rows.put(toggle(c, "lock", R.string.portal_live_lock, n.lock));
            return new JSONObject().put("say", c.getString(R.string.portal_side_say, n.name)).put("rows", rows);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static JSONObject row(String kind, String id, String words) throws JSONException {
        return new JSONObject().put("kind", kind).put("id", id).put("words", words);
    }

    private static JSONObject toggle(Context c, String id, int words, boolean on) throws JSONException {
        return row("switch", id, c.getString(words)).put("on", on);
    }
}
