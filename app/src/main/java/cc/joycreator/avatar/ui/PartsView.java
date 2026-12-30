package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterDoc;
import org.json.JSONObject;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * "Parts" (spec A2): the character part by part. A row of the parts the file names (head, arms, legs, tail ...), and
 * the card for the part in hand, which follows the four stages: Set up shows the part's drawings (a tap tries one on
 * the picture without changing the file), Arrange shows the stack (in front or behind), Motion and Perform say what
 * they are for. The big labelled body map replaces the row later; the card stays.
 */
public final class PartsView extends ScrollView {

    public interface Host {
        void inHand(String id);

        /** Look at one drawing of a set on the stage without changing the file; kid null puts it back. */
        void tryDrawing(String setId, String kidId);

        /** One step in the stack: -1 back one, +1 forward one, Integer.MIN_VALUE very back, Integer.MAX_VALUE very front. */
        void restack(String id, int by);

        /** The ids of what is drawn now, back to front (the picture's own draw list); empty before the first picture. */
        default List<String> drawOrder() {
            return new ArrayList<>();
        }

        /** In front or behind for a whole part or a part in a stance: one named undo step. */
        default void stackEdit(String stepName, String nodeId, cc.joycreator.avatar.file.Stack.Step step) {
        }

        /** Reshape with pins is on for the part in hand. */
        default boolean reshaping() {
            return false;
        }

        default void reshape(boolean on) {
        }

        /** "removeLast" (the last pin dropped in this pose) or "again" (every pin back). */
        default void reshapeAction(String what) {
        }

        /** "squash" (flatten shut, instead of a hinge) or "everywhere" (this way of talking at every head angle): one named undo step. */
        default void mouthAction(String nodeId, String action) {
        }

        /** Pick a sheet of mouths: cut, sorted by sound and put on at every head angle, one named undo step. */
        default void mouthSheet() {
        }

        /** This drawing says that sound; one that came from a sheet does at every angle. One named undo step. */
        default void mouthSays(String nodeId, String sound) {
        }

        /** Try a sound, on Set up: the mouth says this shape (null = off), shown on the stage without a step. */
        default void tryVis(String shape) {
        }

        /** Try: talk, on Set up: the mouth open this much (0 = off), shown on the stage without a step. */
        default void tryMouth(double v) {
        }

        /** "What it is": rename the part (asks for the name) or take it out (asks first): one named undo step each. */
        default void renameNode(String nodeId) {
        }

        default void removeNode(String nodeId) {
        }

        /** AVA-k "Edit in JoyBrush": save, send this part's drawing to JoyBrush; its Export menu brings the painting back as one step. */
        default void editInJoyBrush(String nodeId) {
        }

        /** "What is this?": the person said which part of the body this layer is ({@code PartOps.ROLE_CHOICES}); one named undo step. */
        default void setRole(String nodeId, String role) {
        }

        /** What Motion and the eyes' card write through (null: none). */
        default MotionSections.Host motion() {
            return null;
        }

        /** "One long card per part" (Menu): Set up and Arrange show everything about the part on one card, Motion included. */
        default boolean longCard() {
            return false;
        }

        /** The pose renderer Motion's card reads (only the long card asks for it here). */
        default PoseRenderer renderer() {
            return null;
        }

        /** The stance row and card on Arrange. */
        StanceCard.Host stances();

        /** The part's move, turn and size as {dx, dy, degrees, scale} for the readout; null when the host cannot say. */
        default double[] placement(String id) {
            return null;
        }

        /** Sets the part's turn (degrees) and size (1 = as drawn); NaN leaves one of them as it is. One named undo step. */
        default void fit(String id, double rot, double sc) {
        }

        /** "Put it back": clears the part's move, turn and size, as one step. */
        void putBack(String id);

        /** Guess pins again from the pixels: "fan" (a limb's drawings), "mouth", "swing"; one named undo step. */
        void guessPins(String nodeId, String kind);

        /** Match the angles of this head (the landmarks screen). */
        void openLandmarks(String setId);

        /** The landmarks, on these two drawings of the set (a tap on the angle pad's diamond between them). */
        void openLandmarks(String setId, String a, String b);

        /** A finger drags across a turning set's pad: show it turned to x, y ({@code xy} null: the finger lifted). */
        default void turnPad(String setId, String dial, double[] xy) {
        }

        /** Any edit of one part as ONE named undo step (masks, carried by, looks, mirror, a drawing's side). */
        default void partEdit(String stepName, String nodeId, LimbSections.Edit e) {
        }

        /** Pick a picture from the phone and put it in this look (one undo step). */
        default void changePicture(String lookId) {
        }

        /** Pick a picture and add it as the body's angle for this view (BodyViews.VIEWS); one undo step. */
        default void addBodyAngle(String setId, String view) {
        }

        /** Where the part is when everything under it is drawn: [x0, y0, x1, y1], or null. */
        default double[] bounds(String id) {
            return null;
        }

        /** Set up's Shapes (row 16): the named shape whose pins are on the picture, or null. */
        default String posingShape() {
            return null;
        }

        /** Put a named shape's pins on the picture to pose it; null = Done posing. */
        default void poseShape(String shapeId) {
        }

        /** Ask for a name (a shape's, a button's). */
        default void askNameOrNone(String title, String initial, java.util.function.Consumer<String> then) {
        }

        default void askName(String title, String initial, java.util.function.Consumer<String> then) {
        }

        /** The panel's head (body map, path, the card's shortcuts) the card keeps up to date; null = none. */
        default MapHeader panelHead() {
            return null;
        }

        /** The stance being worked on (the map is drawn on four legs in an all-fours stance), or null. */
        default String poseEditing() {
            return null;
        }

        /** A zone of the body map with nothing in it: bring art in for it. */
        default void addArtFor(String zone) {
        }

