package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;

import cc.joycreator.avatar.file.CharacterDoc;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which part (PARITY row 24; the pilot's body map with its path tabs, {@code stages.path} / {@code stages.crumbs}): the labelled
 * {@link BodyMap} and, beside it, the path from the character to the part in hand as tabs with a small preview each (tap one to back
 * out to it), then the parts that are not on the map (eyes, mouth, lids...) as chips. The phone shows all three on top of the card; a
 * tablet shows the map and the path in its rail and the chips on the card.
 */
public final class MapHeader extends LinearLayout {

    public interface Host {
        /** Put this part in hand; null = the whole character (nothing in hand). */
        void choose(String idOrNull);

        /** A zone with nothing in it was tapped: bring art in for it. */
        void addArtFor(String zone);

        /** The bar under the feet: Ground and walking. */
        void openGround();
    }

    public static final int FULL = 0, MAP_AND_PATH = 1, CHIPS_ONLY = 2;
    static final String[][] ZONES = {{"head", "head"}, {"body", "torso"}, {"armL", "armL"}, {"armR", "armR"}, {"legL", "legL"}, {"legR", "legR"}, {"tail", "tail"}};

    private final int mode;
    private final float dp;
    private final Thumbs thumbs = new Thumbs();
    private final BodyMap map;
    private final LinearLayout side, tabs, chips;

    public MapHeader(Context c, int mode) {
        super(c);
        this.mode = mode;
        dp = c.getResources().getDisplayMetrics().density;
        setOrientation(mode == MAP_AND_PATH ? VERTICAL : HORIZONTAL);
        map = new BodyMap(c);
        if (mode != CHIPS_ONLY) addView(map);
        side = new LinearLayout(c);
        side.setOrientation(VERTICAL);
        side.setGravity(Gravity.CENTER_VERTICAL);
        tabs = new LinearLayout(c);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        chips = new LinearLayout(c);
        if (mode != CHIPS_ONLY) side.addView(RoomChip.fadeEdges(scroll(tabs)));
        if (mode != MAP_AND_PATH) side.addView(RoomChip.fadeEdges(scroll(chips)));
        addView(side, mode == MAP_AND_PATH ? new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                : new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        setPadding(0, Math.round(4 * dp), 0, Math.round(8 * dp));
    }

    private HorizontalScrollView scroll(LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(getContext());
        hs.addView(row);
        return hs;
    }

    /** The zone a role belongs to, or null (a part that is not on the map). */
    /** A lid's chip picture: the drawn lid (the pilot's lid icon; the lower one upside down), or 0 for any other part. */
    static int lidIcon(String role) {
        return "lidU".equals(role) ? R.drawable.av_ic_lid_upper : "lidL".equals(role) ? R.drawable.av_ic_lid_lower : 0;
    }

    static String zoneOfRole(String role) {
        if ("body".equals(role)) return "body";
        for (String[] z : ZONES) if (z[1].equals(role)) return z[0];
        return null;
    }

    /** Is it standing on four legs: drawn that way ({@code settings.map}), or a stance on all fours is being worked on. */
    static boolean fourLegs(CharacterDoc doc, String poseEditing) {
        JSONObject st = doc.json.optJSONObject("settings");
        if (st != null && "four".equals(st.optString("map"))) return true;
        JSONObject pose = poseEditing == null ? null : cc.joycreator.avatar.file.Stances.find(doc.json, poseEditing);
        return pose != null && pose.has("fours");
    }

    /** The path from the character to the part in hand: the zone's part, the folders between (not sets), the part. Parents by id. */
    static List<CharacterDoc.Node> path(CharacterDoc doc, String inHand) {
        final Map<String, CharacterDoc.Node> parent = new HashMap<>();
        doc.walk((n, depth, p) -> {
            if (p != null) parent.put(n.id, p);
        });
        List<CharacterDoc.Node> up = new ArrayList<>();
        CharacterDoc.Node n = inHand == null ? null : doc.find(inHand);
        while (n != null && parent.containsKey(n.id)) {                      // (the root itself is the character's own tab)
            if (up.isEmpty() || !"set".equals(n.type) || zoneOfRole(n.role) != null) up.add(0, n);
            if (zoneOfRole(n.role) != null && !up.isEmpty() && up.get(0) == n) break;   // the zone's part is as far out as the path goes
            n = parent.get(n.id);
        }
        return up;
    }

    public void show(CharacterDoc doc, String inHand, String poseEditing, Host host) {
        if (doc == null) return;
        thumbs.use(doc);
        final Map<String, String> zoneNode = new HashMap<>();
        final Set<String> roles = new LinkedHashSet<>();
        final List<CharacterDoc.Node> others = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        doc.walk((n, depth, p) -> {
            String z = zoneOfRole(n.role);
            if (z != null && !zoneNode.containsKey(z)) zoneNode.put(z, n.id);
            else if (z == null && !n.role.isEmpty() && seen.add(n.role)) others.add(n);
        });
        List<CharacterDoc.Node> path = path(doc, inHand);
        String zoneInHand = null;
        for (CharacterDoc.Node q : path) if (zoneOfRole(q.role) != null) zoneInHand = zoneOfRole(q.role);
        final boolean four = fourLegs(doc, poseEditing);
        map.set(zoneNode.keySet(), zoneInHand, four, z -> {
            if ("ground".equals(z)) host.openGround();
            else if (zoneNode.containsKey(z)) host.choose(zoneNode.get(z));
            else host.addArtFor(z);
        });
        tabs.removeAllViews();
        Context c = getContext();
        String cname = doc.name.isEmpty() ? c.getString(R.string.avatar_untitled) : doc.name;
        List<String> ids = new ArrayList<>();
        ids.add("");                                                  // (the character's own tab)
        for (CharacterDoc.Node q : path) ids.add(q.id);
        int slide = RoomMotion.firstNew(shownPath, ids);              // the pilot's crumbs: the tabs from the first changed one slide in
        shownPath = ids;
        tabs.addView(tab(null, cname, path.isEmpty(), 0, host));
        for (int i = 0; i < path.size(); i++) {
            CharacterDoc.Node q = path.get(i);
            String z = zoneOfRole(q.role);
            String nm = z != null ? c.getString(BodyMap.label(z, four)) : RoleNames.of(q.role, q.name);
            tabs.addView(tab(q, nm, i == path.size() - 1, i + 1, host));
        }
        for (int i = slide; i < tabs.getChildCount(); i++) RoomAnim.crumbIn(tabs.getChildAt(i));
        chips.removeAllViews();
        for (CharacterDoc.Node n : others) {
            TextView chip = RoomChip.make(c, RoleNames.of(n.role, n.name), n.id.equals(inHand), c.getString(R.string.avatar_hover_part, RoleNames.of(n.role, n.name)), v -> host.choose(n.id));
            int lid = lidIcon(n.role);
            chips.addView(lid != 0 ? RoomChip.icon(chip, lid) : RoomChip.picture(chip, thumbs.ofDrawing(n, 64)));   // each with its picture (the look's part chips); a lid with a drawn lid (its art is a white shape that read as a box)
        }
        chips.setVisibility(chips.getChildCount() > 0 ? VISIBLE : GONE);
    }

    /** One path tab: a small preview and the name; the last is where you are (solid cyan), the others back out to themselves. */
    /** The path last shown (ids, "" for the character), so only the tabs that changed slide in. */
    private List<String> shownPath = new ArrayList<>();

    /** Backing out to tab {@code index}: the deeper tabs fold away into it (the pilot's crumbOut), then it is chosen. */
    private void backTo(int index, CharacterDoc.Node n, Host host) {
        Runnable go = () -> host.choose(n == null ? null : n.id);
        int last = tabs.getChildCount() - 1;
        if (index >= last) {
            go.run();
            return;
        }
        for (int i = index + 1; i <= last; i++) RoomAnim.crumbOut(tabs.getChildAt(i), i == last ? go : null);
    }

    private View tab(CharacterDoc.Node n, String name, boolean here, int index, Host host) {
        Context c = getContext();
        LinearLayout t = new LinearLayout(c);
        t.setGravity(Gravity.CENTER_VERTICAL);
        Bitmap pic = n == null ? null : thumbs.ofDrawing(n, 48);
        if (pic != null) {
            ImageView iv = new ImageView(c);
            iv.setImageBitmap(pic);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LayoutParams lp = new LayoutParams(Math.round(22 * dp), Math.round(22 * dp));
            lp.rightMargin = Math.round(4 * dp);
            t.addView(iv, lp);
        }
        String hover = here ? c.getString(R.string.avatar_hover_path_here, name) : c.getString(R.string.avatar_hover_path_back, name);
        TextView chip = RoomChip.make(c, name, here, hover, here ? null : v -> backTo(index, n, host));
        t.addView(chip);
        if (!here) t.setOnClickListener(v -> backTo(index, n, host));
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        return t;
    }
}
