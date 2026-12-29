package cc.joycreator.avatar.perform;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Where the performance comes from (the hands-on half of {@code tools/avatarlab/al-inputs.js}): the head pad, Hold to
 * talk, a mood, a blink, the buttons, the Breeze, and a recorded take all end up as ONE small record of signals per
 * frame, which the solver draws. Headless: the room's controls call the setters, a frame loop calls {@link #frame}.
 *
 * <p>Signal names are the take's own lanes (turnX, turnY, roll, mouth, vis, browL, browR, blinkL, blinkR, lidUp, lidLow,
 * lidTilt, wind, and {@code g:<button id>}), so whatever the solver reads from a take it reads from here.</p>
 */
public final class Inputs implements Walker.Body {
    /** A mood is three numbers for the lids and one for the brows: {upper lid, tilt, lower lid, brow}. */
    public static final Map<String, double[]> MOODS = Moods.TABLE;     // (its own small class, so a take's pose keys read it without the hands)

    /** Mouth shapes a babbling mouth moves between while Hold to talk is held. */
    private static final String[] BABBLE = {"Aa", "Oh", "Ee", "Aa", "W-Oo", "Aa", "M"};
    /** How long a mood or the Breeze stays "yours" (owned by the live hand) after it was last touched, in ms. */
    private static final long HOLD_MOOD_MS = 700, HOLD_WIND_MS = 600, BLINK_MS = 200;

    /** A hand's lanes in a take (the pilot's HAND): where the left and the right hand are, character pixels; null = at rest. */
    public static final String[] HAND_LANES = {"hLx", "hLy", "hRx", "hRy"};

    private static final long SPIN_OWN_MS = 500;
    private static final List<String> BODY_NAMES = java.util.Arrays.asList("turnX", "turnY", "roll", "sway", "bounce", "lookX", "lookY", "mouth", "vis",
            "browL", "browR", "blinkL", "blinkR", "lidUp", "lidLow", "lidTilt", "wind",
            "flip", "rootX", "rootY", "rootS", "walk", "fLr", "fRr", "spin");

    public final TakeRecorder recorder = new TakeRecorder();
    private final List<String> buttonIds = new ArrayList<>();
    private final Map<String, Boolean> trig = new LinkedHashMap<>();
    private final Set<String> touched = new HashSet<>();     // buttons pressed in this pass are yours to the end of it
    // behaviour buttons (P049): a laugh in progress (when it began, the mood it will give back) and buttons held on for a moment
    private long laughAt = -1;
    private String moodBeforeLaugh = "Neutral";
    private final Map<String, Long> pulseUntil = new LinkedHashMap<>();
    private final Random rnd = new Random(7);

    private double turnX, turnY, roll, mouth, wind;
    // Turn right round (the whole character on its ball) and the extra turn pads (one dial per set that has its own pad)
    private double spin, smSpin;
    private long spinUntil;                                  // the slider owns the body for a moment after each move (the pilot's 500 ms)
    private final Map<String, double[]> dials = new LinkedHashMap<>(), smDials = new LinkedHashMap<>();
    private final Set<String> dialHeld = new HashSet<>();
    // life (the pilot's step): a character that is alive by itself: eased movement, idle sway, darting eyes, auto blinks, breathing
    private org.json.JSONObject settings;                                    // null until the room gives it: then the raw hands are used as they are
    private final Random life = new Random(11);
    private double t, nextBlink = 1.5, blinkT = -1, nextDart = 1, dartX, dartY, smTurnX, smTurnY, smRoll, smSway, smBounce, smMouth, smLookX, smLookY, smBrowL, smBrowR, smLidUp, smLidLow, smLidTilt, smWind;
    private String vis = "Neutral", mood = "Neutral";
    private double[] moodNow = MOODS.get("Neutral");
    private boolean headHeld, talking, blinkHold, micOn, faceOn;
    private double mouthNow;                                              // the mouth as last given out, for the voice meter
    private boolean showOff, showTalking;                                     // the Show-off loop (PARITY 35) and its mouth right now
    private Map<String, Float> face;
    // the face camera (the pilot's face branch): its chip's modes, the hand-over from the head pad, its own lanes
    private final cc.joycreator.avatar.face.FaceDrive faceDrive = new cc.joycreator.avatar.face.FaceDrive();
    private final Set<String> faceLanes = new java.util.LinkedHashSet<>();   // the face's lanes (pt.*, face.*) so far, for a take
    private boolean faceSeen;                                                 // the face drives and is seen this frame
    private boolean shouldersSeen;                                            // the camera sees your shoulders (SHRUG-1)
    private double micOpen;
    private String micVis = "Neutral";
    private long moodUntil, windUntil, blinkUntil;
    // stance and colour-set levels: buttons ease them in and out (a spring for stances, a steady sweep for colour sets)
    private final List<String[]> stances = new ArrayList<>(), palettes = new ArrayList<>();   // {id, trig, time, bounce}
    private final Map<String, double[]> poseLevel = new LinkedHashMap<>();                    // id -> {level, velocity}
    private final Map<String, Double> toneLevel = new LinkedHashMap<>();
    private double leanX, leanY;                                                               // the joystick on a character that does not walk
    private boolean flipped;                                                                  // the character is turned round (walking the other way)
    private final Map<String, Double> poseBefore = new LinkedHashMap<>();                     // the stance levels as they were at the start of this frame
    private double babbleAt, babbleHold;
    private int babbleI;
    // a finger on a hand (the pilot's pose.handL / handR and sm.hL / hR): where the hand is wanted, where it is (eased), held
    private final double[][] handTo = new double[2][], handSm = new double[2][];
    private final boolean[] handHeld = new boolean[2];
    private boolean handsUsed;                                                                 // a hand was taken once: its lanes join the take