        /** The bar under the feet on the body map: Ground and walking. */
        default void openGround() {
        }

        /** Face pins for the part in hand (the face session's section), or null where they do not belong. */
        default android.view.View facePinsSection(CharacterDoc.Node node) {
            return null;
        }

        /** See it flipped (the whole character's card): the still picture shown turned round while building; no undo step. */
        default boolean seeFlipped() {
            return false;
        }

        default void setSeeFlipped(boolean on) {
        }
    }

    private final Host host;
    private final Thumbs thumbs = new Thumbs();
    private final float dp;
    private final LinearLayout column;
    private String trying;   // the drawing being tried, per the part in hand
    private CharacterDoc shownDoc;
    private String shownId;
    private int shownStage;

    private final ArrangeSections.Host more = new ArrangeSections.Host() {
        public void partEdit(String stepName, String nodeId, LimbSections.Edit e) {
            host.partEdit(stepName, nodeId, e);
        }

        public void tryDrawing(String setId, String kidId) {
            trying = kidId;
            host.tryDrawing(setId, kidId);
        }

        public void changePicture(String lookId) {
            host.changePicture(lookId);
        }

        public void addBodyAngle(String setId, String view) {
            host.addBodyAngle(setId, view);
        }

        public double[] bounds(String id) {
            return host.bounds(id);
        }

        public void again() {
            show(shownDoc, shownId, shownStage);
        }
    };

    /** Set up's head angles (row 6) work through the same doors, plus Rename. */
    private final AngleSections.Host angleHost = new AngleSections.Host() {
        public void partEdit(String stepName, String nodeId, LimbSections.Edit e) {
            more.partEdit(stepName, nodeId, e);
        }

        public void tryDrawing(String setId, String kidId) {
            more.tryDrawing(setId, kidId);
        }

        public double[] bounds(String id) {
            return host.bounds(id);
        }

        public void rename(String nodeId) {
            host.renameNode(nodeId);
        }

        public void again() {
            more.again();
        }

        public void turnPad(String setId, String dial, double[] xy) {
            host.turnPad(setId, dial, xy);
        }

        public void between(String setId, String a, String b) {
            host.openLandmarks(setId, a, b);
        }
    };

    /** Set up's Shapes (row 16). */
    private final ShapeSections.Host shapeHost = new ShapeSections.Host() {
        public void partEdit(String stepName, String nodeId, LimbSections.Edit e) {
            host.partEdit(stepName, nodeId, e);
        }

        public double[] bounds(String id) {
            return host.bounds(id);
        }

        public String posingShape() {
            return host.posingShape();
        }

        public void poseShape(String shapeId) {
            host.poseShape(shapeId);
        }

        public void askName(String title, String initial, java.util.function.Consumer<String> then) {
            host.askName(title, initial, then);
        }

        public void askNameOrNone(String title, String initial, java.util.function.Consumer<String> then) {
            host.askNameOrNone(title, initial, then);
        }

        public void again() {
            more.again();
        }
    };

    /** The body map and path tabs: choosing goes through the host's part in hand (a tap on the part in hand would put it away). */
    public final MapHeader.Host mapHost = new MapHeader.Host() {
        public void choose(String id) {
            if (id == null) {
                if (shownId != null) host.inHand(shownId);
            } else if (!id.equals(shownId)) host.inHand(id);
        }

        public void addArtFor(String zone) {
            host.addArtFor(zone);
        }

        public void openGround() {
            host.openGround();
        }
    };

