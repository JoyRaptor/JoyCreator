package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Behaviours;
import cc.joycreator.avatar.solve.MeshDetail;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeLanes;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The performer's panel (spec A7), as the pilot's Perform (al-perform.js): the take bar pinned at the top (Perform only)
 * with the controls scrolling under it: the head pad, Hold to talk, the voice chips, the character's buttons with Blink,
 * moods, the Breeze, the habits. Motion shows the same hands without the take bar: the character alive with nothing recorded. Everything writes into {@link Inputs}; the picture follows through the solver when it lands.
 */
public final class PerformPanel extends LinearLayout {

    public interface Host {
        Inputs inputs();

        /** The panel's head (Motion puts its section shortcuts there); null when the host has none. */
        default MapHeader panelHead() {
            return null;
        }

        /** Red dot: starts a pass, or ends it (the room keeps the take as one undo step). */
        void toggleRecord();

        void togglePlay();

        void takeBack();

        void clearTake();

        /** Face: take the face now as neutral (look at the screen, relaxed). */
        default void recentreFace() {
        }

        default boolean faceMirror() {
            return false;
        }

        /** Face: on = move like your reflection; off = like someone facing you. */
        default void setFaceMirror(boolean on) {
        }

        /** Check directions: five short moves that settle which way is which on this phone. */
        default void checkDirections() {
        }

        /** Shoulders (SHRUG-1): the camera can read them and a shrug moves something on this character. */
        default boolean shouldersShown() {
            return false;
        }

        /** Shoulders ticked: the camera reads the body too (this phone's setting). */
        default boolean shouldersOn() {
            return false;
        }

        default void setShouldersOn(boolean on) {
        }

        /** Cameras per tracker: the cameras this phone offers ("front", "back", "back-wide"), or null while not known. */
        default List<String> cameraChoices() {
            return null;
        }

        /** The face's camera and the body's (the character's choices; the body follows the face unless chosen). */
        default String faceCamera() {
            return "front";
        }

        default String bodyCamera() {
            return faceCamera();
        }

        /** The face's ({@code body} false) or the body's camera, as one named undo step. */
        default void setCamera(boolean body, String key) {
        }

        /** Two cameras were asked for and this phone cannot open them together: the face's reads both. */
        default boolean camerasRefused() {
            return false;
        }

        /** The small private preview of the face (never kept): the view to give the camera, or null. */
        default View facePreview() {
            return null;
        }

        /** The joystick for the character in hand (null: none). */
        default cc.joycreator.avatar.perform.Stick stick() {
            return null;
        }

        default boolean stickOpen() {
            return false;
        }

        default void setStickOpen(boolean on) {
        }

        /** The gestures sheet from the pad's corner button. */
        default void openStickGestures() {
        }

        /** Walk with your face: its chip and tick boxes, or null (the character does not walk). */
        default View faceWalkDrawer() {
            return null;
        }

        /** The part in hand (a node of the character), or null; Motion shows how it moves. */
        CharacterDoc.Node inHandNode();

        PoseRenderer renderer();

        MotionSections.Host motion();

        /** The Mic chip: lip-sync to the microphone (asks for the permission the first time). */
        void toggleMic();

        /** The Lip match chip (P048): say Ah, Ee, Oo and Ss and the mouth shapes follow your voice. */
        default void lipCalibrate() {
        }

        /** The Voice file chip: pick a sound file; it plays and the mouth talks to it (the same lip-sync as Studio's). */
        default void voiceFile() {
        }

        /** The Face chip: the face camera drives head, eyes, brows and mouth (asks for the camera the first time). */
        void toggleFace();

        /** A character setting (blinks, breathing ...) as one named undo step. */
        void setSetting(String key, boolean on, String stepName);

        /** A character setting with a word for its value (Mesh detail: coarse, standard, fine) as one named undo step. */
        default void setSettingText(String key, String value, String stepName) {
        }

        /** The "Use it" row that ends Perform (audit item 33): only where Export and the sprite sheet work. */
        default boolean useIt() {
            return false;
        }

        /** Use it: Export (the room's own export sheet, the same as the top bar's). */
        default void exportNow() {
        }

        /** Use it: whether Sprite sheet is offered here (a character on its own, not a scene). */
        default boolean spriteSheetShown() {
            return false;
        }

        /** Use it: bake the take to a sprite sheet for Sprite Lab, VisLab and Studio ({@link cc.joycreator.avatar.perform.TakeSheet}). */
        default void spriteSheet() {
        }

        /** Pose keys (AVA-j): the pose chips under the red dot and the diamond line in the take card; null: none. */
        default PoseKeyBar.Host poseKeys() {
            return null;
        }
    }

    private final Host host;
    private final float dp;
    private final LinearLayout barBox;                              // the take bar, pinned above the controls (the pilot's #panelhead)
    private final ScrollView scroll;                                // the controls, scrolling under it (the pilot's #panelbody)
    private final LinearLayout column;
    private HeadPad pad;
    private StickPad stickPad;
    private final List<HeadPad> headPads = new ArrayList<>();                       // the head's, then one for each further set to turn
    private TextView stickChip;
    private RecordRing rec;
    private TextView play, back, clear;
    private TakeStrip strip;
    private PoseKeyBar keyBar;                                      // AVA-j: the pose chips and the diamond line (null: none)
    private final List<TextView> buttonChips = new ArrayList<>();
    private final List<String> buttonIds = new ArrayList<>();
    private final List<TextView> moveChips = new ArrayList<>();                 // the behaviour buttons (P049) and what each is
    private final List<String> moveKeys = new ArrayList<>();
    private String waveId;
    private final List<TextView> moodChips = new ArrayList<>();
    private final List<String> moodNames = new ArrayList<>();
    private TextView micChip, faceChip, faceSettingsChip, showChip;
    private View voiceMeter;                                        // the bar under Hold to talk: how open the mouth is
    private FaceSheet faceSheet;                                    // the face's settings, behind the Face chip
    private boolean compact, walkOpen;
    private final List<Hold> activeHolds = new ArrayList<>();                  // hold buttons with a finger on them now, or a reader's tap
    private final java.util.Map<Hold, Lit> holdLook = new java.util.HashMap<>();
    private int faceWords = R.string.avatar_face;
    private final List<TextView> detailChips = new ArrayList<>();               // Mesh detail (P050): one chip per level, the character's lit
    private final List<TextView> aliveChips = new ArrayList<>();
    private final List<String[]> aliveKeys = new ArrayList<>();   // {settings key, "t" when a missing key means on}
    private final List<Boolean> aliveOn = new ArrayList<>();       // what each habit chip shows now