    /** The buttons this character has (ids), so their lanes exist in a take. */
    // ── what the walker asks of the hands ──────────────────────────────────────────────────────────

    /** The joystick on a character that does not walk: it leans the way the knob is pushed (0, 0 stands it up). */
    public void lean(double x, double y) {
        leanX = x;
        leanY = y;
    }

    @Override
    public boolean flip() {
        return flipped;
    }

    @Override
    public void setFlip(boolean f) {
        flipped = f;
    }

    @Override
    public void reverseTurn() {
        turnX = -turnX;
    }

    @Override
    public boolean heldHead() {
        return headHeld;
    }

    @Override
    public double[] placed(String held) {
        if ("handL".equals(held)) return handTo[0];       // a finger on a hand: where it put the hand (feet: not wired yet)
        if ("handR".equals(held)) return handTo[1];
        if ("footL".equals(held)) return footTo[0];
        if ("footR".equals(held)) return footTo[1];
        return null;
    }

    // ── a finger on a hand ────────────────────────────────────────────────────────────────────────

    private static int handIndex(String side) {
        return "R".equals(side) ? 1 : 0;
    }

    /**
     * A finger took the {@code side} hand ("L" or "R") and puts it at (x, y), character pixels: the hand eases there and
     * stays there after the finger lets go (the pilot's liveGrab / liveMove). While held, the hand is yours in a pass.
     */
    public void holdHand(String side, double x, double y) {
        int i = handIndex(side);
        handTo[i] = new double[] {x, y};
        handHeld[i] = true;
        handsUsed = true;
    }

    // a finger on a foot, or on the head itself

    private final double[][] footTo = new double[2][];

    /** A finger took the {@code side} foot ("L" or "R") and puts it at (x, y), stage coordinates (the pilot's pose.footL / footR). */
    public void holdFoot(String side, double x, double y) {
        footTo[handIndex(side)] = new double[] {x, y};
    }

    /** The finger let go. {@code stays}: the foot stays where it was put (a character that stands still); else it goes back under the body. */
    public void letGoFoot(String side, boolean stays) {
        if (!stays) footTo[handIndex(side)] = null;
    }

    /** Where the head pad is now (x, y; -1..1): a finger on the head itself starts from here. */
    public double[] headTurn() {
        return new double[] {turnX, turnY};
    }

    /** The finger let go: the hand stays where it was put. */
    public void letGoHand(String side) {
        handHeld[handIndex(side)] = false;
    }

    /** The hand goes back to rest (the pilot's double tap on an arm). */
    public void homeHand(String side) {
        int i = handIndex(side);
        handTo[i] = null;
        handHeld[i] = false;
    }

    public boolean handHeld(String side) {
        return handHeld[handIndex(side)];
    }


    /** A stance's level as it stood at the start of this frame (the walker reads last frame's, as the pilot does). */
    @Override
    public double stanceLevel(String poseId) {
        Double v = poseBefore.get(poseId);
        return v == null ? 0 : v;
    }

