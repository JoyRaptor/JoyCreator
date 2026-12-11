package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.lobby.SlantDrawable;
import com.fadcam.ui.type.Type;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.scene.ScenePath;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The panel's head (audit items 17, 18; the pilot's {@code #panelhead} in its stages layout, {@code stages.crumbs}, {@code stages.rail},
 * {@code cards.fold}'s shortcuts): the small {@link BodyMap} at the left; beside it the path from the character to the part in hand as
 * the lobby's slanted tabs (where you are = the room's purple gradient, bigger words; the parents dim raised tabs that back out to
 * themselves), with the Layers button at the end of that row; under it the four-way row (Set up / Arrange / Motion / Perform: the room
 * hands it in, {@link #setRail}); under that the card's own section titles as shortcuts when it has three or more ({@link #jumps}).
 * One head for every stage and for the layers list; the card under it scrolls on its own.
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

    /** The path tab's height and lean (the pilot's .crumb: 30 px, skewX(-17deg)); the lean's run is tan 17 deg x 30. */
    static final int TAB_H_DP = 30;
    static final float TAB_SLANT_DP = 9.2f;

    private final float dp;
    private final Thumbs thumbs = new Thumbs();
    private final BodyMap map;
    private final LinearLayout tabs, pathRow, jumpRow;
    private final HorizontalScrollView tabsScroll, jumpScroll;
    private final FrameLayout railSlot, tileSlot;
    private final FrameLayout lineSlot;

    public MapHeader(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        map = new BodyMap(c);
        LayoutParams mlp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.gravity = Gravity.CENTER_VERTICAL;
        mlp.rightMargin = px(10);                                            // (#panelhead gap: 10 px)
        addView(map, mlp);
        tileSlot = new FrameLayout(c);                                       // a scene's Scenes tile, in the body map's place (item 39)
        LayoutParams tlp = new LayoutParams(px(74), px(92));
        tlp.gravity = Gravity.CENTER_VERTICAL;
        tlp.rightMargin = px(10);
        addView(tileSlot, tlp);
        tileSlot.setVisibility(GONE);
        LinearLayout side = new LinearLayout(c);
        side.setOrientation(VERTICAL);
        side.setGravity(Gravity.CENTER_VERTICAL);
        pathRow = new LinearLayout(c);
        pathRow.setGravity(Gravity.CENTER_VERTICAL);
        tabs = new LinearLayout(c);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabsScroll = RoomChip.fadeEdges(new HorizontalScrollView(c));
        tabsScroll.addView(tabs);
        pathRow.addView(tabsScroll, new LayoutParams(0, px(TAB_H_DP + 2), 1f));
        side.addView(pathRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        railSlot = new FrameLayout(c);
        LayoutParams rl = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.topMargin = px(4);                                                // (.ptitle gap: 4 px)
        side.addView(railSlot, rl);
        jumpRow = new LinearLayout(c);
        jumpRow.setGravity(Gravity.CENTER_VERTICAL);
        jumpScroll = RoomChip.fadeEdges(new HorizontalScrollView(c));
        jumpScroll.addView(jumpRow);
        LayoutParams jl = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        jl.topMargin = px(6);
        side.addView(jumpScroll, jl);
        jumpScroll.setVisibility(GONE);
        lineSlot = new FrameLayout(c);                                       // a scene's one-line hint, under the four-way row (item 39)
        LayoutParams ll = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.topMargin = px(6);
        side.addView(lineSlot, ll);
        lineSlot.setVisibility(GONE);
        layersLine = new TextView(c);                                        // AVA-q: Layers' own line, as the pilot's panel head
        layersLine.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f);
        layersLine.setTextColor(Studio.INK_DIM);
        layersLine.setMaxLines(2);
        layersLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LayoutParams nl = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = px(6);
        side.addView(layersLine, nl);
        layersLine.setVisibility(GONE);
        addView(side, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        setPadding(px(12), px(8), px(12), px(8));                            // (#panelhead padding: 8 12)
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    /** The button at the end of the path's row (the pilot's Layers chip). */
    public void setTrailing(View v) {
        LayoutParams lp = new LayoutParams(px(32), px(RoomLook.CHIP_H_DP));   // the chip keeps Studio's 32 (look ruling 12-11: was the tab's 30)
        lp.leftMargin = px(8);
        pathRow.addView(v, lp);
        trailing = v;
    }

    private View trailing;

    /** The scene in hand (null = none): its name for the head, and the arguments of the latest {@link #show} to come back to. */
    private String sceneName;
    private final TextView layersLine;
    private boolean layersOn;
    private CharacterDoc lastDoc;
    private String lastInHand, lastPose;
    private Host lastHost;

    /** A scene in hand with nothing taken on its stage (see {@link #scene(String, String, boolean, Runnable)}). */
    public void scene(String name) {
        scene(name, null, false, null);
    }

    /**
     * A scene in hand (lane I, checklist item 39, PILOT_14): the head is the scene's own, not the character's: no body map, no path
     * of parts, no Layers button, no card shortcuts. The path is {@link ScenePath}: the scene's violet tab with the director's chair
     * and the scene's name (the pilot's scene tab, al-scene-room.js {@code stages.path}), and when something on the stage is taken
     * its tab after it, where you are; the scene's tab then backs out ({@code putDown}: the thing is put down, the scene in hand).
     * A null name puts the character's head back as it was.
     */
    public void scene(String name, String itemName, boolean itemTaken, Runnable putDown) {
        boolean was = sceneName != null;
        if (name == null && !was) return;
        Context c = getContext();
        List<ScenePath.Tab> want = name == null ? null
                : ScenePath.of(name, c.getString(R.string.avatar_path_scene_fallback), itemName, c.getString(R.string.avatar_path_item_fallback), itemTaken);
        if (name != null && was && want.equals(sceneTabs)) {
            scenePutDown = putDown;                                          // (the same tabs: only the way back may have changed)
            return;
        }
        sceneName = name;
        sceneTabs = want;
        scenePutDown = putDown;
        syncSceneTile();
        if (name == null) {
            map.setVisibility(railOnly ? GONE : VISIBLE);
            if (trailing != null) trailing.setVisibility(VISIBLE);
            if (lastDoc != null) show(lastDoc, lastInHand, lastPose, lastHost);
            jumpScroll.setVisibility(!railOnly && jumpsWanted && !layersOn ? VISIBLE : GONE);
            layersLine.setVisibility(!railOnly && layersOn ? VISIBLE : GONE);
            return;
        }
        map.setVisibility(GONE);
        if (trailing != null) trailing.setVisibility(GONE);
        jumpScroll.setVisibility(GONE);
        layersLine.setVisibility(GONE);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < want.size(); i++) ids.add(want.get(i).chair ? "scene" : "item");
        int slide = RoomMotion.firstNew(shownPath, ids);                     // the character's path slides the same way: only what changed comes in
        shownPath = ids;
        tabs.removeAllViews();
        for (int i = 0; i < want.size(); i++) {
            ScenePath.Tab t = want.get(i);
            LinearLayout tab = (LinearLayout) tab(null, t.label, t.here, i, null, null);
            if (t.chair) {
                ImageView chair = new ImageView(c);
                chair.setImageResource(R.drawable.av_scene_chair);
                chair.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LayoutParams lp = new LayoutParams(px(20), px(20));
                lp.rightMargin = px(6);
                tab.addView(chair, 0, lp);
                if (t.tappable()) {                                          // taking the scene back in hand
                    String hover = c.getString(R.string.avatar_hover_path_scene_back, t.label);
                    TooltipCompat.setTooltipText(tab, hover);
                    tab.setContentDescription(hover);
                    final int at = i;
                    tab.setOnClickListener(v -> {
                        if (ScenePath.tap(sceneTabs, at) != ScenePath.Tap.PUT_DOWN) return;
                        Runnable go = scenePutDown;
                        if (go == null) return;
                        for (int k = at + 1; k < tabs.getChildCount(); k++) RoomAnim.crumbOut(tabs.getChildAt(k), k == tabs.getChildCount() - 1 ? go : null);
                    });
                }
            }
            tabs.addView(tab);
        }
        for (int i = slide; i < tabs.getChildCount(); i++) RoomAnim.crumbIn(tabs.getChildAt(i));
        tabsScroll.post(() -> tabsScroll.fullScroll(FOCUS_RIGHT));
    }

    private List<ScenePath.Tab> sceneTabs;
    private Runnable scenePutDown;

    /** AVA-e: the scene's tab while one of its characters is worked on alone (null = no dive), and its way back. */
    private ScenePath.Tab diveTab;
    private Runnable diveBack;

    /**
     * AVA-e, the pilot's path with {@code R.dive}: "Meadow > Topps > Head". A character of the scene is worked on alone; its own head
     * and path stay as they are, after the scene's tab with the director's chair, which takes the scene back in hand
     * ({@code back}). A null name ends it.
     */
    public void dive(String name, Runnable back) {
        ScenePath.Tab t = name == null ? null : ScenePath.diveTab(name, getContext().getString(R.string.avatar_path_scene_fallback));
        diveBack = back;
        if (java.util.Objects.equals(t, diveTab)) return;
        diveTab = t;
        if (lastDoc != null && sceneName == null) show(lastDoc, lastInHand, lastPose, lastHost);
    }

    /** The dive's scene tab: dim, the chair before its name; a tap folds the character's tabs away into it and the scene is in hand. */
    private View diveTabView(ScenePath.Tab t) {
        Context c = getContext();
        LinearLayout tab = (LinearLayout) tab(null, t.label, false, 0, null, null);
        ImageView chair = new ImageView(c);
        chair.setImageResource(R.drawable.av_scene_chair);
        chair.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LayoutParams lp = new LayoutParams(px(20), px(20));
        lp.rightMargin = px(6);
        tab.addView(chair, 0, lp);
        String hover = c.getString(R.string.avatar_hover_path_dive_back, t.label);
        TooltipCompat.setTooltipText(tab, hover);
        tab.setContentDescription(hover);
        tab.setOnClickListener(v -> {
            if (ScenePath.tapDive(diveTab) != ScenePath.Tap.TO_SCENE) return;
            Runnable go = diveBack;
            if (go == null) return;
            int last = tabs.getChildCount() - 1;
            if (last < 1) {
                go.run();
                return;
            }
            for (int k = 1; k <= last; k++) RoomAnim.crumbOut(tabs.getChildAt(k), k == last ? go : null);
        });
        return tab;
    }

    /**
     * The scene's Scenes tile (left of the scene's tab and the four-way row, where the body map stands on a character) and the stage's
     * line (under the row, wrapping to a second line on a narrow panel), as the pilot's scene head. Null for both clears them (Perform has neither).
     * They show only while a scene is in hand and Perform is not the stage.
     */
    public void sceneTile(View tile, TextView line) {
        tileSlot.removeAllViews();
        lineSlot.removeAllViews();
        if (tile != null) tileSlot.addView(tile, new FrameLayout.LayoutParams(-1, -1));
        if (line != null) {
            line.setSingleLine(false);                               // the whole line: two lines on a narrow panel before any dots
            line.setMaxLines(2);                                     // (look ruling 12-11: words never end in dots where there's room)
            line.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.setPadding(0, 0, 0, 0);
            lineSlot.addView(line, new FrameLayout.LayoutParams(-1, -2));
        }
        syncSceneTile();
    }

    private void syncSceneTile() {
        boolean on = sceneName != null && !railOnly;
        tileSlot.setVisibility(on && tileSlot.getChildCount() > 0 ? VISIBLE : GONE);
        lineSlot.setVisibility(on && lineSlot.getChildCount() > 0 ? VISIBLE : GONE);
    }

    /** Perform's head is the four-way row only; the card's shortcuts (whether it asked for them) come back when it ends. */
    private boolean railOnly, jumpsWanted;

    /**
     * Perform (lane C, checklist item 30): only the four-way row shows, as the pilot's Perform head; the body map, the path with
     * the Layers button and the card's shortcuts are put away, and come back as they were.
     */
    public void railOnly(boolean on) {
        map.setVisibility(on || sceneName != null ? GONE : VISIBLE);
        pathRow.setVisibility(on ? GONE : VISIBLE);
        railOnly = on;
        syncSceneTile();
        jumpScroll.setVisibility(!on && jumpsWanted && !layersOn && sceneName == null ? VISIBLE : GONE);      // (the card's latest shortcuts, not the ones from before Perform)
        layersLine.setVisibility(!on && layersOn && sceneName == null ? VISIBLE : GONE);
    }

    public void setRail(View rail) {
        railSlot.removeAllViews();
        railSlot.addView(rail, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * The card's sections as shortcuts under the four-way row (the pilot shows them when a card has three or more): each a quiet
     * outlined chip with the section's short name; a tap scrolls the card to it. Fewer than three, or null: no row.
     */
    /**
     * Layers is up (AVA-q, the pilot's Layers head): its own line under the four-way row instead of the hidden card's shortcuts;
     * null puts the card's shortcuts back.
     */
    public void layersLine(String line) {
        layersOn = line != null;
        layersLine.setText(line == null ? "" : line);
        layersLine.setVisibility(layersOn && !railOnly && sceneName == null ? VISIBLE : GONE);
        jumpScroll.setVisibility(!layersOn && jumpsWanted && !railOnly && sceneName == null ? VISIBLE : GONE);
    }

    public void jumps(List<TextView> sections, java.util.function.Consumer<View> goTo) {
        jumpRow.removeAllViews();
        if (sections != null && sections.size() >= 3) {
            Context c = getContext();
            for (TextView s : sections) {
                String name = shortName(String.valueOf(s.getText()));
                TextView chip = new TextView(c);
                chip.setText(name);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                chip.setTextColor(Studio.INK_DIM);
                Type.body(chip, Type.MEDIUM);
                chip.setSingleLine(true);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(px(10), 0, px(10), 0);
                android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
                ring.setCornerRadius(px(999));
                ring.setStroke(Math.max(1, px(1)), Studio.LINE);                       // (.chip.jump: no fill, a 1 px line)
                chip.setBackground(ring);
                String hover = c.getString(R.string.avatar_hover_jump, String.valueOf(s.getText()));
                TooltipCompat.setTooltipText(chip, hover);
                chip.setContentDescription(hover);
                chip.setOnClickListener(v -> goTo.accept(s));
                com.fadcam.ui.faditor.SheetKit.press(chip);
                LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(RoomLook.CHIP_H_DP));   // Studio's chip height, 32 (look ruling 12-11: was 28)
                lp.rightMargin = px(6);
                jumpRow.addView(chip, lp);
            }
        }
        jumpsWanted = jumpRow.getChildCount() > 0;
        jumpScroll.setVisibility(jumpsWanted && !layersOn && !railOnly && sceneName == null ? VISIBLE : GONE);
        jumpScroll.scrollTo(0, 0);
    }

    /** The pilot's shortName: up to the first comma or colon, at most 18 letters. */
    static String shortName(String t) {
        t = t.split(",")[0].split(":")[0].trim();
        if (t.length() > 1 && t.equals(t.toUpperCase()) && !t.equals(t.toLowerCase()))
            t = t.charAt(0) + t.substring(1).toLowerCase();                  // a title kept in capitals ("YOUR FACE") reads as the others do
        return t.length() > 18 ? t.substring(0, 17) + "…" : t;
    }

    /** A lid's chip picture: the drawn lid (the pilot's lid icon; the lower one upside down), or 0 for any other part. */
    static int lidIcon(String role) {
        return "lidU".equals(role) ? R.drawable.av_ic_lid_upper : "lidL".equals(role) ? R.drawable.av_ic_lid_lower : 0;
    }

    /** The zone a role belongs to, or null (a part that is not on the map). */
    static String zoneOfRole(String role) {
        return PartPath.zoneOfRole(role);
    }

    /** Is it standing on four legs: drawn that way ({@code settings.map}), or a stance on all fours is being worked on. */
    static boolean fourLegs(CharacterDoc doc, String poseEditing) {
        JSONObject st = doc.json.optJSONObject("settings");
        if (st != null && "four".equals(st.optString("map"))) return true;
        JSONObject pose = poseEditing == null ? null : cc.joycreator.avatar.file.Stances.find(doc.json, poseEditing);
        return pose != null && pose.has("fours");
    }

    /** The path from the character to the part in hand ({@link PartPath#of}). */
    static List<CharacterDoc.Node> path(CharacterDoc doc, String inHand) {
        return PartPath.of(doc, inHand);
    }

    /** The parts of the part in hand that are not on the map (its eyes, lids...), as chips with their pictures; null when there are none. */
    static LinearLayout partChips(Context c, CharacterDoc doc, String inHand, Thumbs thumbs, Host host) {
        final List<CharacterDoc.Node> others = SubParts.of(doc, inHand, r -> zoneOfRole(r) != null);   // the part in hand's own parts (item 23)
        if (others.isEmpty()) return null;
        LinearLayout chips = new LinearLayout(c);
        for (CharacterDoc.Node n : others) {
            TextView chip = RoomChip.make(c, RoleNames.of(n.role, n.name), n.id.equals(inHand), c.getString(R.string.avatar_hover_part, RoleNames.of(n.role, n.name)), v -> host.choose(n.id));
            int lid = lidIcon(n.role);
            chips.addView(lid != 0 ? RoomChip.icon(chip, lid) : RoomChip.picture(chip, thumbs.ofDrawing(n, 64)));   // each with its picture (the look's part chips); a lid with a drawn lid (its art is a white shape that read as a box)
        }
        return chips;
    }

    /** Top-level parts that belong to no zone (the pilot's Extras box at the map's top right). */
    private static boolean hasExtras(CharacterDoc doc) {
        final boolean[] any = {false};
        final String[] root = {null};
        doc.walk((n, depth, p) -> {
            if (p == null) root[0] = n.id;
            else if (p.id.equals(root[0]) && zoneOfRole(n.role) == null && !holdsZone(n)) any[0] = true;
        });
        return any[0];
    }

    private static boolean holdsZone(CharacterDoc.Node n) {
        if (zoneOfRole(n.role) != null) return true;
        for (CharacterDoc.Node k : n.kids) if (holdsZone(k)) return true;
        return false;
    }

    public void show(CharacterDoc doc, String inHand, String poseEditing, Host host) {
        if (doc == null) return;
        lastDoc = doc;
        lastInHand = inHand;
        lastPose = poseEditing;
        lastHost = host;
        if (sceneName != null) return;                                  // a scene in hand: its head stays (item 39), the character's comes back with {@link #scene}(null)
        thumbs.use(doc);
        final Map<String, String> zoneNode = new HashMap<>();
        doc.walk((n, depth, p) -> {
            String z = zoneOfRole(n.role);
            if (z != null && !zoneNode.containsKey(z)) zoneNode.put(z, n.id);
        });
        CharacterDoc.Node torso = BodyPins.torso(doc);                  // the Body zone is the torso, as the pilot's zoneNode('body') (item 21)
        if (torso != null) zoneNode.put("body", torso.id);
        List<CharacterDoc.Node> path = path(doc, inHand);
        String zoneInHand = null;
        for (CharacterDoc.Node q : path) if (zoneOfRole(q.role) != null) zoneInHand = zoneOfRole(q.role);
        if (path.isEmpty() && torso != null) zoneInHand = "body";       // the whole character's card is the body's: its zone lit
        final boolean four = fourLegs(doc, poseEditing);
        Set<String> has = new HashSet<>(zoneNode.keySet());
        if (hasExtras(doc)) has.add("extra");
        map.set(has, zoneInHand, four, z -> {
            if ("ground".equals(z)) host.openGround();
            else if ("body".equals(z) && zoneNode.containsKey(z)) host.choose(null);   // the pilot's Body: the whole character's card
            else if (zoneNode.containsKey(z)) host.choose(zoneNode.get(z));
            else host.addArtFor(z);                                           // (an empty zone, or Extras: bring art in)
        });
        tabs.removeAllViews();
        Context c = getContext();
        String cname = doc.name.isEmpty() ? c.getString(R.string.avatar_untitled) : doc.name;
        PartPath.Feature feat = PartPath.feature(doc, inHand);          // a face part: Head > Eyes > Left eye, as the pilot's feature crumb
        List<String> ids = new ArrayList<>();
        if (diveTab != null) ids.add("scene");                        // (AVA-e: the scene's tab first)
        ids.add("");                                                  // (the character's own tab)
        for (CharacterDoc.Node q : path) {
            if (feat != null && q == feat.before) ids.add("f:" + feat.label);
            ids.add(q.id);
        }
        int slide = RoomMotion.firstNew(shownPath, ids);              // the pilot's crumbs: the tabs from the first changed one slide in
        shownPath = ids;
        if (diveTab != null) tabs.addView(diveTabView(diveTab));
        tabs.addView(tab(null, cname, path.isEmpty(), tabs.getChildCount(), host, thumbs.ofDrawing(doc.root, 48)));
        for (int i = 0; i < path.size(); i++) {
            CharacterDoc.Node q = path.get(i);
            if (feat != null && q == feat.before)                     // the feature's tab backs out to its first part (what the head's chip opens)
                tabs.addView(tab(feat.first, feat.label, false, tabs.getChildCount(), host, thumbs.ofDrawing(feat.first, 48)));
            String z = zoneOfRole(q.role);
            String nm = z != null ? c.getString(BodyMap.label(z, four)) : RoleNames.of(q.role, q.name);
            tabs.addView(tab(q, nm, i == path.size() - 1, tabs.getChildCount(), host, thumbs.ofDrawing(q, 48)));
        }
        for (int i = slide; i < tabs.getChildCount(); i++) RoomAnim.crumbIn(tabs.getChildAt(i));
        tabsScroll.post(() -> tabsScroll.fullScroll(FOCUS_RIGHT));    // (where you are stays in sight: the pilot scrolls the row to its end)
    }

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

    /**
     * One path tab, the lobby's slanted tab (the pilot's .crumb): a small preview and the name. Where you are: the room's purple
     * gradient, white words 16 sp extra bold. A parent: a dim raised tab, 12 sp bold, that backs out to it. The first stands straight
     * on its left side.
     */
    private View tab(CharacterDoc.Node n, String name, boolean here, int index, Host host, Bitmap pic) {
        Context c = getContext();
        LinearLayout t = new LinearLayout(c);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setBackground(new SlantDrawable(here ? Studio.ROOM_AVATAR : Studio.RAISED, here ? Studio.ROOM_AVATAR_DEEP : Studio.RAISED,
                TAB_SLANT_DP * dp, 5 * dp, index == 0, false));
        t.setPadding(px(index == 0 ? 8 : 10 + TAB_SLANT_DP / 2), 0, px(14 + TAB_SLANT_DP / 2), 0);
        if (pic != null) {
            ImageView iv = new ImageView(c);
            iv.setImageBitmap(pic);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LayoutParams lp = new LayoutParams(px(22), px(22));
            lp.rightMargin = px(5);
            t.addView(iv, lp);
        }
        TextView words = new TextView(c);
        words.setText(name);
        words.setSingleLine(true);
        words.setTextColor(here ? 0xFFFFFFFF : Studio.INK_DIM);
        words.setTextSize(TypedValue.COMPLEX_UNIT_SP, here ? 16 : 12);
        Type.display(words, here ? Type.EXTRA : Type.BOLD);
        words.setIncludeFontPadding(false);
        t.addView(words);
        String hover = here ? c.getString(R.string.avatar_hover_path_here, name) : c.getString(R.string.avatar_hover_path_back, name);
        if (!here) t.setOnClickListener(v -> backTo(index, n, host));
        t.setSelected(here);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(TAB_H_DP));
        lp.rightMargin = px(1);
        t.setLayoutParams(lp);
        return t;
    }
}