    public PerformPanel(Context c, Host host) {
        super(c);
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        barBox = new LinearLayout(c);
        barBox.setOrientation(VERTICAL);
        barBox.setPadding(px(12), px(8), px(12), px(8));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(Studio.SURFACE);
        android.graphics.drawable.LayerDrawable ground = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new android.graphics.drawable.ColorDrawable(Studio.LINE), fill});
        ground.setLayerInset(1, 0, 0, 0, Math.max(1, px(1)));         // the hairline under it (border-bottom: 1px var(--line))
        barBox.setBackground(ground);
        addView(barBox, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll = new ScrollView(c);
        column = new CardColumns(c);                                  // (two columns of sections on a wide card)
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(px(12), px(6), px(12), px(16));
        scroll.addView(column, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    /** The controls back to their top (a new stage opens at the top of its panel); the take bar never scrolls. */
    public void toTop() {
        scroll.scrollTo(0, 0);
    }

    /** The take bar's row, pinned above the scrolling controls (null on Motion). Package-visible for the emulator's check. */
    View pinnedBar() {
        return barBox.getVisibility() == VISIBLE && barBox.getChildCount() > 0 ? barBox.getChildAt(0) : null;
    }

    private Boolean boundTakeBar;                                   // the stage last built (Perform or Motion)

    /**
     * Builds the controls this character has, in the pilot's order (al-perform.js): the pads with Hold to talk and the voice
     * chips, More to turn, Buttons (with Blink and Let go of everything), Walking, Turn right round, Mood, Weather, Alive by
     * itself, Use it. {@code takeBar}: Perform pins the take bar above them, Motion shows Motion's sections first instead. A
     * stage opens at the top of its panel; built again for the same stage (a tick, a step) the panel stays where you are.
     */
    public void bind(CharacterDoc doc, boolean takeBar) {
        boolean newStage = boundTakeBar == null || boundTakeBar != takeBar;
        boundTakeBar = takeBar;
        letGo();                                                               // a hold button the rebuild takes away would never hear its finger lift
        holdLook.clear();
        headPads.clear();
        column.removeAllViews();
        barBox.removeAllViews();
        buttonChips.clear();
        buttonIds.clear();
        moveChips.clear();
        moveKeys.clear();
        detailChips.clear();
        waveId = null;
        aliveChips.clear();
        aliveKeys.clear();
        aliveOn.clear();
        moodChips.clear();
        moodNames.clear();
        Inputs in = host.inputs();
        Context c = getContext();

        if (takeBar) barBox.addView(takeBar(c));
        else {
            rec = null;
            strip = null;
            MotionSections.add(c, column, doc, host.inHandNode(), host.renderer(), host.motion());
        }
        keyBar = takeBar && host.poseKeys() != null ? new PoseKeyBar(c, host.poseKeys(), doc, () -> { if (strip != null) strip.invalidate(); }) : null;
        if (keyBar != null && keyBar.poseCount() > 0) barBox.addView(keyBar.view());   // (the take bar's second row: beside the red dot)
        barBox.setVisibility(takeBar ? VISIBLE : GONE);

        // the head pad; Hold to talk, the voice meter and the voice chips beside it; the joystick's pad at the right when open
        LinearLayout row = CardColumns.fullWidth(new LinearLayout(c));   // (two 132 dp pads and the buttons between need the whole width: on a wide card they span both columns)
        row.setPadding(0, px(8), 0, px(8));
        pad = new HeadPad(c);
        pad.setAngles(headAngles(doc));
        pad.setListener(new HeadPad.Listener() {
            @Override
            public void head(double x, double y) {
                in.head(x, y);
            }

            @Override
            public void released() {
                in.releaseHead();
            }
        });
        TooltipCompat.setTooltipText(pad, c.getString(R.string.avatar_hover_head_pad));
        pad.setContentDescription(c.getString(R.string.avatar_hover_head_pad));
        headPads.add(pad);
        row.addView(pad);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout side = new LinearLayout(c);
        side.setOrientation(LinearLayout.VERTICAL);
        compact = host.stick() != null && host.stickOpen();                 // two pads share the width: the middle column steps in, as the pilot's
        side.setPadding(px(compact ? 6 : 12), 0, px(compact ? 6 : 0), 0);
        // (with the joystick open the middle column is about 40 dp on a sideways phone: "Talk" there, the hover still says Hold to talk)
        side.addView(holdButton(c, c.getString(R.string.avatar_hold_to_talk), c.getString(R.string.avatar_hover_hold_to_talk), new Hold() {
            @Override
            public void down() {
                in.talk(true);
            }

            @Override
            public void up() {
                in.talk(false);
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(TALK_H_DP)));
        centreWithIcon(RoomChip.icon((TextView) side.getChildAt(side.getChildCount() - 1), R.drawable.av_ic_smile));   // the pilot's .talk smile
        shortWhenNarrow((TextView) side.getChildAt(side.getChildCount() - 1), c.getString(R.string.avatar_hold_to_talk), c.getString(R.string.avatar_hold_to_talk_short));
        voiceMeter = new View(c) {                                   // the pilot's .meter: 4 dp, the go green filling it as the mouth opens
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(android.graphics.Canvas cv) {
                float r = getHeight() / 2f;
                p.setColor(Studio.LINE);
                cv.drawRoundRect(0, 0, getWidth(), getHeight(), r, r, p);
                float w = (float) (getWidth() * Math.max(0, Math.min(1, in.mouthLevel())));
                if (w > 0) {
                    p.setColor(Studio.GO);
                    cv.drawRoundRect(0, 0, Math.max(w, getHeight()), getHeight(), r, r, p);
                }
            }
        };
        voiceMeter.setContentDescription(c.getString(R.string.avatar_hover_voice_meter));
        TooltipCompat.setTooltipText(voiceMeter, c.getString(R.string.avatar_hover_voice_meter));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(4));
        ml.topMargin = px(8);
        side.addView(voiceMeter, ml);
        row.addView(side, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stickPad = null;
        if (host.stick() != null && host.stickOpen()) {                      // the second pad, for the other thumb
            stickPad = new StickPad(c, host.stick(), host::openStickGestures);
            TooltipCompat.setTooltipText(stickPad, c.getString(R.string.avatar_hover_stick_pad));
            stickPad.setContentDescription(c.getString(R.string.avatar_hover_stick_pad));
            row.addView(stickPad);
        }
        column.addView(row);

        // Mic, Voice file, Face (and its settings while it is on), Joystick: under Hold to talk, wrapping, as the pilot's side
        // column. With the joystick open the middle column is too narrow for words, so they take a row of their own under the
        // pads (the lead, 11-28: squeezed between the pads they collided with the stick pad).
        ChipWrap voice = new ChipWrap(c, px(6));
        micChip = RoomChip.icon(chip(c, c.getString(R.string.avatar_mic), c.getString(R.string.avatar_hover_mic), v -> host.toggleMic()), R.drawable.av_ic_mic);
        voice.addView(CardHands.byHand(micChip));
        voice.addView(CardHands.byHand(chip(c, c.getString(R.string.avatar_lipcal), c.getString(R.string.avatar_hover_lipcal), v -> host.lipCalibrate())));   // P048: say Ah, Ee, Oo, Ss
        voice.addView(RoomChip.icon(chip(c, c.getString(R.string.avatar_voice_file), c.getString(R.string.avatar_hover_voice_file), v -> host.voiceFile()), R.drawable.av_ic_note));
        faceChip = RoomChip.icon(chip(c, c.getString(R.string.avatar_face), c.getString(R.string.avatar_hover_face_cycle), v -> host.toggleFace()), R.drawable.av_ic_cam);
        faceWords = R.string.avatar_face;                               // (a new chip: its words follow the mode from the next paint)
        voice.addView(CardHands.byHand(faceChip));
        // the face's settings live in a sheet behind a chip beside Face while the face is on (the owner, 11-28: no half-width
        // column of them; no long press on Face: a slow tap would open the sheet instead of changing the mode)
        if (faceSheet == null) faceSheet = new FaceSheet((android.app.Activity) c, host);
        faceSettingsChip = chip(c, c.getString(R.string.avatar_face_settings), c.getString(R.string.avatar_hover_face_settings), v -> faceSheet.open());
        faceSettingsChip.setVisibility(View.GONE);
        voice.addView(CardHands.byHand(faceSettingsChip));
        if (host.stick() != null) {
            stickChip = chip(c, c.getString(R.string.avatar_joystick), c.getString(R.string.avatar_hover_joystick), v -> {
                host.setStickOpen(!host.stickOpen());
                bind(doc, takeBar);
            });
            RoomChip.icon(stickChip, R.drawable.avatar_joystick_glyph);   // (the pilot's own glyph for it, al-stick.js)
            paintChip(stickChip, host.stickOpen());
            voice.addView(stickChip);
        }
        if (compact) {
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cl.bottomMargin = px(4);
            column.addView(voice, cl);
        } else {
            LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vl.topMargin = px(8);
            side.addView(voice, vl);
        }

        // More to turn: a pad for each further set of drawings that has its own dial
        List<cc.joycreator.avatar.file.TurnPads.Pad> morePads = cc.joycreator.avatar.file.TurnPads.extra(doc.json.optJSONObject("root"));
        if (!morePads.isEmpty()) {
            column.addView(label(c.getString(R.string.avatar_more_to_turn)));
            HorizontalScrollView ps = RoomChip.fadeEdges(new HorizontalScrollView(c));
            LinearLayout pads = new LinearLayout(c);
            for (cc.joycreator.avatar.file.TurnPads.Pad mp : morePads) {
                LinearLayout one = new LinearLayout(c);
                one.setOrientation(LinearLayout.VERTICAL);
                one.setPadding(0, 0, px(10), 0);
                HeadPad hp = new HeadPad(c);
                hp.setAngles(mp.angles);
                double[] now = in.dialNow(mp.dial);
                hp.setHead(now[0], now[1]);
                hp.setListener(new HeadPad.Listener() {
                    @Override
                    public void head(double x, double y) {
                        in.dial(mp.dial, x, y);
                    }

                    @Override
                    public void released() {
                        in.releaseDial(mp.dial);
                    }
                });
                String hover = c.getString(R.string.avatar_hover_extra_pad, mp.name);
                TooltipCompat.setTooltipText(hp, hover);
                hp.setContentDescription(hover);
                headPads.add(hp);
                one.addView(hp);
                TextView nm = label(mp.name);
                nm.setGravity(Gravity.CENTER);
                one.addView(nm);
                pads.addView(one);
            }
            ps.addView(pads);
            column.addView(ps);
        }

        // Buttons: the character's own, then Blink (and Puff where a part follows it) to hold, then Let go of everything
        column.addView(label(c.getString(R.string.avatar_buttons)));
        ChipWrap buttons = new ChipWrap(c, px(6));
        JSONArray triggers = doc.json.optJSONArray("triggers");
        for (int i = 0; triggers != null && i < triggers.length(); i++) {
            JSONObject t = triggers.optJSONObject(i);
            if (t == null) continue;
            final String id = t.optString("id"), name = t.optString("name", id);
            TextView chip = chip(c, name, c.getString(R.string.avatar_hover_button, name), v -> {
                in.toggleButton(id);
                paintChips();
            });
            RoomChip.icon(chip, R.drawable.av_ic_bolt);
            buttonChips.add(chip);
            buttonIds.add(id);
            buttons.addView(chip);
        }
        buttons.addView(RoomChip.icon(holdChip(c, c.getString(R.string.avatar_blink), c.getString(R.string.avatar_hover_blink), new Hold() {
            @Override
            public void down() {
                in.blinkNow(System.currentTimeMillis());
                in.blinkHold(true);
            }

            @Override
            public void up() {
                in.blinkHold(false);
            }
        }), R.drawable.av_ic_eye));
        if (doc.json.toString().contains("\"face.cheekPuff\"")) {             // (only where a part follows the cheek puff: no dead button)
            buttons.addView(holdChip(c, c.getString(R.string.avatar_puff), c.getString(R.string.avatar_hover_puff), new Hold() {
                @Override
                public void down() {
                    in.puff(true);
                }

                @Override
                public void up() {
                    in.puff(false);
                }
            }));
        }
        buttons.addView(chip(c, c.getString(R.string.avatar_let_go), c.getString(R.string.avatar_hover_let_go), v -> {
            in.letGoOfEverything();
            bind(doc, takeBar);                                           // the cards are drawn again at rest: Weather says still
        }));
        column.addView(buttons);

        // Quick moves (P049): Wave, Jump, Laugh as one tap each, offered only where this character can do them
        column.addView(label(c.getString(R.string.avatar_quick_moves)));
        ChipWrap moves = new ChipWrap(c, px(6));
        waveId = Behaviours.waveButton(doc.json);
        for (String key : Behaviours.available(doc.json, Behaviours.canJump(jumpActs()))) {
            boolean w = Behaviours.WAVE.equals(key), j = Behaviours.JUMP.equals(key);
            TextView chip = chip(c, c.getString(w ? R.string.avatar_move_wave : j ? R.string.avatar_move_jump : R.string.avatar_move_laugh),
                    c.getString(w ? R.string.avatar_hover_move_wave : j ? R.string.avatar_hover_move_jump : R.string.avatar_hover_move_laugh),
                    v -> quickMove(key, doc));
            moveChips.add(chip);
            moveKeys.add(key);
            moves.addView(chip);
        }
        column.addView(moves);

        // Walking (or Floating): its settings, there while performing
        boolean walkSettings = host.faceWalkDrawer() != null && host.motion() != null;
        if (walkSettings) {
            boolean walks = doc.json.optJSONObject("settings") != null && doc.json.optJSONObject("settings").optJSONObject("walk") != null;
            column.addView(label(c.getString(walks ? R.string.avatar_walking : R.string.avatar_floating)));
            ChipWrap walkRow = new ChipWrap(c, px(6));
            TextView wchip = chip(c, c.getString(walks ? R.string.avatar_walk_settings : R.string.avatar_float_settings), c.getString(walks ? R.string.avatar_hover_walk_settings : R.string.avatar_hover_float_settings), v -> {
                walkOpen = !walkOpen;
                bind(doc, takeBar);
            });
            paintChip(wchip, walkOpen);
            walkRow.addView(wchip);
            column.addView(walkRow);
            if (walkOpen) WalkSections.add(c, column, doc, host.motion(), dp);
        }

        // Turn right round: for a round part allowed to go all the way (parity row 36)
        if (cc.joycreator.avatar.file.TurnPads.canSpin(doc.json.optJSONObject("root"))) {
            column.addView(MotionSections.slider(c, c.getString(R.string.avatar_turn_round), -100, 100, 1, Math.round(in.spinNow() * 100),
                    v -> spinWord(c, (int) Math.round(v)), c.getString(R.string.avatar_hover_turn_round),
                    v -> in.spin(Math.abs(v) < 4 ? 0 : v / 100.0, System.currentTimeMillis()),
                    v -> in.spin(Math.abs(v) < 4 ? 0 : v / 100.0, System.currentTimeMillis()), dp));
        }

        // moods: only for a character that has eyelids
        if (hasRole(doc, "lidU") || hasRole(doc, "lidL")) {
            column.addView(label(c.getString(R.string.avatar_moods)));
            ChipWrap chips = new ChipWrap(c, px(6));
            for (String m : Inputs.MOODS.keySet()) {
                TextView t = chip(c, m, c.getString(R.string.avatar_hover_mood, m.toLowerCase(Locale.ROOT)), v -> {
                    in.mood(m, System.currentTimeMillis());
                    paintChips();
                });
                RoomChip.icon(t, moodIcon(m));                          // the pilot's eyelid picture for each mood (audit item 34)
                moodChips.add(t);
                moodNames.add(m);
                chips.addView(t);
            }
            column.addView(chips);
        }

        // Weather: the Breeze, for anything that swings; its name at the left end, its word at the right ("still", "40 →")
        if (hasKey(doc, "swing")) {
            column.addView(label(c.getString(R.string.avatar_breeze)));
            column.addView(MotionSections.slider(c, c.getString(R.string.avatar_breeze_slider), -1, 1, 0.05, in.windNow(),
                    v -> breezeWord(c, v), c.getString(R.string.avatar_hover_breeze),
                    v -> in.breeze(Math.abs(v) < 0.06 ? 0 : v, System.currentTimeMillis()),
                    v -> in.breeze(Math.abs(v) < 0.06 ? 0 : v, System.currentTimeMillis()), dp));
        }

        // Alive by itself: the character's own habits, lit chips as the pilot's (audit item 33); each tap is one named undo step
        column.addView(label(c.getString(R.string.avatar_alive)));
        ChipWrap alive = new ChipWrap(c, px(6));
        showChip = chip(c, c.getString(R.string.avatar_show_off), c.getString(R.string.avatar_hover_show_off), v -> {
            in.setShowOff(!in.showOff());
            paintChips();
        });
        RoomChip.icon(showChip, R.drawable.av_ic_loop);
        paintChip(showChip, in.showOff());
        alive.addView(showChip);
        alive.addView(aliveChip(c, "blinkAuto", true, R.string.avatar_blinks, R.string.avatar_hover_blinks));
        alive.addView(RoomChip.icon(aliveChip(c, "breathe", true, R.string.avatar_breathes, R.string.avatar_hover_breathes), R.drawable.av_ic_breathe));
        alive.addView(aliveChip(c, "idle", true, R.string.avatar_never_still, R.string.avatar_hover_never_still));
        if (!"front".equals(doc.json.optJSONObject("settings") == null ? "front" : doc.json.optJSONObject("settings").optString("facing", "front")))
            alive.addView(RoomChip.icon(aliveChip(c, "autoFlip", false, R.string.avatar_turns_around, R.string.avatar_hover_turns_around), R.drawable.av_ic_flip));
        column.addView(alive);

        // Mesh detail (P050): how fine the bending mesh is for this character; Standard is the pilot's own and the safe default
        column.addView(label(c.getString(R.string.avatar_mesh_detail)));
        ChipWrap detail = new ChipWrap(c, px(6));
        for (String level : MeshDetail.ALL) {
            int words = MeshDetail.COARSE.equals(level) ? R.string.avatar_mesh_coarse : MeshDetail.FINE.equals(level) ? R.string.avatar_mesh_fine : R.string.avatar_mesh_standard;
            int hover = MeshDetail.COARSE.equals(level) ? R.string.avatar_hover_mesh_coarse : MeshDetail.FINE.equals(level) ? R.string.avatar_hover_mesh_fine : R.string.avatar_hover_mesh_standard;
            TextView chip = chip(c, c.getString(words), c.getString(hover),
                    v -> host.setSettingText(MeshDetail.KEY, level, c.getString(R.string.avatar_step_mesh_detail, c.getString(words))));
            detailChips.add(chip);
            detail.addView(chip);
        }
        column.addView(detail);

        // Use it: what the performance is for, ending the panel as the pilot's
        if (takeBar && host.useIt()) {
            column.addView(label(c.getString(R.string.avatar_use_it)));
            ChipWrap use = new ChipWrap(c, px(6));
            use.addView(RoomChip.icon(chip(c, c.getString(R.string.avatar_use_export), c.getString(R.string.avatar_hover_use_export), v -> host.exportNow()), R.drawable.ic_export_studio));
            if (host.spriteSheetShown())
                use.addView(RoomChip.icon(chip(c, c.getString(R.string.avatar_use_sprite_sheet), c.getString(R.string.avatar_hover_use_sprite_sheet), v -> host.spriteSheet()), R.drawable.av_ic_grid));
            column.addView(use);
        }
        refreshSettings(doc);
        paintChips();
        if (faceSheet != null && faceSheet.isOpen()) faceSheet.rebuild();
        if (!takeBar) motionJumps();
        if (newStage) post(this::toTop);
    }

    /** Motion's section titles as shortcuts under the stage tabs, as the pilot's four-way row (Your face, Breathing, Shrug...). */
    private void motionJumps() {
        MapHeader head = host.panelHead();
        if (head == null) return;
        java.util.List<TextView> found = new ArrayList<>();
        collectSections(column, found);
        head.jumps(found, label -> {
            android.graphics.Rect r = new android.graphics.Rect();
            label.getDrawingRect(r);
            scroll.offsetDescendantRectToMyCoords(label, r);
            scroll.smoothScrollTo(0, Math.max(0, r.top - px(4)));
        });
    }

    private static void collectSections(ViewGroup g, java.util.List<TextView> out) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof TextView && Boolean.TRUE.equals(v.getTag(R.id.avatar_section_start))) out.add((TextView) v);
            else if (v instanceof CardColumns) collectSections((ViewGroup) v, out);
            else if (v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.VERTICAL && v.getTag(R.id.avatar_section_start) == null) collectSections((ViewGroup) v, out);
        }
    }

    /** Hold to talk's height (the pilot's .talk: 52 px). */
    static final int TALK_H_DP = RoomLook.TALK_H_DP;

    /** Reads the habits' chips from the character (after an undo or redo changed them). */
    public void refreshSettings(CharacterDoc doc) {
        if (faceSheet != null) faceSheet.paint();
        String level = MeshDetail.of(doc.json);
        for (int i = 0; i < detailChips.size() && i < MeshDetail.ALL.length; i++) paintChip(detailChips.get(i), MeshDetail.ALL[i].equals(level));
        JSONObject st = doc.json.optJSONObject("settings");
        for (int i = 0; i < aliveChips.size(); i++) {
            String key = aliveKeys.get(i)[0];
            boolean def = "t".equals(aliveKeys.get(i)[1]);
            boolean on = st == null || !st.has(key) ? def : st.optBoolean(key, def);
            aliveOn.set(i, on);
            paintChip(aliveChips.get(i), on);
        }
    }

    /**
     * A habit as a lit chip (the pilot's Blinks, Breathes, Never still, Turns around). The owner's rule is a tick box for on/off,
     * but the audit's "same as the pilot" (item 33, 12-05) asks for the pilot's lit chips: ON is solid cyan with the words cut out,
     * as every chip in the room, and Show-off loop beside them was already one.
     */
    private TextView aliveChip(Context c, String key, boolean defaultOn, int label, int hover) {
        TextView t = chip(c, c.getString(label), c.getString(hover), null);
        aliveChips.add(t);
        aliveKeys.add(new String[]{key, defaultOn ? "t" : "f"});
        aliveOn.add(defaultOn);
        t.setOnClickListener(v -> {
            int i = aliveChips.indexOf(t);
            boolean now = i < 0 || !aliveOn.get(i);
            host.setSetting(key, now, c.getString(now ? R.string.avatar_step_on : R.string.avatar_step_off, c.getString(label)));
        });
        return t;
    }

    /** A chip that acts while a finger is on it (Blink, Puff): lit while held, as the pilot's. */
    private TextView holdChip(Context c, String text, String hover, Hold h) {
        TextView t = chip(c, text, hover, null);
        holdByTap(t, h, on -> paintChip(t, on));
        t.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    paintChip(t, true);
                    activeHolds.add(h);
                    h.down();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    paintChip(t, false);
                    if (activeHolds.remove(h)) h.up();
                    return true;
                default:
                    return true;
            }
        });
        return t;
    }

    // ── per frame ─────────────────────────────────────────────────────────────────────────────────

    /** Called each frame: the strip, the pad's knob following a take, the buttons as they now are. */
    public void tick() {
        Inputs in = host.inputs();
        // item 43 (lane O): called every frame, so each piece redraws only when what it shows changed; a room where nothing but
        // the character moves leaves its views alone (the Note 9 fell a frame behind for good when they redrew on every vsync)
        if (strip != null && stripLook.changed(stripNow(in))) strip.invalidate();
        if (stickPad != null) stickPad.tick();
        if (voiceMeter != null && voiceMeter.getWidth() > 0) {
            int w = (int) (voiceMeter.getWidth() * Math.max(0, Math.min(1, in.mouthLevel())));
            if (w != meterDrawn) {
                meterDrawn = w;
                voiceMeter.invalidate();
            }
        }
        if (rec != null) paintTakeBar();
        if (keyBar != null) keyBar.tick();
        paintChips();
    }

    private int meterDrawn = -1;
    private final Changes stripLook = new Changes();

    /** What the take strip draws, as numbers: a change in any redraws it. */
    private double[] stripNow(Inputs in) {
        Take t = in.recorder.take();
        boolean recording = in.recorder.recording();
        return new double[]{recording ? 1 : 0, in.recorder.playing() ? 1 : 0, in.recorder.duration(), in.recorder.clock(),
                t == null ? -1 : System.identityHashCode(t), t == null ? 0 : t.n, strip == null ? 0 : strip.getWidth(),
                recording ? TakeLanes.writing(in.owners(System.currentTimeMillis())).hashCode() : 0, keyBar == null ? 0 : keyBar.look()};
    }

    /** Where the head is now (from the signals), so the pad's knob follows a take that is playing. */
    public void showHead(double x, double y) {
        if (pad != null) pad.setHead(x, y);
    }

    /** The keys of the joystick's acts (empty with no joystick). */
    private java.util.List<String> jumpActs() {
        java.util.List<String> keys = new ArrayList<>();
        if (host.stick() != null) for (cc.joycreator.avatar.perform.Stick.Act a : host.stick().acts()) keys.add(a.key);
        return keys;
    }

    /** The quick moves this character is offered (Behaviours keys), as the Quick moves row shows them: Joybot names them (BOT4-f). */
    public List<String> quickMoves(CharacterDoc doc) {
        return Behaviours.available(doc.json, Behaviours.canJump(jumpActs()));
    }

    /** The moods the Moods row offers this character: none without eyelids. */
    public List<String> moods(CharacterDoc doc) {
        return hasRole(doc, "lidU") || hasRole(doc, "lidL") ? new ArrayList<>(Inputs.MOODS.keySet()) : new ArrayList<>();
    }

    /** Joybot's tap on a quick move: the same as the chip's. */
    public void pressQuickMove(String key, CharacterDoc doc) {
        quickMove(key, doc);
    }

    /** One tap on a behaviour button: it happens now, and a pass being recorded keeps what it drives. */
    private void quickMove(String key, CharacterDoc doc) {
        Inputs in = host.inputs();
        long now = System.currentTimeMillis();
        if (Behaviours.WAVE.equals(key)) {
            String id = Behaviours.waveButton(doc.json);
            if (id != null) in.pulse(id, now, Behaviours.WAVE_MS);
        } else if (Behaviours.JUMP.equals(key)) {
            if (host.stick() != null) host.stick().run("jump");
        } else {
            in.laugh(now);
        }
        paintChips();
    }

    private void paintChips() {
        Inputs in = host.inputs();
        for (int i = 0; i < moveChips.size(); i++) {                       // lit while it is happening
            String k = moveKeys.get(i);
            long now = System.currentTimeMillis();
            boolean on = Behaviours.LAUGH.equals(k) ? in.laughing(now) : Behaviours.WAVE.equals(k) && in.pulsing(waveId);
            paintChip(moveChips.get(i), on);
        }
        for (int i = 0; i < buttonChips.size(); i++) paintChip(buttonChips.get(i), in.isOn(buttonIds.get(i)));
        for (int i = 0; i < moodChips.size(); i++) paintChip(moodChips.get(i), moodNames.get(i).equals(in.moodName()));
        if (micChip != null) paintChip(micChip, in.micOn());
        if (showChip != null) paintChip(showChip, in.showOff());
        if (faceChip != null) {
            paintChip(faceChip, in.faceOn());
            int words = !in.faceOn() ? R.string.avatar_face : in.faceDrive().mode() == cc.joycreator.avatar.face.FaceDrive.Mode.TALK
                    ? R.string.avatar_face_talk : R.string.avatar_face_always;
            if (words != faceWords) {
                faceWords = words;
                faceChip.setText(words);
            }
        }
        if (faceSettingsChip != null) faceSettingsChip.setVisibility(in.faceOn() ? View.VISIBLE : View.GONE);
        if (faceSheet != null && faceSheet.isOpen()) {
            if (!in.faceOn()) faceSheet.close();                         // (the camera let go: nothing in the sheet works)
            else faceSheet.paint();
        }
    }

    // ── the take bar ──────────────────────────────────────────────────────────────────────────────

    private View takeBar(Context c) {
        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        rec = new RecordRing(c);                                         // the pilot's .recb: a 44 px ring with the red dot in it
        rec.setContentDescription(c.getString(R.string.avatar_hover_record));
        TooltipCompat.setTooltipText(rec, c.getString(R.string.avatar_hover_record));
        rec.setOnClickListener(v -> host.toggleRecord());
        bar.addView(rec, new LinearLayout.LayoutParams(px(RecordRing.SIZE_DP), px(RecordRing.SIZE_DP)));
        strip = new TakeStrip(c);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, px(54), 1f);          // (room for the words above the lane bars)
        sl.leftMargin = px(8);
        sl.rightMargin = px(8);
        bar.addView(strip, sl);
        play = round(c, "play_arrow", c.getString(R.string.avatar_hover_play));
        play.setOnClickListener(v -> host.togglePlay());
        bar.addView(play, new LinearLayout.LayoutParams(px(40), px(40)));
        back = round(c, "undo", c.getString(R.string.avatar_hover_take_back));
        back.setOnClickListener(v -> host.takeBack());
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(px(40), px(40));
        gap.leftMargin = px(6);
        bar.addView(back, gap);
        clear = round(c, "delete", c.getString(R.string.avatar_hover_clear_take));
        clear.setOnClickListener(v -> host.clearTake());
        bar.addView(clear, gap);
        paintTakeBar();
        return bar;
    }

    private void paintTakeBar() {
        Inputs in = host.inputs();
        boolean recording = in.recorder.recording(), playing = in.recorder.playing() && !recording;
        boolean hasTake = in.recorder.take() != null && in.recorder.take().n > 0;
        rec.setRecording(recording);                                     // (recording: solid pink, a white square in it; else the dot)
        paintRound(play, playing, Studio.ARMED);
        String icon = playing ? "stop" : "play_arrow";
        if (!icon.contentEquals(play.getText())) play.setText(icon);          // (every frame: setText relays out even when the same)
        play.setAlpha(hasTake || playing ? 1f : 0.35f);
        back.setAlpha(!recording && in.recorder.hasPassToTakeBack() ? 1f : 0.35f);
        clear.setAlpha(hasTake ? 1f : 0.35f);
    }

    /** On: solid {@code onColour} with the icon cut out (the owner's rule); off: borderless, in Studio's ink. */
    private void paintRound(TextView t, boolean on, int onColour) {
        Integer was = (Integer) t.getTag();                               // (painted every frame: only a change repaints)
        int now = on ? onColour : 0;
        if (was != null && was == now) return;
        t.setTag(now);
        if (on) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(onColour);
            t.setBackground(g);
        } else {
            android.util.TypedValue tv = new android.util.TypedValue();
            if (t.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) t.setBackgroundResource(tv.resourceId);
            else t.setBackground(null);
        }
        t.setTextColor(on ? Studio.GROUND : Studio.INK);
    }

    /**
     * The take bar's words as the lines it draws within {@code room}: one line when it fits, else its two sentences on two lines
     * (the owner, 11-28: "No take yet. Tap the red dot, then pe" was cut off), each cut short with an ellipsis only if it still
     * cannot fit. Package-visible for the emulator's check.
     */
    static String[] lines(String t, Paint p, float room) {
        android.text.TextPaint tp = new android.text.TextPaint(p);
        int cut = t.indexOf(". ");
        String[] parts = p.measureText(t) <= room || cut < 0 ? new String[]{t} : new String[]{t.substring(0, cut + 1), t.substring(cut + 2)};
        for (int k = 0; k < parts.length; k++)
            parts[k] = android.text.TextUtils.ellipsize(parts[k], tp, room, android.text.TextUtils.TruncateAt.END).toString();
        return parts;
    }

    private static int laneName(String lane) {
        switch (lane) {
            case "head": return R.string.avatar_lane_head;
            case "mouth": return R.string.avatar_lane_mouth;
            case "mood": return R.string.avatar_lane_mood;
            case "blink": return R.string.avatar_lane_blink;
            case "handL": return R.string.avatar_lane_handL;
            case "handR": return R.string.avatar_lane_handR;
            case "body": return R.string.avatar_lane_body;
            default: return R.string.avatar_lane_other;
        }
    }

    /** The take strip: drag to move through the take (silent), the time and length written on it, a bar per lane. */
    private final class TakeStrip extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        TakeStrip(Context c) {
            super(c);
            setContentDescription(c.getString(R.string.avatar_hover_strip));
            TooltipCompat.setTooltipText(this, c.getString(R.string.avatar_hover_strip));
            p.setTypeface(com.fadcam.ui.type.Type.body(c, com.fadcam.ui.type.Type.REGULAR));
            setFocusable(true);
        }

        /** Through the take by a twentieth, without a finger (ACC-1b). False with nothing to move through, or at its end. */
        private boolean step(int way) {
            Inputs in = host.inputs();
            double dur = in.recorder.duration(), now = in.recorder.clock();
            if (dur <= 0 || in.recorder.recording()) return false;
            double to = Math.max(0, Math.min(0.999 * dur, now + way * dur / 20));
            if (Math.abs(to - now) < 1e-6) return false;
            in.recorder.stop();
            in.recorder.scrubTo(to);
            invalidate();
            return true;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            Inputs in = host.inputs();
            double dur = in.recorder.duration();
            i.setClassName(android.widget.SeekBar.class.getName());
            boolean some = dur > 0 && !in.recorder.recording();
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(i).setStateDescription(some
                    ? getContext().getString(R.string.pad_take_at, String.format(Locale.US, "%.1f", in.recorder.clock()), String.format(Locale.US, "%.1f", dur))
                    : getContext().getString(in.recorder.recording() ? R.string.avatar_take_recording : R.string.avatar_no_take));
            if (!some) return;
            i.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            i.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override
        public boolean performAccessibilityAction(int action, android.os.Bundle args) {
            boolean on = action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
            if (!on && action != android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return super.performAccessibilityAction(action, args);
            boolean moved = step(on ? 1 : -1);
            if (moved) sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            return moved;
        }

        @Override
        public boolean onKeyDown(int key, android.view.KeyEvent e) {
            boolean moved = key == android.view.KeyEvent.KEYCODE_DPAD_LEFT ? step(-1) : key == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && step(1);
            return moved || super.onKeyDown(key, e);
        }

        @Override
        protected void onDraw(Canvas c) {
            Inputs in = host.inputs();
            float w = getWidth(), h = getHeight(), r = 10 * dp;
            p.setColor(Studio.PANEL);
            c.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            double dur = in.recorder.duration(), now = in.recorder.clock();
            double total = Math.max(dur, in.recorder.recording() ? now : 0);
            java.util.List<String> writing = in.recorder.recording() ? TakeLanes.writing(in.owners(System.currentTimeMillis())) : java.util.Collections.<String>emptyList();
            boolean hasTake = in.recorder.take() != null && total > 0;
            // The words (the time, "writing: Mouth, Mood") have their own grey line at the top; the lane bars and the playhead start
            // below it (the lead, 11-29: the pink words were drawn on the top pink bar, so they read as struck through).
            float lanesTop = hasTake ? 22 * dp : 4 * dp;
            if (hasTake) {                                                // one thin bar per lane that holds anything, pink while it is being written
                java.util.Map<String, Integer> len = TakeLanes.lengths(in.recorder.take());
                float lh = (h - 4 * dp - lanesTop) / TakeLanes.LANES.length;
                for (int i = 0; i < TakeLanes.LANES.length; i++) {
                    Integer n = len.get(TakeLanes.LANES[i]);
                    if (n == null) continue;
                    p.setColor(writing.contains(TakeLanes.LANES[i]) ? Studio.LIVE : Studio.RAISED);
                    float bw = Math.max(3 * dp, (float) ((w - 8 * dp) * Math.min(1, (n / (double) in.recorder.take().fps) / total)));
                    c.drawRoundRect(new RectF(4 * dp, lanesTop + i * lh + 0.5f, 4 * dp + bw, lanesTop + (i + 1) * lh - 0.5f), 1.5f * dp, 1.5f * dp, p);
                }
            }
            if (total > 0) {
                p.setColor(in.recorder.recording() ? Studio.LIVE : Studio.ARMED);
                float x = (float) (6 * dp + (w - 12 * dp) * Math.min(1, now / total));
                c.drawRect(x - dp, lanesTop, x + dp, h - 4 * dp, p);
            }
            p.setColor(Studio.INK_DIM);
            p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, com.fadcam.ui.faditor.SheetKit.DESC_SP, getResources().getDisplayMetrics()));
            if (!hasTake) {                                               // nothing recorded yet: the words in the middle (two lines when one cannot hold them)
                String t = getContext().getString(in.recorder.recording() ? R.string.avatar_take_recording : R.string.avatar_no_take);
                String[] lines = lines(t, p, w - 20 * dp);
                while (String.join("", lines).contains("\u2026") && p.getTextSize() > com.fadcam.ui.faditor.SheetKit.DESC_SP * dp) {
                    p.setTextSize(p.getTextSize() * .94f);                // bigger text, as long as every word is there
                    lines = lines(t, p, w - 20 * dp);
                }
                if (lines.length == 1) c.drawText(lines[0], 10 * dp, h / 2 + 4 * dp, p);
                else for (int k = 0; k < lines.length; k++) c.drawText(lines[k], 10 * dp, h / 2 - 3 * dp + 15 * dp * k, p);
            } else {
                String time = String.format(Locale.US, "%.1f / %.1f s", now, total);
                if (keyBar != null) {                                     // AVA-j: "Take 1" (or what is being written), the diamond line, the timer
                    String left = getContext().getString(R.string.avatar_kl_take_name);
                    if (!writing.isEmpty()) {
                        java.util.List<String> names = new java.util.ArrayList<>();
                        for (String l : writing) names.add(getContext().getString(laneName(l)));
                        left = getContext().getString(R.string.avatar_take_writing, names.size() > 1 ? names.get(0) + " +" + (names.size() - 1) : names.get(0));
                    }
                    keyBar.drawTopLine(c, p, w, 16 * dp, left, time, in.recorder.take(), total);
                    return;
                }
                c.drawText(time, 10 * dp, 16 * dp, p);
                if (!writing.isEmpty()) {                                 // the pilot's "writing: head, face" line, right of the time, grey like it
                    java.util.List<String> names = new java.util.ArrayList<>();
                    for (String l : writing) names.add(getContext().getString(laneName(l)));
                    String words = getContext().getString(R.string.avatar_take_writing, android.text.TextUtils.join(", ", names));
                    float room = w - 10 * dp - (10 * dp + p.measureText(time) + 10 * dp);
                    String first = names.size() > 1 ? names.get(0) + " +" + (names.size() - 1) : names.get(0);
                    if (p.measureText(words) > room && names.size() > 1)          // not all of them fit: the first, and how many more
                        words = getContext().getString(R.string.avatar_take_writing, first);
                    if (p.measureText(words) > room) words = first;               // a narrow bar (landscape): without the label
                    if (room > 40 * dp) {
                        p.setTextAlign(Paint.Align.RIGHT);
                        c.drawText(android.text.TextUtils.ellipsize(words, new android.text.TextPaint(p), room, android.text.TextUtils.TruncateAt.END).toString(), w - 10 * dp, 16 * dp, p);
                        p.setTextAlign(Paint.Align.LEFT);
                    }
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            Inputs in = host.inputs();
            double dur = in.recorder.duration();
            if (dur <= 0 || in.recorder.recording()) return true;
            if (keyBar != null && keyBar.touch(e)) return true;                  // a finger on a diamond picks it (AVA-j), it does not scrub
            getParent().requestDisallowInterceptTouchEvent(true);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN || e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                double f = Math.max(0, Math.min(0.999, (e.getX() - 6 * dp) / (getWidth() - 12 * dp)));
                in.recorder.stop();
                in.recorder.scrubTo(f * dur);
                invalidate();
            }
            return true;
        }
    }

    // ── small pieces ──────────────────────────────────────────────────────────────────────────────

    private interface Hold {
        void down();

        void up();
    }

    /**
     * The button's full words where they fit on one line at the smallest size, else its short words (look part 2: with the joystick
     * open on a sideways phone the middle column is about 40 dp and "Hold to talk" took two lines; a tablet has room for the whole).
     */
    private static void shortWhenNarrow(TextView t, String full, String brief) {
        t.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> {
            android.graphics.drawable.Drawable d = t.getCompoundDrawablesRelative()[0];      // (the padding only centres the two: the words have the rest)
            int room = (r - l) - (d == null ? 0 : d.getBounds().width() + t.getCompoundDrawablePadding());
            if (r - l <= 0) return;
            android.text.TextPaint p = new android.text.TextPaint(t.getPaint());
            p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 10, t.getResources().getDisplayMetrics()));
            String want = p.measureText(full) <= room ? full : p.measureText(brief) <= room || d == null ? brief : "";   // not even the short word: its picture alone, never "T..."
            if (!want.contentEquals(t.getText())) t.post(() -> t.setText(want));
        });
    }

    private TextView holdButton(Context c, String text, String hover, Hold h) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(compact ? 12 : 14);
        RoomType.control(t);
        // one line always: with the joystick open on a sideways phone the middle column is narrow and "Hold to talk" wrapped to two
        // lines (look part 2); the words step down to 10 sp before they would wrap, never up
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);         // (never silently cut: the look check reads an ellipsis)
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(t, 10, compact ? 12 : 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        paintHold(t, false);
        t.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    paintHold(t, true);
                    activeHolds.add(h);
                    h.down();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    paintHold(t, false);
                    if (activeHolds.remove(h)) h.up();
                    return true;
                default:
                    return true;
            }
        });
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        holdByTap(t, h, on -> paintHold(t, on));
        return t;
    }

    private interface Lit {
        void lit(boolean on);
    }

    /** Every hold button up, and drawn so; every pad a reader holds let go. */
    private void letGo() {
        for (HeadPad p : headPads) p.letGo();
        if (stickPad != null) stickPad.letGo();
        for (Hold held : new ArrayList<>(activeHolds)) {
            activeHolds.remove(held);
            held.up();
            Lit look = holdLook.get(held);
            if (look != null) look.lit(false);
        }
    }

    /** Another stage, or the app behind another: the button that lets go is out of reach, and a reader's tap has no finger to lift. */
    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible && activeHolds != null) letGo();                          // (null: the first call can come while the view is being made)
    }

    /** A screen reader taps, it cannot hold: its tap holds the button down, and the next one lets go. A finger is unchanged. */
    private void holdByTap(TextView t, Hold h, Lit look) {
        holdLook.put(h, look);
        androidx.core.view.ViewCompat.setAccessibilityDelegate(t, new androidx.core.view.AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View v, androidx.core.view.accessibility.AccessibilityNodeInfoCompat i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClassName(android.widget.ToggleButton.class.getName());
                i.setCheckable(true);
                i.setChecked(activeHolds.contains(h));
                i.setClickable(true);
                i.addAction(androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK);
            }

            @Override
            public boolean performAccessibilityAction(View v, int action, android.os.Bundle args) {
                if (action != androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_CLICK) return super.performAccessibilityAction(v, action, args);
                boolean hold = !activeHolds.contains(h);
                look.lit(hold);
                if (hold) {
                    activeHolds.add(h);
                    h.down();
                } else if (activeHolds.remove(h)) {
                    h.up();
                }
                v.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
                return true;
            }
        });
    }

    private void paintHold(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));                       // Studio's box corner (look ruling 12-11: was the pilot's 16); held, it goes pink
        g.setColor(on ? Studio.LIVE : Studio.RAISED);
        t.setBackground(g);
        t.setTextColor(on ? android.graphics.Color.WHITE : Studio.INK);
    }

    /** A take bar button as Studio's own: a Material icon ({@code ligature}), borderless, its hover label. */
    private TextView round(Context c, String ligature, String hover) {
        TextView t = new TextView(c);
        t.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        t.setText(ligature);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(22);
        t.setIncludeFontPadding(false);
        com.fadcam.ui.faditor.SheetKit.press(t);
        paintRound(t, false, Studio.ARMED);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        return t;
    }

    private TextView chip(Context c, String text, String hover, View.OnClickListener tap) {
        return RoomChip.make(c, text, false, hover, tap);
    }

    /** ON = solid cyan with the label punched out to the ground colour. */
    private void paintChip(TextView t, boolean on) {
        RoomChip.paint(t, on);
    }

    /** The icon and the words centred together in a wide button (the pilot's flex .talk), not the icon at the far edge. */
    private static void centreWithIcon(TextView t) {
        t.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> {
            android.graphics.drawable.Drawable d = t.getCompoundDrawablesRelative()[0];
            if (d == null || r - l <= 0) return;
            float need = d.getBounds().width() + t.getCompoundDrawablePadding() + t.getPaint().measureText(t.getText().toString());
            int pad = Math.max(0, Math.round((r - l - need) / 2f));
            if (pad != t.getPaddingStart()) t.post(() -> t.setPaddingRelative(pad, t.getPaddingTop(), pad, t.getPaddingBottom()));
        });
    }

    /** The pilot's eyelid picture for a mood (al-icons.js CHIP: 'Sleepy' -> mood-sleepy). */
    static int moodIcon(String mood) {
        switch (mood) {
            case "Relaxed": return R.drawable.av_ic_mood_relaxed;
            case "Sleepy": return R.drawable.av_ic_mood_sleepy;
            case "Angry": return R.drawable.av_ic_mood_angry;
            case "Sad": return R.drawable.av_ic_mood_sad;
            case "Cheery": return R.drawable.av_ic_mood_cheery;
            case "Wary": return R.drawable.av_ic_mood_wary;
            default: return R.drawable.av_ic_mood_neutral;
        }
    }

    /** The Turn right round slider's word: "front", or "90° left" (v is -100..100; the whole way round is 180 degrees each side). */
    private static String spinWord(Context c, int v) {
        return Math.abs(v) < 4 ? c.getString(R.string.avatar_turn_front)
                : c.getString(v < 0 ? R.string.avatar_turn_left : R.string.avatar_turn_right, Math.round(Math.abs(v) * 1.8f));
    }

    /** The Breeze's word, as the pilot's: "still", or "← 40" / "40 →" (v is -1..1). */
    static String breezeWord(Context c, double v) {
        if (Math.abs(v) < 0.06) return c.getString(R.string.avatar_weather_still);
        int n = (int) Math.round(Math.abs(v) * 100);
        return c.getString(v < 0 ? R.string.avatar_breeze_left : R.string.avatar_breeze_right, n);
    }

    private TextView label(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(Studio.INK_FAINT);
        t.setPadding(0, px(8), 0, px(6));
        return RoomType.label(t);
    }

    private static boolean hasRole(CharacterDoc d, String role) {
        final boolean[] has = {false};
        d.walk((n, depth, p) -> {
            if (role.equals(n.role)) has[0] = true;
        });
        return has[0];
    }

    private static boolean hasKey(CharacterDoc d, String key) {
        final boolean[] has = {false};
        d.walk((n, depth, p) -> {
            if (n.json.has(key)) has[0] = true;
        });
        return has[0];
    }

    /** The turn positions of the head's drawings: each angle's {@code at} (the first set that turns). */
    private static List<float[]> headAngles(CharacterDoc d) {
        final List<float[]> out = new ArrayList<>();
        d.walk((n, depth, p) -> {
            if (!out.isEmpty() || !"set".equals(n.type) || !"turn".equals(n.pickBy)) return;
            for (CharacterDoc.Node k : n.kids) {
                JSONArray at = k.json.optJSONArray("at");
                if (at != null && at.length() >= 2) out.add(new float[]{(float) at.optDouble(0), (float) at.optDouble(1)});
            }
        });
        return out;
    }
}