    @Override
    public boolean trigOn(String trigId) {
        return isOn(trigId);
    }

    @Override
    public void setTrig(String trigId, boolean on) {
        setButton(trigId, on);
    }

    /** The character's stances and colour sets (each with its button), so their levels follow the buttons. */
    public void setStances(org.json.JSONObject doc) {
        stances.clear();
        palettes.clear();
        org.json.JSONArray ps = doc.optJSONArray("poses"), cs = doc.optJSONArray("palettes");
        for (int i = 0; ps != null && i < ps.length(); i++) {
            org.json.JSONObject p = ps.optJSONObject(i);
            if (p != null) stances.add(new String[]{p.optString("id"), p.optString("trig"), String.valueOf(p.optDouble("time", 0.6)), String.valueOf(p.optBoolean("bounce", false))});
        }
        for (int i = 0; cs != null && i < cs.length(); i++) {
            org.json.JSONObject p = cs.optJSONObject(i);
            if (p != null) palettes.add(new String[]{p.optString("id"), p.optString("trig"), String.valueOf(p.optDouble("time", 0.9)), "false"});
        }
    }

    /** The buttons that belong to stances (a stance's pose key lets the others go). */
    public List<String> stanceButtons() {
        List<String> out = new ArrayList<>();
        for (String[] p : stances) if (!p[1].isEmpty()) out.add(p[1]);
        return out;
    }

    /** Stance levels ease in and out on a spring that starts gently and settles without a bump (or a small one when it is bouncy). */
    private void easeLevels(double dt, Map<String, Object> out) {
        for (Map.Entry<String, double[]> e : poseLevel.entrySet()) poseBefore.put(e.getKey(), e.getValue()[0]);
        for (String[] p : stances) {
            boolean on = !p[1].isEmpty() && out.get("g:" + p[1]) instanceof Number && ((Number) out.get("g:" + p[1])).doubleValue() > 0.5;
            double[] st = poseLevel.get(p[0]);
            if (st == null) {
                st = new double[2];
                poseLevel.put(p[0], st);
            }
            double tgt = on ? 1 : 0, x = st[0], v = st[1], om = 5.4 / Math.max(0.08, Double.parseDouble(p[2])), z = Boolean.parseBoolean(p[3]) ? 0.6 : 1, h = dt / 3;
            for (int i = 0; i < 3; i++) {
                v += (om * om * (tgt - x) - 2 * z * om * v) * h;
                x += v * h;
            }
            if (Math.abs(tgt - x) < 0.0006 && Math.abs(v) < 0.004) {
                x = tgt;
                v = 0;
            }
            st[0] = x;
            st[1] = v;
            out.put("pose:" + p[0], x);
        }
        for (String[] p : palettes) {
            boolean on = !p[1].isEmpty() && out.get("g:" + p[1]) instanceof Number && ((Number) out.get("g:" + p[1])).doubleValue() > 0.5;
            double tgt = on ? 1 : 0, x = toneLevel.containsKey(p[0]) ? toneLevel.get(p[0]) : 0, step = dt / Math.max(0.05, Double.parseDouble(p[2]));
            x = x < tgt ? Math.min(tgt, x + step) : Math.max(tgt, x - step);
            toneLevel.put(p[0], x);
            out.put("tone:" + p[0], x);
        }
    }

    /** The character's settings (blinkAuto, blinkEvery, breathe, breathRate, idle, eyesLead); with them the character is alive by itself. */
    public void setSettings(org.json.JSONObject s) {
        settings = s == null ? new org.json.JSONObject() : s;
    }

    /** How deep the chest is now (-1..1), from the clock and the character's breathing rate; 0 when it does not breathe. */
    public double breath() {
        if (settings == null || !settings.optBoolean("breathe", true)) return 0;
        return Math.sin(t * 2 * Math.PI * settings.optDouble("breathRate", 0.28));
    }

    /** The clock the life runs on, in seconds. */
    public double time() {
        return t;
    }

    private static double ease(double cur, double to, double rate, double dt) {
        return cur + (to - cur) * (1 - Math.exp(-rate * dt));
    }

    private static double clamp(double v, double a, double b) {
        return v < a ? a : v > b ? b : v;
    }

    public void setButtons(List<String> ids) {
        buttonIds.clear();
        buttonIds.addAll(ids);
    }

    // ── the hands ─────────────────────────────────────────────────────────────────────────────────