    public PartsView(Context c, Host host) {
        super(c);
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        column = new CardColumns(c);                                  // (two columns of sections on a wide card)
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(px(12), px(4), px(12), px(16));
        addView(column, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    /** The drawing being looked at, set from outside (Mend its pins on Motion opens Set up with it). */
    public void setTrying(String kidId) {
        trying = kidId;
    }

    /** Forget the drawing being tried (the stage was told separately). */
    public void clearTrying() {
        trying = null;
    }

    public void show(CharacterDoc doc, String inHandId, int stage) {
        showCard(doc, inHandId, stage);
        ChipIcons.applyTo(column);                                     // the pilot's icon on every chip that has one there (audit item 16)
        CardColumns.evenLabels(column);                                // one label column width per card (audit item 25)
        MapHeader head = host.panelHead();
        if (head != null) {                                            // the panel's head: which part, and this card's sections as shortcuts
            head.show(doc, inHandId, host.poseEditing(), mapHost);
            head.jumps(sections(), this::scrollToSection);
        }
        CharacterDoc.Node folded = shownDoc == null || shownId == null ? null : shownDoc.find(shownId);
        CardFolds.apply(getContext(), (folded == null || folded.role == null ? "whole" : folded.role) + "|" + stage, sections(), dp);   // AVA-q3: titles fold, as the pilot's
    }

    /** The card's section titles, top to bottom (every label made with {@link RoomType#label} is one). */
    List<TextView> sections() {
        List<TextView> out = new ArrayList<>();
        collectSections(column, out);
        return out;
    }

    private static void collectSections(ViewGroup g, List<TextView> out) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof TextView && Boolean.TRUE.equals(v.getTag(R.id.avatar_section_start))) out.add((TextView) v);
            else if (v instanceof CardColumns) collectSections((ViewGroup) v, out);           // (a wide card's two columns)
            else if (v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.VERTICAL && v.getTag(R.id.avatar_section_start) == null) collectSections((ViewGroup) v, out);
        }
    }

    /** A shortcut's tap: the card scrolls so that section's title sits at the top (the pilot: 4 px under the top). */
    private void scrollToSection(View label) {
        CardFolds.open(label);                                         // (a folded section opens first, as the pilot's shortcut)
        android.graphics.Rect r = new android.graphics.Rect();
        label.getDrawingRect(r);
        offsetDescendantRectToMyCoords(label, r);
        smoothScrollTo(0, Math.max(0, r.top - px(4)));
    }

    private void showCard(CharacterDoc doc, String inHandId, int stage) {
        thumbs.use(doc);
        shownDoc = doc;
        shownId = inHandId;
        shownStage = stage;
        column.removeAllViews();

        // which part: the body map and the path live in the panel's head (items 17, 18); the card starts with the part's own tools
        CharacterDoc.Node node = inHandId == null ? null : doc.find(inHandId);
        if (node == null && stage == 1) node = BodyPins.torso(doc);   // Arrange with nothing taken starts on the body, as the pilot (its selection is the body zone), never an empty card
        if (node == null) {
            if (stage == 0) wholeCard(doc);                     // the whole character's card is the body's, as the pilot's (item 21)
            else column.addView(body(getContext().getString(R.string.avatar_pick_a_part)));
            return;
        }
        if (stage < 2 && host.longCard()) {                     // the earlier layout: everything about the part on one card
            column.addView(heading(RoleNames.of(node.role, node.name)));
            setUp(doc, node);
            column.addView(heading(getContext().getString(R.string.avatar_stage_2)));
            arrange(doc, node);
            if (host.motion() != null) {
                column.addView(heading(getContext().getString(R.string.avatar_stage_3)));
                MotionSections.add(getContext(), column, doc, node, host.renderer(), host.motion());
            }
            return;
        }
        switch (stage) {
            case 0:
                setUp(doc, node);
                break;
            case 1:
                arrange(doc, node);
                break;
            case 2:
                column.addView(body(getContext().getString(R.string.avatar_ask_stage_3)));
                break;
            default:
                column.addView(body(getContext().getString(R.string.avatar_ask_stage_4)));
        }
    }

    // ── Set up: the whole character (audit item 21, the pilot's bodyCard) ──────────────────────────

    /**
     * Nothing in hand on Set up: the body's card, in the pilot's Set up order: Your face (face pins can pull the body too), Which
     * way it faces (Drawn facing Left / Front / Right, See it flipped), Limbs (every arm and leg with its picture), Ground and
     * walking, Its own turn drawings. The picture shows the body's pins (Chest with its ring, Size, Hips, Ground: {@link BodyPins}).
     */
    private void wholeCard(CharacterDoc doc) {
        Context c = getContext();
        CharacterDoc.Node torso = BodyPins.torso(doc);
        android.view.View face = torso == null ? null : host.facePinsSection(torso);
        if (face != null) column.addView(face);
        org.json.JSONObject st = doc.json.optJSONObject("settings");
        final String facing = st == null ? "front" : st.optString("facing", "front");
        column.addView(label(c.getString(R.string.avatar_which_way)));
        String hover = c.getString(R.string.avatar_hover_facing);
        column.addView(RoomSeg.make(c, c.getString(R.string.avatar_drawn_facing), new RoomSeg.Option[]{
                new RoomSeg.Option("left", c.getString(R.string.avatar_facing_left), hover, R.drawable.av_ic_face_left),
                new RoomSeg.Option("front", c.getString(R.string.avatar_facing_front), hover, R.drawable.av_ic_face_front),
                new RoomSeg.Option("right", c.getString(R.string.avatar_facing_right), hover, R.drawable.av_ic_face_right)}, facing, v -> {
            if (host.motion() != null) host.motion().setValue(null, "settings.facing", v, c.getString(R.string.avatar_step_facing));
        }));
        LinearLayout flip = new LinearLayout(c);
        final boolean flipped = host.seeFlipped();
        flip.addView(chip(c.getString(R.string.avatar_see_flipped), flipped, v -> {
            host.setSeeFlipped(!flipped);
            show(doc, null, 0);
        }, c.getString(R.string.avatar_hover_see_flipped)));
        column.addView(flip);
        List<CharacterDoc.Node> limbs = new ArrayList<>();
        doc.walk((n, depth, p) -> {
            if ("set".equals(n.type) && "reach".equals(n.pickBy) && n.json.optJSONObject("pick") != null && n.json.optJSONObject("pick").has("hand")) limbs.add(n);
        });
        if (!limbs.isEmpty()) {
            column.addView(label(c.getString(R.string.avatar_limbs)));
            LinearLayout row = new LinearLayout(c);
            for (CharacterDoc.Node q : limbs) {
                String name = RoleNames.of(q.role, q.name);
                TextView t = (TextView) chip(name, false, v -> host.inHand(q.id), c.getString(R.string.avatar_hover_part, name));
                row.addView(RoomChip.picture(t, thumbs.ofDrawing(q, 64)));
            }
            HorizontalScrollView hs = RoomChip.fadeEdges(new HorizontalScrollView(c));
            hs.addView(row);
            column.addView(hs);
        }
        LinearLayout ground = new LinearLayout(c);
        ground.addView(chip(c.getString(R.string.avatar_map_ground), false, v -> host.openGround(), c.getString(R.string.avatar_hover_ground_card)));
        column.addView(ground);
        if (torso != null) ArrangeSections.bodyAngles(c, column, torso, more, dp);
    }

    // ── Set up: its drawings ──────────────────────────────────────────────────────────────────────

    /** The list of parts this layer could be; the choice goes to the host as one undo step. */
    private void askRole(CharacterDoc.Node node) {
        final String[][] choices = cc.joycreator.avatar.file.PartOps.ROLE_CHOICES;
        String[] labels = new String[choices.length];
        for (int i = 0; i < choices.length; i++) labels[i] = choices[i][1];
        com.fadcam.ui.faditor.StudioDialog.builder(getContext()).kind(DialogKind.PICK)
                .setTitle(getContext().getString(R.string.avatar_what_is_title, node.name.isEmpty() ? node.id : node.name))
                .setItems(labels, (d, which) -> host.setRole(node.id, choices[which][0]))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * Set up, in the pilot's order (audit items 22-25): the part's own tools first (the head's angles pad, a limb's drawings
     * strip with Resting pose and Flip elbow, an eye's Eyelids), then its pins and shapes, and at the bottom the colour sets
     * and What is this / Rename / Remove.
     */
    private void setUp(CharacterDoc doc, CharacterDoc.Node node) {
        if (EyeSections.isEye(node) && host.motion() != null) {
            CharacterDoc.Node headSet = headOf(doc);
            AngleSections.badgeAndPad(getContext(), column, headSet, trying, angleHost, dp);        // FRONTAL and the small turn pad, as the pilot's backToHead (item 24)
            EyeSections.add(getContext(), column, doc, host.motion(), eyesOnShow(doc, headSet), dp);   // an eye starts with its Eyelids
        }
        boolean drawings = "set".equals(node.type) && !node.kids.isEmpty();
        if (drawings) drawings(doc, node);
        boolean head = "head".equals(node.role) || "turn".equals(node.pickBy);
        if (head) onThisAngle(doc, node);                                                   // the head: the face features in the angle on show (item 22)
        LinearLayout own = head ? null : MapHeader.partChips(getContext(), doc, node.id, thumbs, mapHost);   // its eyes, lids... (they were a row under the path)
        if (own != null) {
            column.addView(label(getContext().getString(R.string.avatar_its_parts)));
            HorizontalScrollView ownScroll = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
            ownScroll.addView(own);
            column.addView(ownScroll);
        }
        partTools(doc, node);
        if (!drawings) column.addView(body(getContext().getString(R.string.avatar_ask_stage_1)));
        if (host.motion() instanceof ToneSections.Host) {                                    // colour sets (row 14)
            ToneSections.add(getContext(), column, doc, (ToneSections.Host) host.motion(), dp);
            ToneSections.partToggle(getContext(), column, doc, node, (ToneSections.Host) host.motion(), dp);
        }
        column.addView(label(getContext().getString(R.string.avatar_what_it_is)));
        LinearLayout what = new LinearLayout(getContext());                  // What it is: its name, and a way to take it out
        what.addView(RoomChip.go((TextView) chip(getContext().getString(R.string.avatar_what_is_this), false, v -> askRole(node), getContext().getString(R.string.avatar_hover_what_is_this), R.drawable.av_ic_wand)));   // the pilot: wand, go-coloured
        what.addView(chip(getContext().getString(R.string.avatar_rename), false, v -> host.renameNode(node.id), getContext().getString(R.string.avatar_hover_rename)));
        if (cc.joycreator.avatar.intake.PartReturnSwap.artOf(node.json) != null) {                          // a part with a drawing can be painted in JoyBrush
            what.addView(chip(getContext().getString(R.string.avatar_edit_in_joybrush), false, v -> host.editInJoyBrush(node.id), getContext().getString(R.string.avatar_hover_edit_in_joybrush), R.drawable.av_ic_image));
        }
        what.addView(chip(getContext().getString(R.string.avatar_remove), false, v -> host.removeNode(node.id), getContext().getString(R.string.avatar_hover_remove), R.drawable.av_ic_trash));
        HorizontalScrollView whatScroll = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
        whatScroll.setHorizontalScrollBarEnabled(false);
        whatScroll.addView(what);
        column.addView(whatScroll);
    }

    /** The head of the character (the first part with the head role), or null. */
    private static CharacterDoc.Node headOf(CharacterDoc doc) {
        final CharacterDoc.Node[] found = {null};
        doc.walk((n, depth, p) -> {
            if (found[0] == null && "head".equals(n.role)) found[0] = n;
        });
        return found[0];
    }

    /** The eyes drawn at the head's angle on show (the pilot's featureNodes of curView), or null when the head has no angles to tell apart. */
    private List<CharacterDoc.Node> eyesOnShow(CharacterDoc doc, CharacterDoc.Node head) {
        if (head == null || !AngleSections.applies(head)) return null;
        List<CharacterDoc.Node> out = new ArrayList<>();
        for (AngleFeatures.Feature f : AngleFeatures.in(AngleFeatures.view(doc, head, trying)))
            if ("Eyes".equals(f.label)) for (CharacterDoc.Node n : f.nodes) EyeSections.collectEyes(n, out);
        return out;
    }

    /**
     * The head card's "On this angle" (the pilot's headCard feats, {@link AngleFeatures}): a chip per face feature found in the
     * drawing on show, with the picture of its first part; a tap takes that part in hand. "Face parts" for a head with one drawing.
     */
    private void onThisAngle(CharacterDoc doc, CharacterDoc.Node head) {
        List<AngleFeatures.Feature> feats = AngleFeatures.in(AngleFeatures.view(doc, head, trying));
        if (feats.isEmpty()) return;
        boolean angles = "set".equals(head.type) && !head.kids.isEmpty();
        column.addView(label(getContext().getString(angles ? R.string.avatar_on_this_angle : R.string.avatar_face_parts)));
        LinearLayout row = new LinearLayout(getContext());
        for (AngleFeatures.Feature f : feats) {
            CharacterDoc.Node first = f.nodes.get(0);
            TextView t = (TextView) chip(f.label, false, v -> host.inHand(first.id), getContext().getString(R.string.avatar_hover_open_feature, f.label));
            row.addView(RoomChip.picture(t, thumbs.ofDrawing(first, 64)));
        }
        HorizontalScrollView hs = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
        hs.addView(row);
        column.addView(hs);
    }

    /** The tools any part has after its own: eyes, features and mouths, pins, carried by, round and named shapes. */
    private void partTools(CharacterDoc doc, CharacterDoc.Node node) {
        if (FeatureSections.applies(node) && host.motion() != null) FeatureSections.add(getContext(), column, doc, node, host.motion(), dp);
        if (MouthSections.isMouth(node) && host.motion() != null) {
            MouthSections.add(getContext(), column, node, host.motion(), host, dp);
            MouthSections.sheet(getContext(), column, host, dp);
        } else if ("head".equals(node.role) && MouthSections.none(node)) MouthSections.sheet(getContext(), column, host, dp);
        column.addView(body(getContext().getString(R.string.avatar_pins_hint)));
        // pins guessed from the pixels, one tap to guess again
        LinearLayout guess = new LinearLayout(getContext());
        if ("reach".equals(node.pickBy) && !LimbSections.applies(node))           // (a limb has Guess pins again beside Resting pose: item 23)
            guess.addView(chip(getContext().getString(R.string.avatar_guess_pins), false, v -> host.guessPins(node.id, "fan"), getContext().getString(R.string.avatar_hover_guess_fan)));
        if ("mouth".equals(node.role))
            guess.addView(chip(getContext().getString(R.string.avatar_guess_hinge), false, v -> host.guessPins(node.id, "mouth"), getContext().getString(R.string.avatar_hover_guess_mouth)));
        if (node.json.optJSONObject("swing") != null)
            guess.addView(chip(getContext().getString(R.string.avatar_guess_pins), false, v -> host.guessPins(node.id, "swing"), getContext().getString(R.string.avatar_hover_guess_swing)));
        if (guess.getChildCount() == 0 && !"set".equals(node.type) && "art".equals(node.type) && node.role != null && !node.role.isEmpty()) {
            String kind = "mouth".equals(node.role) ? "mouth" : "tail".equals(node.role) ? "swing:bendy" : null;      // "Pin it again" for a part that has a guess to redo
            if (kind != null)
                guess.addView(chip(getContext().getString(R.string.avatar_pin_again), false, v -> host.guessPins(node.id, kind), getContext().getString(R.string.avatar_hover_pin_again)));
        }
        if (guess.getChildCount() > 0) column.addView(guess);
        android.view.View facePins = host.facePinsSection(node);                    // (a point of your face pulls a pin: FACE-1)
        if (facePins != null) column.addView(facePins);
        ArrangeSections.carriedBy(getContext(), column, doc, node, more, dp);              // row 19, any part
        ArrangeSections.bodyAngles(getContext(), column, node, more, dp);                  // row 33, the body only
        RoundSections.add(getContext(), column, doc, node, more, dp);                      // row 21, round shape per layer
        ShapeSections.add(getContext(), column, doc, node, shapeHost, dp);                 // row 16, named shapes
    }

    /** A part with drawings: the head's angles pad first, a limb's strip with its pose tools, then its looks and sounds. */
    private void drawings(CharacterDoc doc, CharacterDoc.Node node) {
        final boolean turns = "turn".equals(node.pickBy);
        if (turns) AngleSections.add(getContext(), column, node, trying, angleHost, dp);        // row 6: a head starts with Its angles
        if (!turns) drawingStrip(doc, node);                  // (a head's drawings are the pad's dots, as the pilot's: no strip)
        if (!turns) AngleSections.add(getContext(), column, node, trying, angleHost, dp);      // row 6: the angles pad and this angle's tools
        drawingsRest(doc, node);
    }

    /** Its drawings: a tile per drawing; a tap tries it on the picture without changing the file. */
    private void drawingStrip(CharacterDoc doc, CharacterDoc.Node node) {
        column.addView(label(getContext().getString(R.string.avatar_its_drawings)));
        HorizontalScrollView scroll = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(getContext());
        final boolean limbSet = LimbSections.applies(node);
        int number = 0;
        for (CharacterDoc.Node k : node.kids) {
            number++;
            final String name = (limbSet ? number + ". " : "") + (k.name.isEmpty() ? k.id : k.name);
            boolean on = k.id.equals(trying);
            row.addView(tile(thumbOf(k), name, on, v -> {
                trying = k.id.equals(trying) ? null : k.id;
                host.tryDrawing(node.id, trying);
                show(doc, node.id, 0);
            }, getContext().getString(R.string.avatar_hover_try, name)));
        }
        scroll.addView(row);
        column.addView(scroll);
    }

    /** After the drawings: a limb's pose tools, its looks, a mouth's sounds, the landmarks. */
    private void drawingsRest(CharacterDoc doc, CharacterDoc.Node node) {
        final boolean limbSet = LimbSections.applies(node);
        if (limbSet && host.motion() instanceof LimbSections.Host)
            LimbSections.setUp(getContext(), column, doc, node, trying, (LimbSections.Host) host.motion(), more, dp);
        if (limbSet) PinNameChips.limb(getContext(), column, node, shapeHost, dp);
        ArrangeSections.looks(getContext(), column, doc, node, trying, more, dp);
        if ("viseme".equals(node.pickBy) && host.motion() != null) {                  // a mouth with one drawing per sound
            final String[] sounds = {"Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "F", "L", "S", "D", "R", "Uh", "Smile", "Surprised"};
            if (trying != null) {
                column.addView(label("This is the sound"));
                LinearLayout snd = new LinearLayout(getContext());
                String cur = "";
                for (CharacterDoc.Node k : node.kids) if (k.id.equals(trying)) cur = k.json.optString("shape", "");
                final String tid = trying;
                for (String sName : sounds)
                    snd.addView(chip(sName, sName.equals(cur), v -> host.mouthSays(tid, sName), "The sound this drawing is, for the voice to pick"));
                HorizontalScrollView ss = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
                ss.setHorizontalScrollBarEnabled(false);
                ss.addView(snd);
                column.addView(ss);
            }
            column.addView(label("Try a sound"));
            LinearLayout tr = new LinearLayout(getContext());
            for (CharacterDoc.Node k : node.kids) {
                final String sh = k.json.optString("shape", "");
                if (!sh.isEmpty()) tr.addView(chip(sh, false, v -> host.tryVis(sh), "Say it: the mouth shows this shape"));
            }
            tr.addView(chip("Stop", false, v -> host.tryVis(null), "Back to the still mouth"));
            HorizontalScrollView ts = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
            ts.setHorizontalScrollBarEnabled(false);
            ts.addView(tr);
            column.addView(ts);
        }
        if ("turn".equals(node.pickBy) && node.kids.size() > 1) {
            LinearLayout lm = new LinearLayout(getContext());
            lm.addView(chip(getContext().getString(R.string.avatar_marks_title), false, v -> host.openLandmarks(node.id), getContext().getString(R.string.avatar_hover_marks_open)));
            column.addView(lm);
        }
    }

    // ── Arrange: in front or behind ───────────────────────────────────────────────────────────────

    private void fitSection(CharacterDoc.Node node) {
        column.addView(label(getContext().getString(R.string.avatar_size_and_turn)));
        column.addView(body(getContext().getString(R.string.avatar_box_hint)));
        double[] n = host.placement(node.id);
        if (n == null) {                                                  // a host that cannot say: the old way, always there
            column.addView(putBackRow(node));
            return;
        }
        final String id = node.id;                                        // Size and Turn by number, for a thumb that cannot hold a corner still (one undo step each)
        column.addView(MotionSections.slider(getContext(), getContext().getString(R.string.avatar_fit_size), 20, 300, 1, n[3] * 100, v -> Math.round(v) + "%",
                getContext().getString(R.string.avatar_hover_fit_size), v -> host.fit(id, Double.NaN, v / 100), dp));
        column.addView(MotionSections.slider(getContext(), getContext().getString(R.string.avatar_fit_turn), -180, 180, 1, n[2], v -> Math.round(v) + "\u00b0",
                getContext().getString(R.string.avatar_hover_fit_turn), v -> host.fit(id, v, Double.NaN), dp));
        if (!node.json.has("limb") && !LimbSections.applies(node)) ArrangeSections.mirror(getContext(), column, node, more, dp);      // row 23 (not a drawing inside a limb)
        if (n[0] == 0 && n[1] == 0 && n[2] == 0 && n[3] == 1) return;
        column.addView(body(readout(n, getContext().getString(R.string.avatar_fit_moved))));
        column.addView(putBackRow(node));
    }

    /** The part's own numbers as a person reads them: moved, turned, size. */
    static String readout(double[] n, String pattern) {
        return String.format(java.util.Locale.US, pattern, Math.round(n[0]), Math.round(n[1]), Math.round(n[2]), Math.round(n[3] * 100));
    }

    private View putBackRow(CharacterDoc.Node node) {
        LinearLayout box = new LinearLayout(getContext());
        box.setPadding(0, px(8), 0, 0);
        box.addView(chip(getContext().getString(R.string.avatar_put_back), false, v -> host.putBack(node.id), getContext().getString(R.string.avatar_hover_put_back)));
        return box;
    }

    private void arrange(CharacterDoc doc, CharacterDoc.Node node) {
        final CharacterDoc.Node[] parent = {null};
        doc.walk((n, d, p) -> {
            if (n.id.equals(node.id)) parent[0] = p;
        });
        if (parent[0] == null) return;
        StanceCard.add(getContext(), column, doc, host.stances(), dp);
        if (LimbSections.applies(node)) {                                          // This drawing and the body: Arrange's, as the pilot's ('fit')
            JSONObject cur = null;
            for (JSONObject k : cc.joycreator.avatar.file.LimbOps.drawings(node.json)) if (k.optString("id").equals(trying)) cur = k;
            if (cur == null) cur = cc.joycreator.avatar.file.LimbOps.resting(node.json);
            if (cur != null) ArrangeSections.drawingAndBody(getContext(), column, doc, node, cur, more, dp);
        }
        final List<String> drawn = host.drawOrder();
        final String poseId = host.stances().poseEditing();
        cc.joycreator.avatar.file.Stack.Read stackRead = drawn.isEmpty() ? null : cc.joycreator.avatar.file.Stack.read(doc.json, drawn, node.id);
        if (stackRead != null && stackRead.mine(node.json) >= 0 && (poseId != null || stackRead.whole)) {
            stackSection(doc, node, stackRead, poseId);
            fitSection(node);
            ArrangeSections.masks(getContext(), column, doc, node, more, dp);
            reshapeSection(doc, node, poseId);
            return;
        }
        column.addView(label(getContext().getString(R.string.avatar_in_front_or_behind)));
        HorizontalScrollView scroll = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(getContext());
        for (CharacterDoc.Node k : parent[0].kids) {
            String name = k.name.isEmpty() ? k.id : k.name;
            row.addView(tile(thumbOf(k), name, k.id.equals(node.id), v -> host.inHand(k.id), getContext().getString(R.string.avatar_hover_layer, name)));
        }
        scroll.addView(row);
        column.addView(scroll);
        LinearLayout buttons = new LinearLayout(getContext());                  // the order chips under In front or behind, before Size and Masks (item 25)
        buttons.setPadding(0, px(8), 0, 0);
        buttons.addView(chip(getContext().getString(R.string.avatar_very_back), false, v -> host.restack(node.id, Integer.MIN_VALUE), getContext().getString(R.string.avatar_hover_very_back), R.drawable.av_ic_tile_bottom));
        buttons.addView(chip(getContext().getString(R.string.avatar_back_one), false, v -> host.restack(node.id, -1), getContext().getString(R.string.avatar_hover_back_one), R.drawable.av_ic_tile_under));
        buttons.addView(chip(getContext().getString(R.string.avatar_forward_one), false, v -> host.restack(node.id, 1), getContext().getString(R.string.avatar_hover_forward_one), R.drawable.av_ic_tile_over));
        buttons.addView(chip(getContext().getString(R.string.avatar_very_front), false, v -> host.restack(node.id, Integer.MAX_VALUE), getContext().getString(R.string.avatar_hover_very_front), R.drawable.av_ic_tile_top));
        HorizontalScrollView bs = RoomChip.fadeEdges(new HorizontalScrollView(getContext()));
        bs.setHorizontalScrollBarEnabled(false);
        bs.addView(buttons);
        column.addView(bs);
        fitSection(node);
        ArrangeSections.masks(getContext(), column, doc, node, more, dp);
        reshapeSection(doc, node, poseId);
    }

    /** Reshape with pins: a chip on any drawing or folder (in a stance, only a stance with a button). */
    private void reshapeSection(CharacterDoc doc, CharacterDoc.Node node, String poseId) {
        if ("set".equals(node.type) || "mirror".equals(node.type) || node.json.has("limb")) return;
        JSONObject pose = poseId == null ? null : cc.joycreator.avatar.file.Stances.find(doc.json, poseId);
        if (pose != null && pose.optString("trig").isEmpty()) return;
        final Context c = getContext();
        boolean on = host.reshaping();
        column.addView(label(c.getString(R.string.avatar_reshape_title)));
        LinearLayout row = new LinearLayout(c);
        row.addView(chip(c.getString(R.string.avatar_reshape), on, v -> host.reshape(!on), c.getString(R.string.avatar_hover_reshape)));
        if (on) {
            if (!cc.joycreator.avatar.file.Reshape.ownPins(node.json, poseId).isEmpty())
                row.addView(chip(c.getString(R.string.avatar_reshape_remove), false, v -> host.reshapeAction("removeLast"), c.getString(R.string.avatar_hover_reshape_remove)));
            row.addView(chip(c.getString(R.string.avatar_reshape_again), false, v -> host.reshapeAction("again"), c.getString(R.string.avatar_hover_reshape_again)));
            row.addView(chip(c.getString(R.string.avatar_done), true, v -> host.reshape(false), c.getString(R.string.avatar_hover_reshape_done)));
        }
        HorizontalScrollView hs = RoomChip.fadeEdges(new HorizontalScrollView(c));
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        column.addView(hs);
        if (pose != null) column.addView(body(c.getString(R.string.avatar_reshape_stance_note, pose.optString("name"))));
        if (on) {
            boolean any = node.json.optJSONObject("mesh") != null && node.json.optJSONObject("mesh").optJSONArray("pins") != null && node.json.optJSONObject("mesh").optJSONArray("pins").length() > 0;
            column.addView(body(c.getString(any ? R.string.avatar_reshape_hint_have : R.string.avatar_reshape_hint_none)));
            PinNameChips.reshape(c, column, node, poseId, shapeHost, dp);
        }
    }

    // ── Arrange: in front or behind, for a whole part or in a stance ─────────────────────────────

    private void stackSection(CharacterDoc doc, CharacterDoc.Node node, cc.joycreator.avatar.file.Stack.Read r, String poseId) {
        final Context c = getContext();
        final JSONObject z = cc.joycreator.avatar.file.Stack.getZ(doc.json, poseId, node.json);
        final JSONObject pose = poseId == null ? null : cc.joycreator.avatar.file.Stances.find(doc.json, poseId);
        String title = c.getString(R.string.avatar_in_front_or_behind) + (pose != null ? c.getString(R.string.avatar_in_the_stance, pose.optString("name")) : "");
        column.addView(label(title));
        final int me = r.mine(node.json);
        HorizontalScrollView scroll = RoomChip.fadeEdges(new HorizontalScrollView(c));
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(c);
        TextView back = new TextView(c), front = new TextView(c);
        for (TextView t : new TextView[]{back, front}) {
            t.setTextSize(9);
            t.setTextColor(Studio.INK_FAINT);
            t.setGravity(Gravity.CENTER);
        }
        back.setText(R.string.avatar_stack_back);
        front.setText(R.string.avatar_stack_front);
        row.addView(back);
        for (int i = 0; i < r.runs.size(); i++) {
            final cc.joycreator.avatar.file.Stack.Run run = r.runs.get(i);
            CharacterDoc.Node u = doc.find(run.unit.optString("id"));
            if (u == null) continue;
            final String nm = RoleNames.of(u.role, u.name);
            final boolean mine = run.unit == node.json, backOf = i < me;
            String hover = mine ? c.getString(R.string.avatar_stack_me, nm) : c.getString(backOf ? R.string.avatar_stack_behind : R.string.avatar_stack_ahead, RoleNames.of(node.role, node.name), nm);
            row.addView(tile(thumbOf(u), nm, mine, mine ? null : v -> stackDo(node, nm, backOf ? "behind" : "in front of", (ch, pid, n, drawn) -> cc.joycreator.avatar.file.Stack.past(ch, pid, n, run.unit, backOf)), hover));
        }
        row.addView(front);
        scroll.addView(row);
        column.addView(scroll);
        LinearLayout chips = new LinearLayout(c);
        chips.addView(chip(c.getString(R.string.avatar_back_one), false, v -> stackDo(node, null, "back one", (ch, pid, n, d) -> cc.joycreator.avatar.file.Stack.step(ch, pid, d, n, -1)), c.getString(R.string.avatar_hover_back_one), R.drawable.av_ic_tile_under));
        chips.addView(chip(c.getString(R.string.avatar_forward_one), false, v -> stackDo(node, null, "forward one", (ch, pid, n, d) -> cc.joycreator.avatar.file.Stack.step(ch, pid, d, n, 1)), c.getString(R.string.avatar_hover_forward_one), R.drawable.av_ic_tile_over));
        final boolean isBack = z != null && "back".equals(z.optString("how")), isFront = z != null && "front".equals(z.optString("how"));
        chips.addView(chip(c.getString(R.string.avatar_very_back), isBack, v -> stackDo(node, null, "very back", (ch, pid, n, d) -> cc.joycreator.avatar.file.Stack.setZ(ch, pid, n, isBack ? null : new JSONObject().put("how", "back"))), c.getString(R.string.avatar_hover_very_back), R.drawable.av_ic_tile_bottom));
        chips.addView(chip(c.getString(R.string.avatar_very_front), isFront, v -> stackDo(node, null, "very front", (ch, pid, n, d) -> cc.joycreator.avatar.file.Stack.setZ(ch, pid, n, isFront ? null : new JSONObject().put("how", "front"))), c.getString(R.string.avatar_hover_very_front), R.drawable.av_ic_tile_top));
        if (z != null)
            chips.addView(chip(c.getString(pose != null ? R.string.avatar_as_standing : R.string.avatar_its_own_place), false, v -> stackDo(node, null, "its own place", (ch, pid, n, d) -> cc.joycreator.avatar.file.Stack.setZ(ch, pid, n, null)), c.getString(R.string.avatar_hover_forget_order)));
        HorizontalScrollView cs = RoomChip.fadeEdges(new HorizontalScrollView(c));
        cs.setHorizontalScrollBarEnabled(false);
        cs.setPadding(0, px(8), 0, 0);
        cs.addView(chips);
        column.addView(cs);
        if (pose != null && z != null) {                                        // the moment the order changes
            column.addView(label(c.getString(R.string.avatar_changes_over)));
            android.widget.SeekBar sb = new android.widget.SeekBar(c);
            sb.setMax(90);
            sb.setProgress((int) Math.round(z.optDouble("at", 0.5) * 100) - 5);
            sb.getProgressDrawable().setTint(Studio.ARMED);
            sb.getThumb().setTint(Studio.ARMED);
            sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(android.widget.SeekBar s, int p, boolean user) {
                }

                public void onStartTrackingTouch(android.widget.SeekBar s) {
                }

                public void onStopTrackingTouch(android.widget.SeekBar s) {
                    final double at = (s.getProgress() + 5) / 100.0;
                    stackDo(node, null, "changes over", (ch, pid, n, d) -> {
                        JSONObject w = cc.joycreator.avatar.file.Stack.getZ(ch, pid, n);
                        if (w != null) w.put("at", at);
                    });
                }
            });
            column.addView(sb);
        }
        ArrangeSections.comesRound(c, column, doc, node, z, (name, id, step) -> host.stackEdit(name, id, step), dp);
        column.addView(body(c.getString(pose != null ? R.string.avatar_stack_note_stance : R.string.avatar_stack_note)));
    }

    private void stackDo(CharacterDoc.Node node, String targetName, String what, cc.joycreator.avatar.file.Stack.Step step) {
        String nm = RoleNames.of(node.role, node.name);
        host.stackEdit(getContext().getString(R.string.avatar_stack_step, nm, what + (targetName == null ? "" : " " + targetName)), node.id, step);
    }

    // ── small pieces ──────────────────────────────────────────────────────────────────────────────

    /** A part's small picture: the whole drawing as it shows, not its first piece (the owner, 11-28: a blank white box). */
    private Bitmap thumbOf(CharacterDoc.Node n) {
        return thumbs.ofDrawing(n, 100);
    }

    private View tile(Bitmap pic, String name, boolean on, View.OnClickListener tap, String hover) {
        LinearLayout t = new LinearLayout(getContext());
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(px(2), px(2), px(2), px(2));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));   // Studio's card corner, 8 dp (was 10: off spec)
        g.setColor(on ? Studio.ARMED : Studio.RAISED);
        t.setBackground(g);
        ImageView iv = new ImageView(getContext());
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (pic != null) iv.setImageBitmap(pic);
        t.addView(iv, new LinearLayout.LayoutParams(px(46), px(36)));
        TextView n = new TextView(getContext());
        n.setText(name);
        n.setTextSize(9);
        n.setSingleLine(true);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        n.setGravity(Gravity.CENTER);
        n.setTextColor(on ? Studio.GROUND : Studio.INK_DIM);
        t.addView(n, new LinearLayout.LayoutParams(px(46), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(50), px(56));
        lp.rightMargin = px(6);
        t.setLayoutParams(lp);
        t.setOnClickListener(tap);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        return t;
    }

    private View chip(String text, boolean on, View.OnClickListener tap, String hover) {
        return RoomChip.make(getContext(), text, on, hover, tap);
    }

    /** {@link #chip} with the pilot's icon at its start (al-icons.js CHIP table; lane F, item 28). */
    private View chip(String text, boolean on, View.OnClickListener tap, String hover, int iconId) {
        return RoomChip.make(getContext(), text, on, hover, tap, iconId);
    }

    private TextView heading(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(16);
        t.setTextColor(Studio.INK);
        RoomType.heading(t);
        t.setPadding(0, px(4), 0, px(6));
        return t;
    }

    private TextView label(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(Studio.INK_FAINT);
        RoomType.label(t);
        t.setPadding(0, px(8), 0, px(6));
        return t;
    }

    private TextView body(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(com.fadcam.ui.faditor.SheetKit.DESC_SP);                                  // Studio's description size
        t.setTextColor(Studio.INK_DIM);
        RoomType.body(t);
        t.setPadding(0, px(8), 0, px(8));
        return t;
    }
}