    /** A finger on the head pad: -1..1 each way. */
    public void head(double x, double y) {
        turnX = Math.max(-1, Math.min(1, x));
        turnY = Math.max(-1, Math.min(1, y));
        headHeld = true;
    }

    public void releaseHead() {
        headHeld = false;
    }

    /** Turn right round: -1 (left round to the back) .. 1; the slider owns the body for a moment after each move. */
    public void spin(double v, long nowMs) {
        spin = Math.max(-1, Math.min(1, v));
        spinUntil = nowMs + SPIN_OWN_MS;
    }

    public double spinNow() {
        return spin;
    }

    /** A finger on an extra turn pad ({@code name}: the set's dial): -1..1 each way; it owns the head lane until it lifts. */
    public void dial(String name, double x, double y) {
        dials.put(name, new double[] {Math.max(-1, Math.min(1, x)), Math.max(-1, Math.min(1, y))});
        dialHeld.add(name);
    }

    public void releaseDial(String name) {
        dialHeld.remove(name);
    }

    /** Where the pad's set is turned to now (never null). */
    public double[] dialNow(String name) {
        double[] d = dials.get(name);
        return d == null ? new double[2] : d.clone();
    }

    /**
     * The Show-off loop (the pilot's {@code inp.auto}): the character performs by itself, looking around, tilting, swaying
     * and talking in turns. Whatever a finger holds (the head pad, Hold to talk, the face camera) stays the finger's.
     * Switching it off puts the head and mouth back at rest, as the pilot does.
     */
    public void setShowOff(boolean on) {
        if (showOff && !on) {
            turnX = turnY = roll = 0;
            if (showTalking) {
                mouth = 0;
                vis = "Neutral";
            }
            showTalking = false;
        }
        showOff = on;
    }

    public boolean showOff() {
        return showOff;
    }

    /** How open the mouth is now (0..1), from whatever drives it: a voice, Hold to talk, the face or the loop. The voice meter shows it. */
    public double mouthLevel() {
        return mouthNow;
    }

    /** Hold to talk. */
    public void talk(boolean on) {
        talking = on;
        if (!on) {
            mouth = 0;
            vis = "Neutral";
        }
    }

    /** The microphone is listening: the mouth follows the voice (its openness 0..1 and mouth shape) and is yours while it is on. */
    public void mic(boolean on) {
        micOn = on;
        if (!on) {
            micOpen = 0;
            micVis = "Neutral";
        }
    }

    public boolean micOn() {
        return micOn;
    }

    /**
     * The face camera is on: head, eyes, brows and mouth are the face's while it drives (straight away when it starts; the
     * Face chip's second tap, {@link #faceDrive()}{@code .setMode(TALK)}, only while Hold to talk is held).
     */
    public void face(boolean on) {
        faceOn = on;
        if (!on) face = null;
        if (on && faceDrive.mode() == cc.joycreator.avatar.face.FaceDrive.Mode.OFF) faceDrive.setMode(cc.joycreator.avatar.face.FaceDrive.Mode.ALWAYS);
        if (!on) faceDrive.setMode(cc.joycreator.avatar.face.FaceDrive.Mode.OFF);
    }

    public boolean faceOn() {
        return faceOn;
    }

    /** The Face chip's modes and the hand-over from the head pad (the head moves from where the pad was: no jump in or out). */
    public cc.joycreator.avatar.face.FaceDrive faceDrive() {
        return faceDrive;
    }

    /** The Puff button (held, like Blink): the cheek puff a part can follow, camera or not. */
    public void puff(boolean on) {
        faceDrive.puff(on);
    }

    private static final String[] SHRUG_LANES = {"shrugL", "shrugR", "shrug"};
    private double tryShrug;

    /** Motion's Try slider (SHRUG-1): a shrug to see without the camera, while the finger is on it (0: none). */
    public void tryShrug(double v) {
        tryShrug = Math.max(0, Math.min(1, v));
    }

    /** What the face camera saw this frame, as it came (null: none), for walking with your face. */
    public Map<String, Float> faceNow() {
        return faceOn ? face : null;
    }

    /** What the face camera saw this frame (the take's own lane names; null or empty when no face is seen). */
    public void faceSaw(Map<String, Float> signals) {
        face = signals;
    }

    /** What the microphone heard this frame. */
    public void micHeard(double open, String shape) {
        micOpen = Math.max(0, Math.min(1, open));
        micVis = shape == null ? "Neutral" : shape;
    }

    public void blinkHold(boolean on) {
        blinkHold = on;
    }

    public boolean blinkHeld() {
        return blinkHold;
    }

    /** A tap on Blink. */
    public void blinkNow(long nowMs) {
        blinkUntil = nowMs + BLINK_MS;
    }

    public void mood(String name, long nowMs) {
        double[] m = MOODS.get(name);
        if (m == null) return;
        mood = name;
        moodNow = m;
        moodUntil = nowMs + HOLD_MOOD_MS;
    }

    public String moodName() {
        return mood;
    }

    /** The Breeze slider: -1 (left) to 1 (right). */
    /** The breeze now, -1..1 (the Weather slider is drawn at it, so a rebuilt card never says "still" while the wind blows). */
    private double bodyX, bodyY, bodyS = 1, bodyWalk, bodyFl, bodyFr;
    private boolean bodyActive;

    /**
     * Where the walker has put the body (the pilot's rootX, rootY, rootS, walk and the feet's roll), and whether a finger or a walk
     * is driving it now: while it is, a pass writes these lanes, and a take plays them back (X6 P9: walking was never recorded).
     */
    public void body(double x, double y, double s, double walk, double footL, double footR, boolean active) {
        bodyX = x;
        bodyY = y;
        bodyS = s;
        bodyWalk = walk;
        bodyFl = footL;
        bodyFr = footR;
        bodyActive = active;
    }

    public double windNow() {
        return wind;
    }

    public void breeze(double v, long nowMs) {
        wind = Math.abs(v) < 0.06 ? 0 : Math.max(-1, Math.min(1, v));
        windUntil = nowMs + HOLD_WIND_MS;
    }

    /** Behaviour button: a laugh. The mouth shakes and the mood goes Cheery for {@link Behaviours#LAUGH_MS}, then the old mood returns. */
    public void laugh(long nowMs) {
        if (!Behaviours.laughing(laughAt < 0 ? -1 : nowMs - laughAt)) moodBeforeLaugh = mood;     // (a second tap mid-laugh restarts it, keeping the first mood)
        laughAt = nowMs;
    }

    public boolean laughing(long nowMs) {
        return laughAt >= 0 && Behaviours.laughing(nowMs - laughAt);
    }

    /** Behaviour button: hold a button on for {@code ms}, then let it go by itself (a wave). */
    public void pulse(String id, long nowMs, long ms) {
        setButton(id, true);
        pulseUntil.put(id, nowMs + ms);
    }

    /** True while a pulsed button is still on for its moment. */
    public boolean pulsing(String id) {
        return id != null && pulseUntil.containsKey(id);
    }

    /** Each frame: a laugh's mouth and mood, and the buttons whose moment is over. */
    private void tickBehaviours(long nowMs) {
        if (laughAt >= 0) {
            long since = nowMs - laughAt;
            if (Behaviours.laughing(since)) {
                mouth = Behaviours.laughMouth(since);
                vis = "Aa";
                mood(Behaviours.LAUGH_MOOD, nowMs);
            } else {
                laughAt = -1;
                mouth = 0;
                vis = "Neutral";
                mood(moodBeforeLaugh, nowMs);
            }
        }
        if (!pulseUntil.isEmpty()) {
            for (java.util.Iterator<Map.Entry<String, Long>> it = pulseUntil.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Long> e = it.next();
                if (nowMs < e.getValue()) continue;
                setButton(e.getKey(), false);
                it.remove();
            }
        }
    }

    public void toggleButton(String id) {
        setButton(id, !isOn(id));
    }

    public void setButton(String id, boolean on) {
        if (isOn(id) == on) return;
        trig.put(id, on);
        if (recorder.recording()) touched.add("g:" + id);
    }

    public boolean isOn(String id) {
        Boolean b = trig.get(id);
        return b != null && b;
    }

    /** Head to the middle, no buttons, no wind, neutral mood. */
    public void letGoOfEverything() {
        turnX = turnY = roll = mouth = wind = 0;
        spin = 0;
        spinUntil = 0;
        for (double[] d : dials.values()) d[0] = d[1] = 0;
        dialHeld.clear();
        vis = "Neutral";
        mood = "Neutral";
        moodNow = MOODS.get("Neutral");
        headHeld = talking = blinkHold = false;
        showOff = showTalking = false;                       // (the pilot's resetPose does not stop the loop, but its Let go chip does)
        trig.clear();
        laughAt = -1;                                        // a laugh and a wave in progress stop too (P049)
        pulseUntil.clear();
        // the hands go home too (the pilot's resetPose: handL = handR = null); a new character never inherits the last
        // one's hand places (X6 P13)
        for (int i = 0; i < 2; i++) {
            handTo[i] = null;
            handSm[i] = null;
            handHeld[i] = false;
            footTo[i] = null;
        }
        handsUsed = false;
    }

    // ── a pass ────────────────────────────────────────────────────────────────────────────────────

    public void record() {
        touched.clear();
        recorder.record();
    }

    // ── one frame ─────────────────────────────────────────────────────────────────────────────────

    /** Who is being driven by a live hand right now. */
    public Set<String> owners(long nowMs) {
        Set<String> o = new HashSet<>();
        if (headHeld) o.add("head");
        if (handHeld[0]) o.add("handL");
        if (handHeld[1]) o.add("handR");
        if (talking || micOn) o.add("mouth");
        if (laughing(nowMs)) {                             // a laugh drives the mouth and the mood (P049)
            o.add("mouth");
            o.add("mood");
        }
        if (talking) o.add("mood");                        // Hold to talk owns the brows and lids too (the pilot's held.face; X6 P14)
        if (faceSeen) {                                    // (the pilot's owned(): only while the face drives and is seen)
            o.add("head");
            o.add("mouth");
            o.add("mood");
            o.add("blink");
            o.add("facepins");
            o.add("puff");
        }
        if (bodyActive || nowMs < spinUntil) o.add("body");
        if (!dialHeld.isEmpty()) o.add("head");
        if (faceDrive.puffing()) o.add("puff");
        if (shouldersSeen) o.add("shoulders");
        if (nowMs < moodUntil) o.add("mood");
        if (blinkHold || nowMs < blinkUntil) o.add("blink");
        if (nowMs < windUntil) o.add("wind");
        o.addAll(touched);
        return o;
    }

    /** Every signal a take may hold: the body's own, one lane per button, and whatever the take already has. */
    public List<String> channels() {
        List<String> n = new ArrayList<>(BODY_NAMES);
        for (String id : buttonIds) n.add("g:" + id);
        for (String k : faceLanes) if (!n.contains(k)) n.add(k);
        for (String k : dials.keySet()) {
            n.add("dx:" + k);
            n.add("dy:" + k);
        }
        if (handsUsed) for (String k : HAND_LANES) if (!n.contains(k)) n.add(k);
        Take t = recorder.take();
        if (t != null) for (String k : t.ch.keySet()) if (!n.contains(k)) n.add(k);
        return n;
    }

    /** What the live hands say now (before a take is laid under them). */
    public Map<String, Object> live(long nowMs, double dt) {
        tickBehaviours(nowMs);
        // the face camera first (the pilot's face branch): it gives the targets the hands would, which then ease as theirs do
        cc.joycreator.avatar.face.FaceDrive.Out fo = faceDrive.apply(faceOn ? face : null, talking, headHeld, nowMs < moodUntil, turnX, turnY, roll, dt);
        boolean faceDrives = faceOn && faceDrive.drives(talking), faceEx = fo.expression;
        faceSeen = fo.drives;
        shouldersSeen = fo.shoulders;
        if (talking && !fo.drives) babble(dt);               // (a face seen while talking: the mouth is yours, not a babble)
        boolean showTalk = showOff && !talking && !micOn && !faceOn && (t % 7.5) < 4.2;   // the loop talks for 4.2 s of every 7.5
        if (showTalk) babble(dt);
        else if (showTalking) {
            mouth = 0;
            vis = "Neutral";
        }
        showTalking = showTalk;
        t += dt;
        boolean blink = blinkHold || nowMs < blinkUntil;
        double lookX = fo.drives ? fo.lookX : 0, lookY = fo.drives ? fo.lookY : 0, sway = 0, bounce = 0;
        double tx = fo.head ? fo.turnX : turnX, ty = fo.head ? fo.turnY : turnY, ro = fo.head ? fo.roll : roll;
        if (showOff && !faceDrives) {                        // the pilot's auto branch: slow looks round, a tilt and a sway, unless held
            if (!headHeld && !fo.head) {
                tx = 0.9 * Math.sin(t * 0.55);
                ty = 0.55 * Math.sin(t * 0.37 + 1);
                ro = 0.3 * Math.sin(t * 0.8);
            }
            if (!bodyActive) sway = 0.5 * Math.sin(t * 0.9);
        }
        double mo = faceEx ? fo.mouth : mouth;
        if (micOn && !talking) mo = faceEx ? Math.max(mo, micOpen) : micOpen;
        double bl = faceEx ? fo.browL : moodNow[3], bR = faceEx ? fo.browR : moodNow[3];
        double lu = faceEx ? fo.lidUp : moodNow[0], ll = faceEx ? fo.lidLow : moodNow[2], lt = faceEx ? fo.lidTilt : moodNow[1], wi = wind;
        if (settings != null) {
            // idle life: small movements even when nobody is touching it; eased so nothing snaps (resting while the face drives)
            double idle = settings.optBoolean("idle", true) && !faceDrives ? 1 : 0;
            tx += idle * 0.035 * Math.sin(t * 0.43);
            ty += idle * 0.03 * Math.sin(t * 0.31 + 2);
            sway += idle * 0.07 * Math.sin(t * 0.52);
            smTurnX = ease(smTurnX, clamp(tx, -1, 1), 11, dt);
            smTurnY = ease(smTurnY, clamp(ty, -1, 1), 11, dt);
            smRoll = ease(smRoll, ro, 10, dt);
            smSway = ease(smSway, sway, 8, dt);
            smBounce = ease(smBounce, bounce, 12, dt);
            smMouth = ease(smMouth, mo, mo > smMouth ? 38 : 22, dt);
            // eyes go first, the head follows, plus small darts
            nextDart -= dt;
            if (nextDart <= 0) {
                nextDart = 1.6 + life.nextDouble() * 2.6;
                dartX = (life.nextDouble() - 0.5) * 0.5;
                dartY = (life.nextDouble() - 0.5) * 0.3;
            }
            boolean lead = settings.optBoolean("eyesLead", true);
            if (!fo.drives) {                                // (a face seen: the eyes look where yours do)
                lookX = (lead ? clamp((tx - smTurnX) * 2.6, -1, 1) : 0) + idle * dartX;
                lookY = (lead ? clamp((ty - smTurnY) * 2.6, -1, 1) : 0) + idle * dartY;
            }
            smLookX = ease(smLookX, clamp(lookX, -1, 1), 26, dt);
            smLookY = ease(smLookY, clamp(lookY, -1, 1), 26, dt);
            double lift = mo > 0.75 ? 0.25 : 0;
            smBrowL = ease(smBrowL, bl + lift, 14, dt);
            smBrowR = ease(smBrowR, bR + lift, 14, dt);
            smLidUp = ease(smLidUp, lu, 12, dt);
            smLidLow = ease(smLidLow, ll, 12, dt);
            smLidTilt = ease(smLidTilt, lt, 10, dt);
            smWind = ease(smWind, wi, 3, dt);
            // blinks: uneven on purpose
            if (blinkT >= 0) {
                blinkT += dt;
                if (blinkT >= 0.11) blinkT = -1;
                else blink = true;
            } else if (settings.optBoolean("blinkAuto", true) && !faceEx) {     // (your own blinks, while the face gives them)
                nextBlink -= dt;
                if (nextBlink <= 0) {
                    blinkT = 0;
                    double every = settings.optDouble("blinkEvery", 3.6);
                    nextBlink = life.nextDouble() < 0.18 ? 0.24 : every * (0.45 + life.nextDouble() * 1.1);
                }
            }
            tx = smTurnX;
            ty = smTurnY;
            ro = smRoll;
            mo = smMouth < 0.015 ? 0 : smMouth;
            lookX = smLookX;
            lookY = smLookY;
            sway = smSway + leanX;
            bounce = smBounce + leanY;
            bl = smBrowL;
            bR = smBrowR;
            lu = smLidUp;
            ll = smLidLow;
            lt = smLidTilt;
            wi = smWind;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("turnX", tx);
        m.put("turnY", ty);
        m.put("roll", ro);
        m.put("flip", flipped ? 1.0 : 0.0);
        smSpin = ease(smSpin, spin, 11, dt);
        m.put("spin", Math.abs(smSpin) < 0.002 ? 0.0 : smSpin);
        for (Map.Entry<String, double[]> e : dials.entrySet()) {      // each extra pad eases like the head's
            double[] q = smDials.get(e.getKey());
            if (q == null) smDials.put(e.getKey(), q = new double[2]);
            q[0] = ease(q[0], e.getValue()[0], 11, dt);
            q[1] = ease(q[1], e.getValue()[1], 11, dt);
            m.put("dx:" + e.getKey(), Math.abs(q[0]) < 0.002 ? 0.0 : q[0]);
            m.put("dy:" + e.getKey(), Math.abs(q[1]) < 0.002 ? 0.0 : q[1]);
        }
        m.put("rootX", bodyX);
        m.put("rootY", bodyY);
        m.put("rootS", bodyS);
        m.put("walk", bodyWalk);
        m.put("fLr", bodyFl);
        m.put("fRr", bodyFr);
        m.put("sway", sway);
        m.put("bounce", bounce);
        m.put("lookX", lookX);
        m.put("lookY", lookY);
        boolean followMic = micOn && !talking;
        mouthNow = clamp(mo, 0, 1);
        m.put("mouth", mo);                                 // (without the character's settings these are the hands as they are)
        m.put("vis", followMic ? micVis : faceEx ? fo.vis : vis);
        m.put("browL", bl);
        m.put("browR", bR);
        m.put("blinkL", faceEx ? fo.blinkL : blink ? 1.0 : 0.0);
        m.put("blinkR", faceEx ? fo.blinkR : blink ? 1.0 : 0.0);
        m.put("lidUp", lu);
        m.put("lidTilt", lt);
        m.put("lidLow", ll);
        m.put("wind", wi);
        for (String id : buttonIds) m.put("g:" + id, isOn(id) ? 1.0 : 0.0);
        m.putAll(fo.lanes);                                  // the face's own lanes: points pt.<i>.x/y, expressions face.<name>
        if (tryShrug > 0) for (String k : SHRUG_LANES) {     // Motion's Try: at least that much shrug
            Object v = m.get(k);
            m.put(k, Math.max(tryShrug, v instanceof Number ? ((Number) v).doubleValue() : 0));
        }
        if (handsUsed) {                                     // hands: eased toward where a finger put them; null = at rest (the pilot's flat())
            for (int i = 0; i < 2; i++) {
                double[] want = handTo[i];
                if (want == null) handSm[i] = null;
                else if (handSm[i] == null) handSm[i] = want.clone();
                else {
                    double k = 1 - Math.exp(-20 * dt);
                    handSm[i][0] += (want[0] - handSm[i][0]) * k;
                    handSm[i][1] += (want[1] - handSm[i][1]) * k;
                }
                m.put(HAND_LANES[i * 2], handSm[i] == null ? null : (Object) handSm[i][0]);
                m.put(HAND_LANES[i * 2 + 1], handSm[i] == null ? null : (Object) handSm[i][1]);
            }
        }
        faceLanes.addAll(fo.lanes.keySet());
        return m;
    }

    /**
     * One frame: the live hands, with the take under them. Returns the signals the solver draws. While recording only
     * what is being driven is written; the rest of the old take plays under it.
     */
    public Map<String, Object> frame(double dt, long nowMs) {
        Map<String, Object> live = live(nowMs, dt);
        double at = recorder.clock();                                      // (the frame's moment, before the clock steps on)
        boolean shows = recorder.showing();
        Map<String, Object> played = recorder.step(dt, live, channels(), owners(nowMs));
        Map<String, Object> out = new LinkedHashMap<>(live);
        out.putAll(played);
        if (shows && recorder.take() != null && !recorder.take().keys.isEmpty()) PoseKeys.apply(recorder.take().keys, at, out, stanceButtons(), false);   // AVA-j: poses on top, melted by the stances' springs below
        easeLevels(dt, out);
        return out;
    }

    /** The mouth moves while Hold to talk is held: open and shut, changing shape. */
    private void babble(double dt) {
        babbleAt -= dt;
        if (babbleAt <= 0) {
            babbleAt = 0.09 + rnd.nextDouble() * 0.12;
            babbleHold = 0.35 + rnd.nextDouble() * 0.65;
            babbleI = (babbleI + 1 + rnd.nextInt(3)) % BABBLE.length;
        }
        mouth += (babbleHold - mouth) * Math.min(1, dt * 18);
        vis = mouth < 0.12 ? "Neutral" : BABBLE[babbleI];
    }
}
