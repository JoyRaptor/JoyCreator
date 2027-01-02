package com.fadcam.ui.lobby;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.motion.Motion;

/**
 * JOYBOT.
 *
 * <p>Two frames of white line art on transparency — {@code joybot_neutral} and
 * {@code joybot_smile} — registered on his HANDS, so that swapping them squashes him
 * rather than moving or resizing him. The art carries no colour of its own: tint it, or
 * put it on a disc with {@link #setOrb}.
 *
 * <h3>What he does, and why each one earns its frames</h3>
 * <ul>
 *   <li><b>Idle hover.</b> A slow float, about 1.6% of his height, on a ~4 second cycle.
 *       He is the only thing on the lobby that is a CHARACTER rather than a control, and a
 *       character that is perfectly still is a picture of a character. The amplitude is
 *       deliberately below the threshold where you would describe it as "moving" — you
 *       notice it only if you look at him directly, which is exactly when you want to.</li>
 *   <li><b>Smile on push.</b> JoyRaptor's instruction. The smile comes with a downward dip of
 *       {@link #DIP_FRACTION}, which is his note that "his body moves down about 5% when
 *       smiling in the art" — applied here as motion rather than baked into the frames, so
 *       it eases instead of cutting.</li>
 *   <li><b>Smile on scroll.</b> Also his: "on scroll gesture in screens it looks like he's
 *       watching and reacting". He reacts to the content moving, then settles.</li>
 * </ul>
 *
 * <h3>The animation is not allowed to cost anything</h3>
 * Everything here moves {@code translationY} and {@code alpha}, which are compositor
 * properties — no layout pass, no redraw of the two bitmaps. The idle animator is torn down
 * whenever he is off-screen or detached, because an infinite animator that survives the
 * screen it belongs to is the classic way a "subtle" flourish turns into a battery
 * complaint nobody can trace. {@link Motion#reduced(Context)} switches all of it off.
 */
public final class JoybotView extends FrameLayout {

    /** How far he dips when he smiles, as a fraction of his own height. */
    private static final float DIP_FRACTION = 0.05f;
    /** Idle float amplitude, as a fraction of his height. */
    private static final long HOVER_PERIOD_MS = JoybotHover.PERIOD_MS;
    /** How long a smile lasts before he settles back. */
    private static final long SMILE_HOLD_MS = 1100L;
    /** Cross-fade between the two faces. Fast: an expression is a change, not a dissolve. */
    private static final long FACE_SWAP_MS = 130L;

    private final ImageView neutral;
    private final ImageView smile;

    @Nullable private ValueAnimator hover;
    private float hoverOffset = 0f;
    private float dipOffset = 0f;
    private boolean smiling = false;

    private final Runnable settle = this::stopSmiling;

    public JoybotView(Context c) { this(c, null); }
    public JoybotView(Context c, @Nullable AttributeSet a) { this(c, a, 0); }

    public JoybotView(Context c, @Nullable AttributeSet a, int def) {
        super(c, a, def);
        neutral = face(R.drawable.joybot_neutral, 1f);
        smile   = face(R.drawable.joybot_smile, 0f);
        addView(neutral);
        addView(smile);
        setClipChildren(false);
        setClipToPadding(false);
    }

    // ── the shared canvas ───────────────────────────────────────────────────
    // Both frames live on one 360x564 canvas, registered on the BOTTOM OF HIS HANDS.
    //
    // That anchor is JoyRaptor's, and it is the reason he squashes instead of resizing. The
    // two frames are scaled so their hand-to-hand spans match, which leaves the smiling
    // head 246x295 against the neutral's 231x319 -- wider and shorter at nearly the same
    // area. Pinning the hands then makes that compression happen DOWNWARD from the crown
    // rather than upward from the base: "blinking pulling his tummy up is weirder than
    // blinking pulling his crown down."
    //
    // The box below is the NEUTRAL body. Everything above it is headroom only the smile's
    // spark strokes ever enter. Fractions, not pixels, so re-exporting the art at another
    // resolution cannot silently move him.
    private static final float BODY_TOP = 0.2074f;
    private static final float BODY_BOT = 0.9663f;
    private static final float BODY_L   = 0.0417f;
    private static final float BODY_R   = 0.9611f;

    /**
     * How much of the box he fills when he is sitting on an orb.
     *
     * <p>Without an orb he fills it. On one he has to clear a CIRCLE, and a circle's
     * usable width shrinks toward its top and bottom — his hands are at his widest exactly
     * where the disc is still wide, but his base ring and his crown are not, so fitting him
     * edge to edge would push both outside the disc and make it look like a badge he is
     * falling out of.
     */
    private static final float ORB_FILL = 0.76f;

    private boolean onOrb = false;

    // ── THE ANIMATED HALF ───────────────────────────────────────────────────
    // JoyRaptor: "he will when large or in chat be an animated claymation style avatar ...
    // he greets you as a claymation and then he flies up into the corner and flattens into
    // the white icon."
    //
    // The stills and the film are two representations of ONE character, so they live in one
    // view rather than in two that call sites have to choose between. Everything public here
    // — setTint, setOrb, react, watch — behaves identically whichever is playing, which is
    // the point: the lobby chrome should not need to know that Joybot has learned to move.
    @Nullable private FilmView film;

    /**
     * Play a spritesheet instead of the stills.
     *
     * <p>Pass null to go back to the line art. The view keeps its size, its orb, its tint
     * and its idle hover across the swap, so a call site that set Joybot up once never has
     * to set him up again.
     */
    public void setFilm(@Nullable JoybotFilm f) {
        // The colour character has no orb under him: the orb is the icon's seat (owner, 09-18:
        // the claymation "flattens into the white icon").
        android.graphics.drawable.Drawable seat = getBackground();
        if (seat != null) seat.setAlpha(f != null && f.isActor() ? 0 : 255);
        if (f == null) {
            if (film != null) { removeView(film); film = null; }
            neutral.setVisibility(VISIBLE);
            smile.setVisibility(VISIBLE);
            return;
        }
        if (film == null) {
            film = new FilmView(getContext());
            film.setLayoutParams(new LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
            addView(film);
            film.calm = calmThruster;
            film.motion.roomy = roomy;
            film.seatDp = seatDp;
        }
        // The stills are HIDDEN rather than removed: a one-shot film finishing has to hand
        // the face back instantly, and re-inflating two ImageViews at that moment would
        // drop the frame the handover happens on.
        neutral.setVisibility(INVISIBLE);
        smile.setVisibility(INVISIBLE);
        film.onFinished = null;
        film.play(f);
    }

    /**
     * The entrance: he plays out, then flattens into the icon he is in the chrome.
     *
     * <p>The flatten is a scale toward the view's own bounds plus a cross-fade to the still,
     * which is what "flattens into the white icon" has to mean mechanically — the claymation
     * is a photographed object with depth and the icon is a flat line drawing, so the
     * transition is from one to the other, not a shrink of the first.
     *
     * <p>{@code onDone} fires after the still is fully in place, so a caller can chain the
     * fly-to-corner without guessing at a duration.
     */
    public void playThenFlatten(@NonNull JoybotFilm f, @Nullable Runnable onDone) {
        setFilm(f);
        if (film == null) { if (onDone != null) onDone.run(); return; }
        film.onFinished = () -> {
            neutral.setVisibility(VISIBLE);
            neutral.setAlpha(0f);
            neutral.animate().alpha(1f).setDuration(FACE_SWAP_MS * 2)
                    .setInterpolator(Motion.EASE_OUT).start();
            film.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f)
                    .setDuration(FACE_SWAP_MS * 2)
                    .setInterpolator(Motion.EASE_IN_OUT)
                    .withEndAction(() -> {
                        setFilm(null);
                        if (onDone != null) onDone.run();
                    }).start();
        };
    }

    /**
     * One cell of a spritesheet, on a clock.
     *
     * <p>Drives itself with postInvalidateOnAnimation rather than a ValueAnimator: the film
     * already knows which cell belongs to a timestamp, so all this needs is "draw again next
     * vsync", and going through an animator would add a second source of timing that could
     * disagree with the first.
     */
    private static final class FilmView extends View {
        @Nullable JoybotFilm f;
        @Nullable Runnable onFinished;
        private final android.graphics.RectF box = new android.graphics.RectF();
        private final android.graphics.Paint paint =
                new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

        /** The colour character is drawn as he is: a tint would flatten him to a silhouette. */
        private final android.graphics.Paint plain =
                new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

        // ── life on top of the drawings (owner, 11-13: "use the squash and stretch ... extra zest") ──
        // The frames change eight times a second; between them he would be a cut-out. So he hovers and moves with
        // his body language all the time (JoybotBody, owner's picks of 11-15 evening), and every new pose lands with
        // a small squash that springs back. All of it pivots on his peg, so his cone never slides.
        private static final float POP_MS = 240f;
        private static final float POP_SMALL = 0.035f, POP_BIG = 0.09f;
        private int lastShown = -1;
        private long popAt = 0L;
        private boolean popBig = false;

        FilmView(android.content.Context c) { super(c); }

        // ── his calm thruster on his seat (owner, 14 Nov: "fade away to a very calm glow and calm low
        // emission once he's in place") ──
        // A faint plasma push ring every 1.1 s, drifting a little way off his hover peg as it grows and
        // fades; the same rings the arrival's GL stage puffs in its calm phase, drawn here so nothing
        // has to render on the GPU while the chat sits still. Only while he sits at home.
        boolean calm;
        /** His rings fire fast: lifted, hovering, flying down or home by air (job 21), wherever he is. */
        boolean ringsLit;
        private static final int RINGS = 3;
        private static final long RING_EVERY_MS = 1100L, RING_LIFE_MS = 1300L;
        private final long[] ringBorn = new long[RINGS];
        private final float[] ringSize = new float[RINGS];
        private int ringNext;
        private long lastRing;
        private final java.util.Random dice = new java.util.Random();
        private final android.graphics.Paint ringCore = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint ringGlow = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF ringBox = new android.graphics.RectF();

        // -- choreography on top of the frames (owner, 11-15: "squash and stretch, pacing, moving around to add extra
        // depth ... he can do a flip. He can have his particle effects and things going off ... when he's searching, he
        // can be kind of searching around"), from the animation's acts.json "moves" --
        private static final long FLIP_MS = 650L;

        /** Drift, hop (with a squash on landing), a backflip as it starts, and size; all about his peg or body. */
        private void choreograph(@NonNull Canvas canvas, @NonNull JoybotFilm f, float px, float py, float cy, long now) {
            JoybotFilm.Moves mv = f.moves();
            f.turnForDrift(false);
            if (mv == null) return;
            float dp = getResources().getDisplayMetrics().density;
            long t = Math.max(0L, now - f.startedAt());
            // A one-shot drifts out and comes back, so it hands over to the next pose where it began (no jump).
            long once = f.onceMs();
            float env = once > 0L ? (float) Math.sin(Math.PI * Math.min(1.0, t / (double) once)) : 1f;
            if (mv.driftDp > 0f && mv.driftMs > 0f) {
                double ph = t / (double) mv.driftMs * Math.PI * 2.0;
                canvas.translate((float) Math.sin(ph) * mv.driftDp * dp * env, 0f);
                f.turnForDrift(Math.cos(ph) < 0.0);          // he faces the way he is moving
            }
            if (mv.hopDp > 0f && mv.hopMs > 0f) {
                float ph = (t % (long) mv.hopMs) / mv.hopMs;
                canvas.translate(0f, -4f * ph * (1f - ph) * mv.hopDp * dp * env);
                float q = ph < .1f ? (1f - ph / .1f) * .08f : ph > .92f ? (ph - .92f) / .08f * .05f : 0f;
                canvas.scale(1f + q, 1f - q, px, py);
                if (mv.sparks && ph < .1f && t > 200L && now - lastSpark > 40L) {   // a few off each landing
                    lastSpark = now;
                    spark(px, py, 2, dp);
                }
            }
            if (mv.flip && t < FLIP_MS) flip(canvas, t / (float) FLIP_MS, px, cy, dp);
            if (mv.scale != 1f) canvas.scale(mv.scale, mv.scale, px, py);
            if (mv.sparks && t < 2600L && now - lastSpark > 70L) {
                lastSpark = now;
                spark(px, cy, 1, dp);
            }
        }

        /** A backflip at fraction {@code u}: up, over backwards about his body centre, and down again. */
        private static void flip(@NonNull Canvas canvas, float u, float px, float cy, float dp) {
            float e = u < .5f ? 4f * u * u * u : 1f - (float) Math.pow(-2f * u + 2f, 3) / 2f;
            canvas.translate(0f, -4f * u * (1f - u) * 34f * dp);
            canvas.rotate(-360f * e, px, cy);
        }

        // -- tricks on top of whatever plays (owner, 11-15): a backflip, hopping on one foot, begging, rolling over and
        // shaking with electric zaps, asked for in words or by a tap; and a word that pops above his head and floats away
        // ("oopsies!" when a tap wakes him, "wheee!" when he is flung) --
        /** Which trick is playing ({@link JoybotView#TRICK_FLIP} ...), 0 for none, and when it started (uptime ms). */
        int trick;
        long trickAt = 0L;
        private boolean trickSparked;
        private long lastHopLand = -1L, zapAt = -1L;
        private final float[] zaps = new float[3 * 12];
        private int zapCount;
        @Nullable private android.graphics.Paint zapCore, zapGlow;
        private final android.graphics.Path zapPath = new android.graphics.Path();

        static long trickMs(int k) {
            switch (k) {
                case TRICK_FLIP: return FLIP_MS;
                case TRICK_HOP: return 2400L;
                case TRICK_ROLL: return 1700L;
                case TRICK_SHAKE: return 1500L;
                case TRICK_BEG: return 2300L;
                case TRICK_PERK: return 760L;
                case TRICK_DUST: return 1300L;
                default: return 0L;
            }
        }

        private long lastDust;

        /** The trick's motion at {@code ft} ms, about his peg ({@code px, py}) and body centre ({@code cy}). */
        private void applyTrick(@NonNull Canvas canvas, long ft, float px, float py, float cy, float dp) {
            float total = trickMs(trick), env = (float) Math.sin(Math.PI * Math.min(1f, ft / total));
            switch (trick) {
                case TRICK_FLIP:
                    flip(canvas, ft / (float) FLIP_MS, px, cy, dp);
                    if (!trickSparked && ft > FLIP_MS * .4f) { trickSparked = true; spark(px, cy, 10, dp); }
                    break;
                case TRICK_HOP: {
                    // on one foot: springy hops that lean one way then the other, wandering side to side
                    long period = 340L;
                    int n = (int) (ft / period);
                    float ph = (ft % period) / (float) period;
                    float h = 15f * dp * (.55f + .45f * env);
                    canvas.translate((float) Math.sin(ft / 1200.0 * Math.PI * 2.0) * 16f * dp * env, -4f * ph * (1f - ph) * h);
                    canvas.rotate((n % 2 == 0 ? 9f : -9f) * (float) Math.sin(Math.PI * ph), px, py);
                    float q = ph < .12f ? .2f * (1f - ph / .12f) : 0f, st = ph >= .12f && ph < .35f ? .12f * (float) Math.sin(Math.PI * (ph - .12f) / .23f) : 0f;
                    canvas.scale(1f + q - st * .6f, 1f - q + st, px, py);
                    if (ph < .1f && n != lastHopLand) { lastHopLand = n; spark(px, py, 2, dp); }
                    break;
                }
                case TRICK_ROLL: {
                    // a roll along the floor and back: down, over to the right, a breath, back over to the left
                    float a, x;
                    if (ft < 200L) { a = 0f; x = 0f; canvas.scale(1.12f, .88f, px, py); }
                    else if (ft < 900L) { float u = easeIO((ft - 200L) / 700f); a = 360f * u; x = 72f * dp * u; }
                    else if (ft < 1000L) { a = 360f; x = 72f * dp; }
                    else { float u = easeIO((ft - 1000L) / 700f); a = 360f * (1f - u); x = 72f * dp * (1f - u); }
                    canvas.translate(x, 0f);
                    canvas.rotate(a, px, cy);
                    break;
                }
                case TRICK_SHAKE:
                    canvas.translate((float) Math.sin(ft / 1000.0 * Math.PI * 2.0 * 16.0) * 4f * dp * env, 0f);
                    canvas.rotate((float) Math.sin(ft / 1000.0 * Math.PI * 2.0 * 13.0) * 7f * env, px, cy);
                    break;
                case TRICK_BEG: {
                    // eager little bounces and a pleading wiggle
                    float b = (float) Math.abs(Math.sin(ft / 380.0 * Math.PI));
                    canvas.translate(0f, -b * 6f * dp * env);
                    canvas.rotate((float) Math.sin(ft / 760.0 * Math.PI * 2.0) * 5f * env, px, py);
                    canvas.scale(1f + .04f * (1f - b) * env, 1f - .04f * (1f - b) * env, px, py);
                    break;
                }
                case TRICK_PERK: {
                    // perks up (owner, 12-04, options arriving; Pixar, not a cartoon): a crouch to wind up, a small
                    // spring, stretched on the way up, and a soft squash as he lands
                    float t = ft / (float) trickMs(TRICK_PERK);
                    if (t < .22f) {
                        float q = .10f * (float) Math.sin(Math.PI * t / .22f * .5f);
                        canvas.scale(1f + q, 1f - q, px, py);
                    } else if (t < .78f) {
                        float u = (t - .22f) / .56f;
                        canvas.translate(0f, -4f * u * (1f - u) * 13f * dp);
                        float st = u < .35f ? .07f * (float) Math.sin(Math.PI * u / .35f) : 0f;
                        canvas.scale(1f - st * .6f, 1f + st, px, py);
                    } else {
                        float u = (t - .78f) / .22f;
                        float q = .08f * (float) Math.sin(Math.PI * u);
                        canvas.scale(1f + q, 1f - q, px, py);
                    }
                    break;
                }
                case TRICK_DUST: {
                    // brushes himself down: a soft wiggle, and a few specks of dust drift off him
                    canvas.translate((float) Math.sin(ft / 1000.0 * Math.PI * 2.0 * 6.0) * 2.5f * dp * env, 0f);
                    canvas.rotate((float) Math.sin(ft / 1000.0 * Math.PI * 2.0 * 5.0) * 4f * env, px, cy);
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - lastDust > 110L && ft < trickMs(TRICK_DUST) - 300L) {
                        lastDust = now;
                        dust(px + (dice.nextFloat() - .5f) * 30f * dp, cy + (dice.nextFloat() - .2f) * 26f * dp, 2, dp);
                    }
                    break;
                }
                default:
                    break;
            }
        }

        private static float easeIO(float t) {
            t = Math.max(0f, Math.min(1f, t));
            return t < .5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
        }

        /** Little electric zaps crackling round him while he shakes: jagged, white-blue, a new set every 70 ms. */
        private void drawZaps(@NonNull Canvas canvas, long now, float cx, float cy, float r) {
            if (trick != TRICK_SHAKE || now - trickAt >= trickMs(TRICK_SHAKE)) return;
            float dp = getResources().getDisplayMetrics().density;
            if (zapCore == null) {
                zapCore = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                zapCore.setStyle(android.graphics.Paint.Style.STROKE);
                zapCore.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                zapCore.setStrokeWidth(1.6f * dp);
                zapCore.setColor(0xFFEAFBFF);
                zapGlow = new android.graphics.Paint(zapCore);
                zapGlow.setStrokeWidth(5f * dp);
                zapGlow.setColor(0x663AB8FF);
            }
            if (zapAt < 0L || now - zapAt > 70L) {
                zapAt = now;
                zapCount = 2 + dice.nextInt(2);
                for (int i = 0; i < zapCount; i++) {
                    zaps[i * 3] = (float) (dice.nextDouble() * Math.PI * 2.0);
                    zaps[i * 3 + 1] = r * (.75f + .3f * dice.nextFloat());
                    zaps[i * 3 + 2] = dice.nextLong();
                }
                if (dice.nextBoolean()) spark(cx, cy, 1, dp);
            }
            java.util.Random jag = new java.util.Random();
            for (int i = 0; i < zapCount; i++) {
                jag.setSeed((long) zaps[i * 3 + 2]);
                double a = zaps[i * 3];
                float x = cx + (float) Math.cos(a) * zaps[i * 3 + 1], y = cy + (float) Math.sin(a) * zaps[i * 3 + 1];
                zapPath.reset();
                zapPath.moveTo(x, y);
                double dir = a + Math.PI / 2 * (jag.nextBoolean() ? 1 : -1);
                for (int k = 0; k < 4; k++) {
                    double turn = dir + (jag.nextDouble() - .5) * 1.6;
                    float len = (4f + 3f * jag.nextFloat()) * dp;
                    x += (float) Math.cos(turn) * len;
                    y += (float) Math.sin(turn) * len;
                    zapPath.lineTo(x, y);
                }
                canvas.drawPath(zapPath, zapGlow);
                canvas.drawPath(zapPath, zapCore);
            }
        }
        @Nullable String word;
        long wordAt;
        private static final long WORD_MS = 1300L;
        @Nullable private android.graphics.Paint wordPaint;

        /** A squash that springs back, as if he had been bumped. */
        void pop() {
            popAt = android.os.SystemClock.uptimeMillis();
            popBig = true;
            invalidate();
        }

        private void drawWord(@NonNull Canvas canvas, long now, float headTop) {
            if (word == null) return;
            long age = now - wordAt;
            if (age >= WORD_MS) { word = null; return; }
            float dp = getResources().getDisplayMetrics().density;
            if (wordPaint == null) {
                wordPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                wordPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                wordPaint.setTextSize(15f * getResources().getDisplayMetrics().scaledDensity);
                android.graphics.Typeface tf = null;
                try { tf = androidx.core.content.res.ResourcesCompat.getFont(getContext(), R.font.archivo_variable); }
                catch (RuntimeException ignored) { /* the system bold */ }
                wordPaint.setTypeface(android.graphics.Typeface.create(tf != null ? tf : android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
                wordPaint.setShadowLayer(6f * dp, 0f, 0f, 0xCCFF2FB8);
            }
            float u = age / (float) WORD_MS;
            float x = Math.min(1f, age / 170f) - 1f;
            float grow = 1f + 2.70158f * x * x * x + 1.70158f * x * x;          // overshoots a little, then settles
            float rise = 16f * dp * (1f - (1f - u) * (1f - u));
            float alpha = u < .7f ? 1f : 1f - (u - .7f) / .3f;
            wordPaint.setColor(android.graphics.Color.argb(Math.round(255 * alpha), 255, 244, 251));
            int s = canvas.save();
            canvas.translate(getWidth() / 2f, headTop - 4f * dp - rise);
            canvas.scale(grow, grow);
            canvas.rotate(-6f);
            canvas.drawText(word, 0f, 0f, wordPaint);
            canvas.restoreToCount(s);
        }

        // a few of his plasma sparks and glints: white-hot cooling to pink, made of the same stuff as his thruster
        private static final int SPARKS = 40;
        private final float[] sx = new float[SPARKS], sy = new float[SPARKS], svx = new float[SPARKS], svy = new float[SPARKS];
        private final long[] sBorn = new long[SPARKS];
        private final boolean[] sGlint = new boolean[SPARKS];
        /** A speck of dust rather than a spark: soft grey, floats down slowly. */
        private final boolean[] sDust = new boolean[SPARKS];
        private int sNext;
        private long lastSpark, lastSparkDraw;
        private final android.graphics.Paint sparkPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path glintPath = new android.graphics.Path();

        private void spark(float x, float y, int n, float dp) {
            long now = android.os.SystemClock.uptimeMillis();
            for (int i = 0; i < n; i++) {
                int k = sNext;
                sNext = (sNext + 1) % SPARKS;
                double a = dice.nextDouble() * Math.PI * 2.0;
                float r = (14f + dice.nextFloat() * 22f) * dp;
                sx[k] = x + (float) Math.cos(a) * r;
                sy[k] = y + (float) Math.sin(a) * r * .8f;
                float sp = (40f + dice.nextFloat() * 90f) * dp;
                svx[k] = (float) Math.cos(a) * sp;
                svy[k] = (float) Math.sin(a) * sp - 60f * dp;
                sBorn[k] = now;
                sGlint[k] = dice.nextInt(4) == 0;
                sDust[k] = false;
            }
        }

        private void drawSparks(@NonNull Canvas canvas, long now) {
            float dt = lastSparkDraw == 0L ? 0f : Math.min(.05f, (now - lastSparkDraw) / 1000f);
            lastSparkDraw = now;
            float dp = getResources().getDisplayMetrics().density;
            for (int k = 0; k < SPARKS; k++) {
                if (sBorn[k] == 0L) continue;
                if (sDust[k]) {
                    float age = (now - sBorn[k]) / 1100f;
                    if (age >= 1f) { sBorn[k] = 0L; continue; }
                    svx[k] *= (float) Math.pow(.5, dt);
                    sx[k] += svx[k] * dt;
                    sy[k] += svy[k] * dt;
                    float a = (float) Math.sin(Math.PI * age) * .55f;
                    sparkPaint.setColor(android.graphics.Color.argb(Math.round(255 * a), 214, 204, 196));
                    canvas.drawCircle(sx[k], sy[k], (1.1f + .9f * (1f - age)) * dp, sparkPaint);
                    continue;
                }
                float age = (now - sBorn[k]) / 520f;
                if (age >= 1f) { sBorn[k] = 0L; continue; }
                svy[k] += 260f * dp * dt;
                svx[k] *= (float) Math.pow(.4, dt);
                sx[k] += svx[k] * dt;
                sy[k] += svy[k] * dt;
                float a = (1f - age) * (1f - age), core = Math.max(0f, 1f - age * 2.5f);
                if (sGlint[k]) {
                    float s1 = (float) Math.sin(Math.PI * age), L = 5f * dp * s1;
                    sparkPaint.setColor(android.graphics.Color.argb(Math.round(230 * s1), 255, 220, 245));
                    glintPath.reset();
                    glintPath.moveTo(sx[k], sy[k] - L * 1.6f); glintPath.lineTo(sx[k] + L * .22f, sy[k]);
                    glintPath.lineTo(sx[k], sy[k] + L * 1.6f); glintPath.lineTo(sx[k] - L * .22f, sy[k]); glintPath.close();
                    glintPath.moveTo(sx[k] - L * 1.6f, sy[k]); glintPath.lineTo(sx[k], sy[k] + L * .22f);
                    glintPath.lineTo(sx[k] + L * 1.6f, sy[k]); glintPath.lineTo(sx[k], sy[k] - L * .22f); glintPath.close();
                    canvas.drawPath(glintPath, sparkPaint);
                } else {
                    sparkPaint.setColor(android.graphics.Color.argb(Math.round(255 * a), 255, Math.round(80 + 170 * core), Math.round(200 + 50 * core)));
                    canvas.drawCircle(sx[k], sy[k], Math.max(.6f, 1.8f * (1f - age * .5f)) * dp, sparkPaint);
                }
            }
        }

        // his hover and body language (owner, 11-15 evening: hover D, 12 dp above the seat, a thruster puff now and then)
        final JoybotBody motion = new JoybotBody();
        final JoybotBody.Pose bp = new JoybotBody.Pose();
        /** How far below his peg the seat is, dp: the rings drop to it. */
        float seatDp = 3.5f;
        private float sparkPx, sparkPy;
        /** Sparks his body language throws (an idea's pop, a celebration's landings), from his resting peg. */
        private final JoybotBody.Sparks sparker = (xd, yd, n, ground) -> {
            float d = getResources().getDisplayMetrics().density;
            spark(sparkPx + xd * d, sparkPy + (ground ? seatDp * d : yd * d), n, d);
        };

        private void drawCalmRings(@NonNull Canvas canvas, float px, float py, long now, boolean puff, float dropMax) {
            View host = (View) getParent();
            boolean home = ringsLit || (host != null && Math.abs(host.getTranslationX()) < 1f && Math.abs(host.getTranslationY()) < 1f
                    && Math.abs(host.getRotation()) < .5f);
            if (home && (puff || now - lastRing >= (ringsLit ? 260L : RING_EVERY_MS))) {
                lastRing = now;
                ringBorn[ringNext] = now;
                ringSize[ringNext] = .25f + .75f * dice.nextFloat();
                ringNext = (ringNext + 1) % RINGS;
            }
            float dp = getResources().getDisplayMetrics().density;
            ringCore.setStyle(android.graphics.Paint.Style.STROKE);
            ringGlow.setStyle(android.graphics.Paint.Style.STROKE);
            // faint or red-hot: the user's choice (RingHeat; UI-DIALOGS §K, default faint)
            boolean heat = RingHeat.hot(getContext());
            float peak = RingHeat.peak(heat), line = RingHeat.line(heat), glowK = RingHeat.glow(heat), white = RingHeat.white(heat);
            for (int i = 0; i < RINGS; i++) {
                if (ringBorn[i] == 0L) continue;
                long age = now - ringBorn[i];
                if (age >= RING_LIFE_MS) continue;
                float f = age / (float) RING_LIFE_MS, f0 = ringSize[i];
                float rad = (3.64f + 12.6f * (1f - (1f - f) * (1f - f))) * f0 * dp;
                // drifts off the peg, slowing, and spreads on the seat's sill below him
                float drop = Math.min(Math.max(1f * dp, dropMax), 13f * dp * (1f - (float) Math.pow(.3, age / 1000.0)));
                // born at its heat's strength, white-hot (red-hot) or pink (faint), cooling to pink as it spreads
                float alpha = (float) Math.pow(1f - f, 1.6) * peak, hot = Math.max(0f, 1f - f * 2.2f) * white;
                ringBox.set(px - rad, py + drop - rad * .3f, px + rad, py + drop + rad * .3f);
                if (glowK > 0f) {
                    ringGlow.setStrokeWidth((5f + 8f * f) * dp);
                    ringGlow.setColor(android.graphics.Color.argb(Math.min(255, Math.round(255 * alpha * .22f * glowK)), 255, 40, 190));
                    canvas.drawOval(ringBox, ringGlow);
                }
                ringCore.setStrokeWidth((2f * (1f - f * .6f) + 2.4f * f) * line * dp);
                ringCore.setColor(android.graphics.Color.argb(Math.round(255 * alpha),
                        255, Math.round(70 + 175 * hot), Math.round(200 + 50 * hot)));
                canvas.drawOval(ringBox, ringCore);
            }
        }

        void play(@NonNull JoybotFilm film) {
            this.f = film;
            film.start(android.os.SystemClock.uptimeMillis());
            lastShown = -1;
            popAt = android.os.SystemClock.uptimeMillis();
            popBig = true;
            setAlpha(1f);
            setScaleX(1f);
            setScaleY(1f);
            postInvalidateOnAnimation();
        }

        void setFilmTint(int colour) {
            paint.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    colour, android.graphics.PorterDuff.Mode.SRC_ATOP));
        }

        // -- thrown (owner, 12-04): while he tumbles, his own drawings of the turn are shown instead of the film (which
        // carries on underneath), stretched a little along his flight. The card never flips; only the view rolls. --
        /** The tumble's drawing, shown instead of {@link #f} while he is thrown; null otherwise. */
        @Nullable JoybotFilm puppet;
        /** Stretch along his flight (0 = none) and the flight's direction in his own frame, degrees. */
        float stretch, stretchDeg;

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (f == null || getWidth() == 0) return;
            if (puppet != null) { drawPuppet(canvas, puppet); return; }
            // Fit the cell, preserving its aspect. A claymation cell is a photograph of a
            // physical object; stretching it is immediately visible in a way that stretching
            // line art is not.
            float cw = f.cellWidth(), ch = f.cellHeight();
            android.graphics.RectF body = f.focus();
            if (body != null && body.width() > 0f && body.height() > 0f) {
                // His BODY fills the view, as the stills' body does; what he holds may reach
                // outside it (clipChildren is off all the way up).
                float s = Math.min(getWidth() / (cw * body.width()), getHeight() / (ch * body.height()));
                float left = getWidth() / 2f - cw * s * body.centerX();
                float top = getHeight() / 2f - ch * s * body.centerY();
                box.set(left, top, left + cw * s, top + ch * s);
            } else {
                float s = Math.min(getWidth() / cw, getHeight() / ch);
                float w = cw * s, h = ch * s;
                box.set((getWidth() - w) / 2f, (getHeight() - h) / 2f,
                        (getWidth() + w) / 2f, (getHeight() + h) / 2f);
            }
            long now = android.os.SystemClock.uptimeMillis();
            final float dp = getResources().getDisplayMetrics().density;
            final float px = getWidth() / 2f, py = body != null ? box.top + box.height() * body.bottom : 0f;
            if (f.isActor() && body != null) {
                // his hover and his body language (JoybotBody): where he is relative to his resting place this frame
                sparkPx = px;
                sparkPy = py;
                motion.pose(now, f.body(), bp, sparker);
                if (calm) drawCalmRings(canvas, px + bp.x * dp, py + bp.y * dp, now, bp.ring, (seatDp - bp.y) * dp);
            }
            int saved = canvas.save();
            if (f.isActor() && body != null) {
                float age = (now - popAt) / POP_MS;
                float k = 0f;
                if (age < 1f) {
                    float fade = (1f - age) * (1f - age);
                    k = fade * (popBig ? POP_BIG : POP_SMALL) * (float) Math.cos(age * Math.PI * 1.5);
                }
                canvas.translate(bp.x * dp, bp.y * dp);
                canvas.rotate(bp.rot, px, py);
                canvas.scale((bp.sx + k) * bp.scale, (bp.sy - k) * bp.scale, px, py);
                float cy = box.top + box.height() * body.centerY();
                choreograph(canvas, f, px, py, cy, now);
                if (bp.face < 0) f.turnForDrift(true);              // pacing, reading: he faces the way he goes
                long ft = now - trickAt;
                if (trick != 0 && ft < trickMs(trick)) applyTrick(canvas, ft, px, py, cy, getResources().getDisplayMetrics().density);
                else if (trick != 0 && trick != TRICK_SHAKE) trick = 0;
            }
            f.draw(canvas, box, f.isActor() ? plain : paint, now);
            canvas.restoreToCount(saved);
            if (f.isActor() && body != null) {
                drawZaps(canvas, now, getWidth() / 2f, box.top + box.height() * body.centerY(), box.width() * body.width() * .62f);
                if (trick == TRICK_SHAKE && now - trickAt >= trickMs(TRICK_SHAKE)) trick = 0;
                drawSparks(canvas, now);
                drawWord(canvas, now, box.top + box.height() * body.top);
            }
            if (f.shownFrame() != lastShown) {
                if (lastShown != -1) { popAt = now; popBig = false; }
                lastShown = f.shownFrame();
            }
            if (f.isFinished()) {
                Runnable done = onFinished;
                onFinished = null;                 // once
                if (done != null) post(done);
                Runnable chain = f.takeOnEnd();
                if (chain != null) post(chain);
                // He holds the last frame while his next animation opens, still hovering (his body language runs on).
                if (f.isActor()) postInvalidateOnAnimation();
            } else {
                postInvalidateOnAnimation();
            }
        }

        /** His tumble: the chosen drawing, fitted like the film, stretched along his flight; his sparks and words on top. */
        private void drawPuppet(@NonNull Canvas canvas, @NonNull JoybotFilm p) {
            float cw = p.cellWidth(), ch = p.cellHeight();
            android.graphics.RectF body = p.focus();
            if (body == null || body.width() <= 0f || body.height() <= 0f) body = new android.graphics.RectF(0f, 0f, 1f, 1f);
            float s = Math.min(getWidth() / (cw * body.width()), getHeight() / (ch * body.height()));
            float left = getWidth() / 2f - cw * s * body.centerX();
            float top = getHeight() / 2f - ch * s * body.centerY();
            box.set(left, top, left + cw * s, top + ch * s);
            long now = android.os.SystemClock.uptimeMillis();
            float px = getWidth() / 2f, cy = box.top + box.height() * body.centerY();
            int saved = canvas.save();
            if (stretch > 0f) {
                // along the flight, keeping his volume: longer one way, thinner the other
                canvas.rotate(stretchDeg, px, cy);
                canvas.scale(1f + stretch, 1f / (1f + stretch), px, cy);
                canvas.rotate(-stretchDeg, px, cy);
            }
            p.draw(canvas, box, plain, now);
            canvas.restoreToCount(saved);
            drawSparks(canvas, now);
            drawWord(canvas, now, box.top + box.height() * body.top);
            postInvalidateOnAnimation();
        }

        // a little dust off him as he brushes himself down (job 21's glide, owner 12-04: no zaps for dust)
        void dust(float x, float y, int n, float dp) {
            for (int i = 0; i < n; i++) {
                int k = sNext;
                spark(x, y, 1, dp);
                sDust[k] = true;
                sGlint[k] = false;
                svy[k] = (10f + dice.nextFloat() * 30f) * dp;           // drifts down and sideways, slowly
                svx[k] *= .35f;
            }
        }
    }

    private ImageView face(int res, float alpha) {
        ImageView v = new ImageView(getContext());
        v.setImageResource(res);
        // MATRIX, not FIT_CENTER.
        //
        // FIT_CENTER fits the whole 360x540 canvas, headroom included, so in a 40dp chrome
        // slot Joybot came out as a tiny distant figure whose head was about 16dp — the
        // headroom was eating a third of his box for something that is visible for one
        // second when he smiles.
        //
        // The matrix fits his BODY to the view and lets the sparks fall outside it. Both
        // frames get the SAME matrix, which is the whole point of registering them: they
        // stay locked to each other, and when he smiles the sparks pop above the view's own
        // bounds. clipChildren is off all the way up, so that reads as delight rather than
        // as clipping.
        v.setScaleType(ImageView.ScaleType.MATRIX);
        v.setAlpha(alpha);
        v.setLayoutParams(new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        return v;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        fit(neutral, w, h);
        fit(smile, w, h);
    }

    private void fit(ImageView v, int w, int h) {
        android.graphics.drawable.Drawable d = v.getDrawable();
        if (d == null || w == 0 || h == 0) return;
        float iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) return;

        float bodyW = iw * (BODY_R - BODY_L);
        float bodyH = ih * (BODY_BOT - BODY_TOP);
        float fill = onOrb ? ORB_FILL : 1f;
        float s = Math.min(w * fill / bodyW, h * fill / bodyH);

        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(s, s);
        // Centre the BODY box in the view, not the canvas.
        m.postTranslate((w - bodyW * s) / 2f - iw * BODY_L * s,
                        (h - bodyH * s) / 2f - ih * BODY_TOP * s);
        v.setImageMatrix(m);
    }

    /** Tint both faces. The art is white, so this is a straight multiply. */
    public void setTint(int colour) {
        neutral.setColorFilter(colour);
        smile.setColorFilter(colour);
        // The claymation is full-colour art, so a tint would normally be wrong on it — but
        // the chrome's white-on-disc treatment applies to whichever representation is
        // showing, and a half-tinted handover looks like a bug. Callers that want the film
        // in its own colours simply do not tint.
        if (film != null) film.setFilmTint(colour);
    }

    /**
     * Put him on a gradient disc.
     *
     * <p>JoyRaptor, after seeing him tinted violet on the lobby's black: "turns out he looks
     * harder to read coloured on black." He is right, and the reason is that this art is
     * LINE work — its shape is carried by thin strokes and by the holes between them, and
     * a mid-violet stroke on black has nothing like the separation a white one does.
     *
     * <p>The disc fixes both halves at once: it gives the violet back as a field instead
     * of as line colour, and it gives the white strokes a bright ground to read against.
     * It also makes him a distinct OBJECT in the chrome rather than a drawing floating in
     * the background, which is right for the one element on the screen that is a character.
     */
    public void setOrb(int from, int to) {
        android.graphics.drawable.GradientDrawable d =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{from, to});
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        setBackground(d);
        onOrb = true;
        // White strokes on the orb: studio_tokens.xml s_on_room, the ink for dark room gradients.
        setTint(androidx.core.content.ContextCompat.getColor(getContext(), com.fadcam.R.color.s_on_room));
        if (getWidth() > 0) { fit(neutral, getWidth(), getHeight()); fit(smile, getWidth(), getHeight()); }
    }

    /** While something is being recorded he wears that alone (JoybotRecords): no idea's glow and no act under it. */
    @Override protected void dispatchDraw(@NonNull android.graphics.Canvas c) {
        if (!com.fadcam.ui.joybot.JoybotRecords.covers(this)) super.dispatchDraw(c);
    }

    // ── "he's got a good idea" ──────────────────────────────────────────────
    //
    // Owner, 2026-10-14: when Joybot has a suggestion you haven't seen, his orb BREATHES — the
    // studio green behind him, slow and calm, easy to ignore. No sound, no vibration, no badge.
    // A separate disc under the faces so it works with or without an orb, and so the owner's
    // sprite films can play over it later. Reduced motion: a still tint instead of a breath.

    private static final long IDEA_BREATH_MS = 4000L;
    /** Peak opacity of the breath. Low on purpose: noticed when you look, ignorable when you don't. */
    private static final float IDEA_PEAK = 0.55f;

    @Nullable private View ideaGlow;
    private float glowLevel;

    /**
     * BOT2-e: the glow breathes through its drawing's alpha, not the view's. A view's setAlpha tells accessibility
     * "content changed" every frame (the Note 9 lobby: 10 such events in 6 s from this view), and the lobby could
     * never be read; a drawable's alpha is only a redraw.
     */
    private void glow(float level) {
        glowLevel = level;
        if (ideaGlow == null || ideaGlow.getBackground() == null) return;
        ideaGlow.getBackground().setAlpha(Math.round(Math.max(0f, Math.min(1f, level)) * 255f));
        ideaGlow.invalidate();
    }
    @Nullable private ValueAnimator ideaBreath;
    private boolean hasIdea = false;

    /** Breathe the studio green behind him while there is an idea you haven't seen. */
    public void setHasIdea(boolean has) {
        if (has == hasIdea) return;
        hasIdea = has;
        if (has) {
            if (ideaGlow == null) {
                ideaGlow = new View(getContext());
                android.graphics.drawable.GradientDrawable d =
                        new android.graphics.drawable.GradientDrawable(
                                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                                new int[]{com.fadcam.ui.faditor.Studio.GO,
                                        com.fadcam.ui.faditor.Studio.GO_END});
                d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                ideaGlow.setBackground(d);
                ideaGlow.setLayoutParams(new LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
                glow(0f);
                addView(ideaGlow, 0);    // under both faces and any film
            }
            startIdeaBreath();
        } else {
            stopIdeaBreath();
            if (!seen) {
                glow(0f);
            } else if (ideaGlow != null) {
                ValueAnimator out = ValueAnimator.ofFloat(glowLevel, 0f);
                out.setDuration(400L);
                out.addUpdateListener(a -> glow((float) a.getAnimatedValue()));
                out.start();
            }
        }
    }

    public boolean hasIdea() { return hasIdea; }

    private void startIdeaBreath() {
        if (!seen || !hasIdea || ideaGlow == null || ideaBreath != null) return;
        if (Motion.reduced(getContext())) {
            glow(IDEA_PEAK * 0.8f);
            return;
        }
        ideaBreath = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
        ideaBreath.setDuration(IDEA_BREATH_MS);
        ideaBreath.setRepeatCount(ValueAnimator.INFINITE);
        ideaBreath.setInterpolator(null);
        ideaBreath.addUpdateListener(a -> {
            if (ideaGlow == null) return;
            // 0 → peak → 0 on a cosine: it fades in from nothing, so it never "switches on".
            float t = (float) a.getAnimatedValue();
            glow(IDEA_PEAK * 0.5f * (1f - (float) Math.cos(t)));
        });
        ideaBreath.start();
    }

    private void stopIdeaBreath() {
        if (ideaBreath != null) { ideaBreath.cancel(); ideaBreath = null; }
    }

    // ── moods ───────────────────────────────────────────────────────────────
    //
    // Owner, 2026-10-14: he will load a LABELLED sprite sheet of Joybot (talking, thinking,
    // excited…). So everything that wants Joybot to look a certain way asks for a MOOD, never for
    // frames. Today a mood is played with the two stills and motion; once a film is registered
    // under the same name, that mood plays the film instead. No call site changes on the day the
    // art arrives.

    public enum Mood {
        IDLE("idle"), LISTEN("listen"), THINK("think"), WORK("work"),
        TALK("talk"), EXCITED("excited"), SHOW("show"), OOPS("oops"),
        /** Looking it up in the handbook (owner, 11-15: while he checks the help). */
        READ("read"),
        /** He can't help, or says he can't do something (owner, 11-15). */
        NERVOUS("nervous");

        /** The animation name to look for in his sprite sheet. */
        public final String sheetName;
        Mood(String n) { sheetName = n; }
    }

    private Mood mood = Mood.IDLE;
    private final java.util.Map<Mood, JoybotFilm> moodFilms = new java.util.EnumMap<>(Mood.class);
    @Nullable private ValueAnimator moodAnim;
    /** The mood the two stills act out ({@link #startMoodMotion}); null while a film, or nothing, plays it. */
    @Nullable private Mood stillMood;

    /** Register the film a mood plays (from his sprite sheet). Null removes it. */
    public void setMoodFilm(@NonNull Mood m, @Nullable JoybotFilm f) {
        if (f == null) moodFilms.remove(m); else moodFilms.put(m, f);
        if (m == mood) setMood(mood);
    }

    @NonNull public Mood getMood() { return mood; }

    /**
     * Someone who chooses WHICH animation a mood plays, so one mood can have several and each can
     * have a way in and a way out. Without one, a mood plays its single registered film or the stills.
     */
    public interface Director {
        /** True when he is already doing the right thing for this mood: leave him be. */
        boolean keeps(@NonNull Mood m);
        /** A short film that puts away what he is doing now, or null to cut straight over. */
        @Nullable JoybotFilm leave();
        /** The film for this mood, or null to fall back to the stills. */
        @Nullable JoybotFilm enter(@NonNull Mood m);
        /** He has just come into view (the chat hides him until he leaves his seat in the header). */
        default void shown() {}
        /** True while a short flourish (a bow, a salute, a point) is playing. */
        default boolean flourishing() { return false; }
        /** True while the picture of the animation he is going into is still opening ({@link #enter} gave null for it). */
        default boolean opening() { return false; }
    }

    @Nullable private Director director;
    private int moodTurn = 0;
    private boolean arrived;

    /** He has just flown in and landed on his seat (the chat's arrival): that was his entrance. */
    public void markArrived() {
        arrived = true;
        setCalmThruster(true);
        JoybotShowOff.arrived(this);                        // a first that waited for him plays once he has landed
    }

    /**
     * Start what he is playing again from its way in, without the pop a new animation gets: he has just landed from a
     * flight he made hidden from this view (a pop-up's flight from his button), so his act begins as he lands instead
     * of part-way through, and the landing's own bounce was his entrance.
     */
    public void replayFilm() {
        if (film == null || film.f == null) return;
        film.play(film.f);
        film.popAt = 0L;
    }

    private boolean calmThruster;

    /** On his seat his thruster idles: a faint ring now and then (see FilmView). */
    public void setCalmThruster(boolean on) {
        calmThruster = on;
        if (film != null) film.calm = on;
    }

    private boolean roomy;
    private float seatDp = 3.5f;

    /**
     * He sits in the chat (owner, 11-15 evening): room to pace, slide over to show you things and hop round when he
     * celebrates, and he hovers {@code hoverDp} above his seat, where his rings land. Elsewhere (a 40 dp button) his
     * travels stay tiny.
     */
    public void setChatStage(float hoverDp) { setChatStage(hoverDp, true); }

    /** The same with {@code room} to travel or, beside the words being typed (the chat in a short window), without. */
    public void setChatStage(float hoverDp, boolean room) {
        roomy = room;
        seatDp = hoverDp;
        if (film != null) { film.motion.roomy = room; film.seatDp = hoverDp; }
    }

    /** True once {@link #markArrived} has been called: his director skips its own entrance flourish. */
    public boolean arrived() { return arrived; }

    public void setDirector(@Nullable Director d) {
        director = d;
        if (d != null) setMood(mood);
    }

    @Nullable public Director getDirector() { return director; }

    /** His director could not open a picture: the line art on its orb is all there is to show, so it shows. */
    public void pictureFailed() {
        if (film != null) setFilm(null);
        else showFaces(true);
    }

    /** The line art and the orb under it, shown or hidden (they stand in only when no animation can play). */
    private void showFaces(boolean show) {
        neutral.setVisibility(show ? VISIBLE : INVISIBLE);
        smile.setVisibility(show ? VISIBLE : INVISIBLE);
        android.graphics.drawable.Drawable seat = getBackground();
        if (seat != null) seat.setAlpha(show ? 255 : 0);
    }

    @Nullable private String pendingMoment;
    private boolean forceMood;

    /**
     * Play a moment (greet, thanks, done, present, point-left...) once, then carry on with the current mood. Asked of
     * the director; see {@link JoybotDirector#moment}.
     */
    public void playMoment(@NonNull String moment) {
        if (director == null) return;
        pendingMoment = moment;
        if (director.flourishing()) return;                 // after the one playing now
        refreshMood();
    }

    public boolean hasMoment() { return pendingMoment != null; }

    /** Enter the current mood again even if the director would keep what is playing (a moment is waiting). */
    public void refreshMood() {
        forceMood = true;
        setMood(mood);
    }

    /** The moment asked for, once (the director takes it). */
    @Nullable
    public String takeMoment() {
        String m = pendingMoment;
        pendingMoment = null;
        return m;
    }

    public void setMood(@NonNull Mood m) {
        boolean force = forceMood;
        forceMood = false;
        if (!force && director != null && film != null && director.keeps(m)) { mood = m; return; }
        mood = m;
        if (moodAnim != null) { moodAnim.cancel(); moodAnim = null; }
        stillMood = null;
        if (director != null) {
            final int turn = ++moodTurn;
            JoybotFilm out = film != null ? director.leave() : null;
            final JoybotFilm next = director.enter(m);
            if (next != null) {
                if (out != null) {
                    setFilm(out);
                    if (film != null) film.onFinished = () -> { if (turn == moodTurn) setFilm(next); };
                } else {
                    setFilm(next);
                }
                return;
            }
            if (director.opening()) {
                // Its picture is still opening (six of his forty animations are kept open at a time). He carries on as
                // he is until it is; the line-art icon on its orb never stands in for him (owner, 11-15 evening: "a
                // purple looking circle that flashes behind him in between transitions of actions"). Before his first
                // animation there is nothing to carry on with, so nothing shows until it opens.
                if (film == null) showFaces(false);
                return;
            }
        }
        JoybotFilm f = moodFilms.get(m);
        if (f != null) { setFilm(f); return; }
        if (film != null) setFilm(null);
        boolean still = Motion.reduced(getContext());
        switch (m) {
            case LISTEN:
            case EXCITED:
                react();
                removeCallbacks(settle);            // hold the smile while the mood lasts
                if (m == Mood.EXCITED && !still) hop(2);
                break;
            case SHOW:
                react();
                removeCallbacks(settle);
                if (!still) hop(1);
                break;
            case TALK:
            case THINK:
            case READ:
            case WORK:
            case OOPS:
            case NERVOUS:
                stopSmiling();
                stillMood = m;
                startMoodMotion();
                break;
            case IDLE:
            default:
                stopSmiling();
                break;
        }
        if (m != Mood.THINK && m != Mood.READ && m != Mood.WORK) { neutral.setRotation(0f); smile.setRotation(0f); }
        if (m != Mood.OOPS && m != Mood.NERVOUS) { neutral.setTranslationX(0f); smile.setTranslationX(0f); }
        if (m != Mood.TALK && !smiling) { neutral.setAlpha(1f); smile.setAlpha(0f); }
    }

    /** The two stills act out {@link #stillMood}. A mood set while he cannot be seen starts when he can. */
    private void startMoodMotion() {
        final Mood m = stillMood;
        if (!seen || m == null || moodAnim != null || Motion.reduced(getContext())) return;
        switch (m) {
            case TALK:
                // Two stills can still TALK: neutral and smile alternate like a mouth.
                moodAnim = ValueAnimator.ofInt(0, 1);
                moodAnim.setDuration(190L);
                moodAnim.setRepeatCount(ValueAnimator.INFINITE);
                moodAnim.setRepeatMode(ValueAnimator.REVERSE);
                moodAnim.addUpdateListener(a -> {
                    boolean open = (int) a.getAnimatedValue() == 1;
                    neutral.setAlpha(open ? 0f : 1f);
                    smile.setAlpha(open ? 1f : 0f);
                });
                break;
            case OOPS:
            case NERVOUS:
                moodAnim = ValueAnimator.ofFloat(0f, 1f);
                moodAnim.setDuration(420L);
                moodAnim.addUpdateListener(a -> {
                    float t = a.getAnimatedFraction();
                    float x = (float) Math.sin(t * Math.PI * 6) * (1f - t) * getWidth() * 0.05f;
                    neutral.setTranslationX(x);
                    smile.setTranslationX(x);
                });
                break;
            default:
                // A slow tilt while he thinks, a quicker one while he works.
                moodAnim = ValueAnimator.ofFloat(-1f, 1f);
                moodAnim.setDuration(m == Mood.WORK ? 700L : 1400L);
                moodAnim.setRepeatCount(ValueAnimator.INFINITE);
                moodAnim.setRepeatMode(ValueAnimator.REVERSE);
                moodAnim.setInterpolator(Motion.EASE_IN_OUT);
                moodAnim.addUpdateListener(a -> {
                    float r = (float) a.getAnimatedValue() * (m == Mood.WORK ? 3f : 6f);
                    neutral.setRotation(r);
                    smile.setRotation(r);
                });
                break;
        }
        moodAnim.start();
    }

    /** Out of sight. A shake that has played to its end is kept, so it does not play again when he is next seen. */
    private void stopMoodMotion() {
        if (moodAnim == null || !moodAnim.isStarted()) return;
        moodAnim.cancel();
        moodAnim = null;
        neutral.setTranslationX(0f);
        smile.setTranslationX(0f);
    }

    /** A little jump of delight, {@code n} times. Rides the dip offset so hover keeps working. */
    private void hop(int n) {
        if (!seen) { animateDip(0f); return; }
        if (dipAnim != null) dipAnim.cancel();
        float h = -getHeight() * 0.12f;
        float[] keys = new float[n * 2 + 1];
        for (int i = 0; i < n; i++) { keys[i * 2] = 0f; keys[i * 2 + 1] = h; }
        keys[n * 2] = 0f;
        dipAnim = ValueAnimator.ofFloat(keys);
        dipAnim.setDuration(320L * n);
        dipAnim.setInterpolator(Motion.EASE_IN_OUT);
        dipAnim.addUpdateListener(a -> {
            dipOffset = (float) a.getAnimatedValue();
            applyOffsets();
        });
        dipAnim.start();
    }

    // ── places ──────────────────────────────────────────────────────────────

    /**
     * Fly so his centre lands on {@code x, y} (in his parent's coordinates), then run {@code then}.
     * An arc, not a straight slide: he is a character going somewhere, not a panel moving.
     */
    public void flyTo(float x, float y, @Nullable Runnable then) {
        final float sx = getTranslationX(), sy = getTranslationY();
        final float tx = sx + (x - (getLeft() + sx + getWidth() / 2f));
        final float ty = sy + (y - (getTop() + sy + getHeight() / 2f));
        final float lift = -Math.min(getHeight() * 1.2f, Math.abs(tx - sx) * 0.25f + getHeight() * 0.3f);
        // He leans into the flight and stretches along it, then rights himself as he lands.
        final float lean = Math.max(-14f, Math.min(14f, (tx - sx) / Math.max(1f, getWidth()) * 5f));
        final int turn = ++flight;
        final long start = android.os.SystemClock.uptimeMillis();
        // On the clock, not a system animator: he flies even with "remove animations" on (owner, 11-14).
        Runnable step = new Runnable() {
            @Override public void run() {
                if (turn != flight) return;
                float k = Math.min(1f, (android.os.SystemClock.uptimeMillis() - start) / 560f);
                float t = Motion.EASE_IN_OUT.getInterpolation(k);
                float arc = (float) Math.sin(Math.PI * t);
                setTranslationX(sx + (tx - sx) * t);
                setTranslationY(sy + (ty - sy) * t + lift * arc);
                setRotation(lean * arc);
                setScaleX(1f - 0.06f * arc);
                setScaleY(1f + 0.08f * arc);
                if (k < 1f) { postOnAnimation(this); return; }
                setRotation(0f);
                setScaleX(1f);
                setScaleY(1f);
                if (then != null) then.run();
            }
        };
        postOnAnimation(step);
    }

    /** Counts flights, so a new one replaces one still under way. */
    private int flight = 0;

    // ── tricks and touch (owner, 11-15 midday) ──────────────────────────────
    // "He can do a flip"; "asleep, tap: he wakes with a scramble or an 'oopsies'"; "a directional poke nudges him (he's
    // a little guy)"; "a flick flings him round the screen: he bounces off the edges, comes back and settles". All on
    // the clock like his flights, so they play with "remove animations" on.

    /** Tricks played on top of whatever he is doing ({@link #trick}). */
    public static final int TRICK_FLIP = 1, TRICK_HOP = 2, TRICK_ROLL = 3, TRICK_SHAKE = 4, TRICK_BEG = 5;
    /** A small spring where he sits (options arriving), and brushing the dust off (after a glide). */
    public static final int TRICK_PERK = 6, TRICK_DUST = 7;

    /** A backflip on top of whatever he is doing. */
    public void backflip() { trick(TRICK_FLIP); }

    /** Play a trick ({@link #TRICK_FLIP} ...) on top of whatever he is doing; how long it lasts, ms. */
    public long trick(int kind) {
        if (film == null) return 0L;
        film.trick = kind;
        film.trickAt = android.os.SystemClock.uptimeMillis();
        film.trickSparked = false;
        film.lastHopLand = -1L;
        film.zapAt = -1L;
        film.invalidate();
        return FilmView.trickMs(kind);
    }

    /** A word that pops above his head and floats away ("oopsies!", "wheee!"). */
    public void say(@NonNull String word) {
        if (film == null) return;
        film.word = word;
        film.wordAt = android.os.SystemClock.uptimeMillis();
        film.invalidate();
    }

    /** Pushed by a poke: a little way along it ({@code dx, dy} px, any length), leaning, then he springs back. */
    public void nudge(float dx, float dy) {
        float len = (float) Math.hypot(dx, dy);
        if (len < 1f || stunting()) return;                 // mid show-off: he would spring back to a point in the air
        final float dp = getResources().getDisplayMetrics().density;
        final float push = Math.max(10f * dp, Math.min(26f * dp, len * .5f));
        final float ux = dx / len, uy = dy / len;
        final float sx = getTranslationX(), sy = getTranslationY();
        final int turn = ++flight;
        final long start = android.os.SystemClock.uptimeMillis();
        if (film != null) film.pop();
        postOnAnimation(new Runnable() {
            @Override public void run() {
                if (turn != flight) return;
                float t = android.os.SystemClock.uptimeMillis() - start;
                float k;
                if (t < 110f) {
                    float u = t / 110f;
                    k = 1f - (1f - u) * (1f - u) * (1f - u);
                } else {
                    float b = Math.min(1f, (t - 110f) / 520f);
                    k = (float) (Math.exp(-4.2 * b) * Math.cos(b * Math.PI * 2.6));   // springs back, a wobble past
                }
                if (t >= 630f) {
                    setTranslationX(sx);
                    setTranslationY(sy);
                    setRotation(0f);
                    return;
                }
                setTranslationX(sx + ux * push * k);
                setTranslationY(sy + uy * push * k);
                setRotation(ux * 12f * k);
                postOnAnimation(this);
            }
        });
    }

    /** Rings firing (picked up, hovering, flying back by air); off again with false. */
    public void setRingsLit(boolean on) {
        if (film != null) { film.ringsLit = on; film.invalidate(); }
    }

    /** Stops anything moving him (a toss, a nudge, a walk) and returns the number that marks the new mover. */
    int takeFlight() { return ++flight; }

    /** True while {@code turn} (from {@link #takeFlight}) is still the thing moving him. */
    boolean flightIs(int turn) { return turn == flight; }

    @Nullable private JoybotShoutLayer shoutLayer;

    /** The letters and words he leaves behind, drawn over his parent. Null when he has no parent to draw over. */
    @Nullable
    JoybotShoutLayer shouts() {
        if (!(getParent() instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup p = (android.view.ViewGroup) getParent();
        if (shoutLayer == null || shoutLayer.parent() != p) shoutLayer = new JoybotShoutLayer(p, getResources().getDisplayMetrics().density);
        return shoutLayer;
    }

    /** His centre in his parent's coordinates. */
    float centreX() { return getLeft() + getTranslationX() + getWidth() / 2f; }
    float centreY() { return getTop() + getTranslationY() + getHeight() / 2f; }

    /** True while he is being flung about (a flick), until he is back on his seat. */
    public boolean tossed() { return toss != null && toss.turn == flight; }

    @Nullable private Toss toss;

    /**
     * Flung by a flick ({@code vx, vy} px/s): he flies off, bounces off the edges of what he is in (the chat), slows, then
     * comes home and rights himself; {@code settled} runs once he is back on his seat. {@code spinArt} and
     * {@code oopsArt} ({@link JoybotActs#cellsFilm}) are his drawn turn and his alarmed poses: with them he tumbles in his
     * own drawings ({@link JoybotTumble}); without them (not open yet) he rolls as he is.
     */
    public void fling(float vx, float vy, @Nullable JoybotFilm spinArt, @Nullable JoybotFilm oopsArt, @Nullable Runnable settled) {
        if (!(getParent() instanceof View)) return;
        float dp = getResources().getDisplayMetrics().density;
        float sp = (float) Math.hypot(vx, vy), cap = 4200f * dp;
        if (sp > cap) { vx *= cap / sp; vy *= cap / sp; }
        toss = new Toss(++flight, (View) getParent(), vx, vy, spinArt, oopsArt, settled);
        nextFrame(toss);
    }

    /** As {@link #fling(float, float, JoybotFilm, JoybotFilm, Runnable)} without his tumble drawings. */
    public void fling(float vx, float vy, @Nullable Runnable settled) { fling(vx, vy, null, null, settled); }

    /** His tumble's drawing in place of the film (null: the film again). */
    private void puppet(@Nullable JoybotFilm p, float stretch, float stretchDeg) {
        if (film == null) return;
        film.puppet = p;
        film.stretch = stretch;
        film.stretchDeg = stretchDeg;
        film.invalidate();
    }

    private final class Toss implements Runnable {
        final int turn;
        final View parent;
        @Nullable final Runnable settled;
        @Nullable final JoybotFilm spinArt, oopsArt;
        float x, y, vx, vy, rot, spin;
        final long start;
        long last, hitAt = -1L, homeAt = -1L;
        boolean hitSide;
        float hx, hy, hr;
        final JoybotTumble tumble;
        final JoybotTumble.Pose pose = new JoybotTumble.Pose();
        @Nullable JoybotShouts.Trail trail;
        float lastCx, lastCy;

        Toss(int turn, @NonNull View parent, float vx, float vy, @Nullable JoybotFilm spinArt, @Nullable JoybotFilm oopsArt,
             @Nullable Runnable settled) {
            this.turn = turn;
            this.parent = parent;
            this.settled = settled;
            this.spinArt = spinArt;
            this.oopsArt = spinArt != null ? oopsArt : null;
            this.vx = vx;
            this.vy = vy;
            x = getTranslationX();
            y = getTranslationY();
            rot = getRotation();
            float dp = getResources().getDisplayMetrics().density;
            // The roll, the one turn his card may make (a clock hand, owner 12-04): gentler than before, because his
            // drawings now carry the turn round his middle.
            spin = Math.max(-380f, Math.min(380f, vx / dp * .22f));
            start = last = android.os.SystemClock.uptimeMillis();
            tumble = new JoybotTumble(new java.util.Random(), vx);
            // His shout stays where it was shouted (owner, 12-03): a short one whole at the launch point, a long one
            // letter by letter along his path.
            lastCx = centreX();
            lastCy = centreY();
            JoybotShoutLayer layer = shouts();
            if (layer != null) {
                String shout = JoybotShouts.pick(dice, lastShout);
                lastShout = shout;
                if (JoybotShouts.isWhole(shout)) layer.add(JoybotShouts.whole(shout, lastCx, lastCy - getHeight() * .3f, start));
                else trail = new JoybotShouts.Trail(shout, dp);
            }
        }

        /** Show the tumble's drawing for this frame. */
        private void draw(float dp) {
            if (spinArt == null) return;
            JoybotFilm art = pose.sheet == JoybotTumble.Sheet.OOPS && oopsArt != null ? oopsArt : spinArt;
            art.scrubTo(pose.cell, pose.mirror);
            puppet(art, pose.stretch, pose.stretchDeg - rot);
        }

        @Override
        public void run() {
            if (turn != flight) { if (film != null && film.puppet != null) puppet(null, 0f, 0f); return; }
            long now = android.os.SystemClock.uptimeMillis();
            float dt = Math.min(.034f, (now - last) / 1000f);
            long dtMs = Math.max(1L, (long) (dt * 1000f));
            last = now;
            float dp = getResources().getDisplayMetrics().density;
            if (homeAt < 0L) {
                vy += 340f * dp * dt;                                   // a little weight, so he arcs
                float drag = (float) Math.exp(-1.2 * dt);
                vx *= drag;
                vy *= drag;
                x += vx * dt;
                y += vy * dt;
                float minX = -getLeft(), maxX = parent.getWidth() - getLeft() - getWidth();
                float minY = -getTop(), maxY = parent.getHeight() - getTop() - getHeight();
                if (x < minX) { x = minX; hit(now, true, -1, dp, Math.abs(vx)); vx = Math.abs(vx) * .72f; }
                else if (x > maxX) { x = maxX; hit(now, true, 1, dp, Math.abs(vx)); vx = -Math.abs(vx) * .72f; }
                if (y < minY) { y = minY; hit(now, false, -1, dp, Math.abs(vy)); vy = Math.abs(vy) * .72f; }
                else if (y > maxY) { y = maxY; hit(now, false, 1, dp, Math.abs(vy)); vy = -Math.abs(vy) * .62f; vx *= .9f; }
                spin *= (float) Math.exp(-1.0 * dt);
                rot += spin * dt;
                float speed = (float) Math.hypot(vx, vy) / dp;
                tumble.advance(dtMs, vx / dp, vy / dp, pose);
                if (trail != null) {
                    JoybotShoutLayer layer = shouts();
                    float cx = centreX(), cy = centreY();
                    if (layer != null) for (JoybotShouts.Drop d : trail.advance(cx, cy, (float) Math.hypot(cx - lastCx, cy - lastCy), speed * dp, now)) layer.add(d);
                    lastCx = cx;
                    lastCy = cy;
                }
                if ((now - start > 700L && speed < 150f) || now - start > 3200L) {
                    homeAt = now;
                    hx = x;
                    hy = y;
                    hr = rot - Math.round(rot / 360f) * 360f;            // the short way upright
                }
                setTranslationX(x);
                setTranslationY(y);
                setRotation(rot);
                draw(dp);
                float a = hitAt < 0L ? 0f : .2f * Math.max(0f, 1f - (now - hitAt) / 220f);
                setScaleX(pose.depth * (hitSide ? 1f - a : 1f + a * .7f));
                setScaleY(pose.depth * (hitSide ? 1f + a * .7f : 1f - a));
                nextFrame(this);
                return;
            }
            // home: an arc back to his seat, righting himself on the way and finishing the turn to face you
            float k = Math.min(1f, (now - homeAt) / 560f);
            float e = Motion.EASE_IN_OUT.getInterpolation(k);
            float arc = (float) Math.sin(Math.PI * e);
            float lift = -Math.min(getHeight(), Math.abs(hx) * .2f + getHeight() * .3f);
            setTranslationX(hx * (1f - e));
            setTranslationY(hy * (1f - e) + lift * arc);
            setRotation(hr * (1f - e));
            rot = hr * (1f - e);
            tumble.advance(dtMs, 0f, 0f, pose);
            if (!tumble.settled()) draw(dp);
            else if (film != null && film.puppet != null) { puppet(null, 0f, 0f); film.pop(); }
            float d = 1f + (pose.depth - 1f) * (1f - e);
            setScaleX(d);
            setScaleY(d);
            if (k < 1f) { nextFrame(this); return; }
            if (film != null && film.puppet != null) puppet(null, 0f, 0f);
            setScaleX(1f);
            setScaleY(1f);
            setTranslationX(0f);
            setTranslationY(0f);
            setRotation(0f);
            toss = null;
            if (film != null) film.pop();
            if (settled != null) settled.run();
        }

        /** A bounce off an edge: a squash against it, his eyes screwed shut, and his sparks off that side. */
        private void hit(long now, boolean side, int dir, float dp, float impact) {
            if (now - hitAt < 60L || impact < 220f * dp) return;           // resting against an edge is not a bounce
            hitAt = now;
            hitSide = side;
            spin = -spin * .8f + (side ? 0f : vx / dp * .1f);
            tumble.hit();
            if (film == null) return;
            // The sparks knock off where he meets the wall (owner, 11-15; 12-04: "keep the really subtle detail of
            // the sparks"). They are drawn in his own frame, which is rolled: turn the wall's side into it.
            double r = Math.toRadians(-rot);
            float wx = side ? dir : 0f, wy = side ? 0f : dir;
            float lx = (float) (wx * Math.cos(r) - wy * Math.sin(r)), ly = (float) (wx * Math.sin(r) + wy * Math.cos(r));
            film.spark(getWidth() / 2f + lx * getWidth() * .42f, getHeight() / 2f + ly * getHeight() * .42f, 6, dp);
            // "ah", "ow", "oof", "uh" or "ngk" ON the wall at the point of impact, pops out and fades (owner, 12-03)
            JoybotShoutLayer layer = shouts();
            if (layer != null) {
                lastWall = JoybotShouts.wallWord(dice, lastWall);
                float[] at = JoybotShouts.wallPoint(side, dir, centreX(), centreY(), parent.getWidth(), parent.getHeight());
                layer.add(JoybotShouts.wall(lastWall, at[0], at[1], now));
            }
        }
    }

    private final java.util.Random dice = new java.util.Random();
    @Nullable private String lastShout, lastWall;

    /** Back to where his layout put him. */
    public void flyHome(@Nullable Runnable then) {
        flyTo(getLeft() + getWidth() / 2f, getTop() + getHeight() / 2f, then);
    }

    /**
     * Hop over and land on top of {@code target} (options that just came in, owner 12-03/12-04): an arc there on his
     * rings, a soft landing with his base on its top edge; {@code landed} runs once he is down. False (and nothing
     * happens) when it is not on screen inside what he moves in.
     */
    public boolean hopOnto(@NonNull View target, @Nullable Runnable landed) {
        if (!(getParent() instanceof View) || !target.isShown() || target.getWidth() == 0) return false;
        View p = (View) getParent();
        int[] a = new int[2], b = new int[2];
        p.getLocationInWindow(a);
        target.getLocationInWindow(b);
        float tx = b[0] - a[0] + target.getWidth() * (.3f + .4f * dice.nextFloat());
        float ty = b[1] - a[1] - getHeight() * .42f;                       // his thruster just on its top edge
        float half = getWidth() / 2f;
        tx = Math.max(half, Math.min(p.getWidth() - half, tx));
        if (ty < getHeight() / 2f || ty > p.getHeight() - getHeight() / 2f) return false;
        setRingsLit(true);
        flyTo(tx, ty, () -> {
            if (film != null) film.pop();                                 // a soft squash as he lands
            if (landed != null) landed.run();
        });
        return true;
    }

    /** Back to his seat after {@link #hopOnto}, rings firing, settling with a little squash. */
    public void hopHome() {
        flyHome(() -> {
            setRingsLit(false);
            if (film != null) film.pop();
        });
    }

    /**
     * A show-off move ({@link JoybotStunts}, BOT5-d): a crouch, up and toward you, the move, and a plop back onto his
     * seat with sparks, exactly where he started. Out toward the roomier side, kept inside what he is in. {@code spinArt}
     * and {@code saluteArt} ({@link JoybotActs#cellsFilm}) are the drawings the barrel roll, spin and salute show. Any
     * other mover (a poke, a flick) takes over from it. Returns how long it lasts, ms; 0 when he can't.
     */
    public long stunt(@NonNull JoybotStunts.Move move, @Nullable JoybotFilm spinArt, @Nullable JoybotFilm saluteArt,
                      @Nullable Runnable done) {
        if (!(getParent() instanceof View) || film == null || getWidth() == 0 || stunting() || tossed()) return 0L;
        View p = (View) getParent();
        final float dp = getResources().getDisplayMetrics().density;
        float cx = centreX(), cy = centreY();
        float dir = cx < p.getWidth() / 2f ? 1f : -1f;
        float roomUp = cy - getHeight() * JoybotStunts.PEAK / 2f;
        float roomSide = (dir > 0f ? p.getWidth() - cx : cx) - getWidth() * JoybotStunts.PEAK / 2f;
        final JoybotStunts plan = new JoybotStunts(move, dir, roomUp, roomSide, dp);
        final JoybotStunts.Pose pose = new JoybotStunts.Pose();
        final float bx = getTranslationX(), by = getTranslationY();
        film.trick = 0;                                     // a tap's backflip gives way to the move
        final int turn = ++flight;
        stuntTurn = turn;
        final long start = android.os.SystemClock.uptimeMillis();
        setRingsLit(true);
        // On the clock, not a system animator: he always animates (owner, 11-14).
        nextFrame(new Runnable() {
            boolean sparked;
            @Override public void run() {
                if (film == null) return;
                if (turn != flight) {                       // another mover took him (a flick, a lift): let go
                    if (film.puppet == spinArt || film.puppet == saluteArt) puppet(null, 0f, 0f);
                    setRingsLit(false);
                    return;
                }
                plan.at(android.os.SystemClock.uptimeMillis() - start, pose);
                if (pose.phase == JoybotStunts.DONE) {
                    stuntTurn = 0;
                    setTranslationX(bx);
                    setTranslationY(by);
                    setRotation(0f);
                    setScaleX(1f);
                    setScaleY(1f);
                    puppet(null, 0f, 0f);
                    setRingsLit(false);
                    if (done != null) done.run();
                    return;
                }
                setTranslationX(bx + pose.dx);
                setTranslationY(by + pose.dy);
                setRotation(pose.rot);
                setScaleX(pose.scale * pose.sx);
                setScaleY(pose.scale * pose.sy);
                JoybotFilm art = pose.sheet == JoybotStunts.Sheet.SPIN ? spinArt
                        : pose.sheet == JoybotStunts.Sheet.SALUTE ? saluteArt : null;
                if (art != null) {
                    art.scrubTo(pose.cell, false);
                    puppet(art, 0f, 0f);
                } else if (film.puppet != null) {
                    puppet(null, 0f, 0f);
                }
                if (pose.land >= 0f && !sparked) {          // down on his seat (the plop's squash is the pose's): sparks
                    sparked = true;
                    film.spark(getWidth() / 2f, getHeight() * .85f, 8, dp);
                }
                nextFrame(this);
            }
        });
        return JoybotStunts.TOTAL_MS;
    }

    /** The mover number of the show-off move under way, 0 for none. */
    private int stuntTurn;

    /** True while a show-off move ({@link #stunt}) is moving him. */
    public boolean stunting() { return stuntTurn != 0 && stuntTurn == flight; }

    /** A key was typed: while he takes notes, his pencil moves on a stroke (owner, 12-04). */
    public void keystroke() {
        if (film != null && film.f != null && film.f.keyed()) film.f.key(android.os.SystemClock.uptimeMillis());
    }

    /** A small nod of "done" (a change landed): a squash that springs back and a glint or two. Subtle on purpose. */
    public void nod() {
        if (film == null || film.f == null || !film.f.isActor()) return;
        film.pop();
        float dp = getResources().getDisplayMetrics().density;
        film.spark(getWidth() / 2f, getHeight() * .3f, 2, dp);
    }

    // ── expressions ─────────────────────────────────────────────────────────

    /**
     * Smile, then settle on his own.
     *
     * <p>Re-arming rather than restarting: a second call while he is already smiling just
     * pushes the settle back, so a burst of scroll events reads as one sustained reaction
     * instead of a stutter of half-finished cross-fades.
     */
    public void react() {
        removeCallbacks(settle);
        postDelayed(settle, SMILE_HOLD_MS);
        if (smiling) return;
        smiling = true;
        if (Motion.reduced(getContext())) {
            neutral.setAlpha(0f);
            smile.setAlpha(1f);
            return;
        }
        if (!seen) { faceNow(0f, 1f, getHeight() * DIP_FRACTION); return; }
        neutral.animate().alpha(0f).setDuration(FACE_SWAP_MS)
                .setInterpolator(Motion.EASE_OUT).start();
        smile.animate().alpha(1f).setDuration(FACE_SWAP_MS)
                .setInterpolator(Motion.EASE_OUT).start();
        animateDip(getHeight() * DIP_FRACTION);
    }

    private void stopSmiling() {
        if (!smiling) return;
        smiling = false;
        if (Motion.reduced(getContext())) {
            neutral.setAlpha(1f);
            smile.setAlpha(0f);
            return;
        }
        if (!seen) { faceNow(1f, 0f, 0f); return; }
        neutral.animate().alpha(1f).setDuration(FACE_SWAP_MS * 2)
                .setInterpolator(Motion.EASE_OUT).start();
        smile.animate().alpha(0f).setDuration(FACE_SWAP_MS * 2)
                .setInterpolator(Motion.EASE_OUT).start();
        animateDip(0f);
    }

    /** Nobody sees him change his face: it is changed at once, without the cross-fade. */
    private void faceNow(float neutralAlpha, float smileAlpha, float dip) {
        neutral.animate().cancel();
        smile.animate().cancel();
        neutral.setAlpha(neutralAlpha);
        smile.setAlpha(smileAlpha);
        animateDip(dip);
    }

    @Nullable private ValueAnimator dipAnim;

    private void animateDip(float target) {
        if (dipAnim != null) dipAnim.cancel();
        if (!seen) { dipOffset = target; applyOffsets(); return; }
        // The dip and the hover both want to own translationY, so neither sets it directly;
        // each writes its own offset and applyOffsets() sums them. Letting two animators
        // drive one property is how a float like this ends up fighting itself and snapping.
        dipAnim = ValueAnimator.ofFloat(dipOffset, target);
        dipAnim.setDuration(target > 0f ? 260L : 420L);
        dipAnim.setInterpolator(target > 0f ? Motion.EASE_OUT : Motion.EASE_IN_OUT);
        dipAnim.addUpdateListener(a -> {
            dipOffset = (float) a.getAnimatedValue();
            applyOffsets();
        });
        dipAnim.start();
    }

    private void applyOffsets() {
        neutral.setTranslationY(hoverOffset + dipOffset);
        smile.setTranslationY(hoverOffset + dipOffset);
    }

    /**
     * BOT2-e: his float, faces, glow and film move on every frame, and each move of a child view tells accessibility
     * "content changed". That stream never stops, so `uiautomator dump` (and any tool waiting for a quiet screen) could
     * never read a room he is in. Nothing inside him is read aloud (the button's label is on this view itself, which still
     * reports its own changes), so changes from his parts stop here. He keeps animating: only the reports are dropped.
     */
    @Override
    public boolean onRequestSendAccessibilityEvent(View child, android.view.accessibility.AccessibilityEvent event) {
        return false;   // his parts never speak for themselves (see below); his own label is on this view
    }

    @Override
    public void notifySubtreeAccessibilityStateChanged(View child, View source, int changeType) {
        // swallowed on purpose (see above)
    }

    // ── seen or not ─────────────────────────────────────────────────────────

    /** He can be seen. Nothing of his runs while he can't; what he is asked for then starts when he can. */
    private boolean seen;
    /** What moves him about (a toss, a walk, a show-off), waiting mid-way until he can be seen again. */
    private final java.util.ArrayList<Runnable> held = new java.util.ArrayList<>();

    /** {@code r} on the next frame, or, while he cannot be seen, on the first one after he can. */
    void nextFrame(@NonNull Runnable r) {
        if (seen) postOnAnimation(r); else held.add(r);
    }

    private void rest() {
        seen = false;
        stopHover();
        stopIdeaBreath();
        stopMoodMotion();
        if (dipAnim != null && dipAnim.isStarted()) dipAnim.end();                 // a dip or a hop: where it was going
    }

    // ── idle ────────────────────────────────────────────────────────────────

    private void startHover() {
        if (!seen || hover != null || Motion.reduced(getContext())) return;
        hover = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
        hover.setDuration(HOVER_PERIOD_MS);
        hover.setRepeatCount(ValueAnimator.INFINITE);
        hover.setInterpolator(null);   // a sine is already eased; an interpolator on top
                                       // of it would make the float lurch at the ends
        hover.addUpdateListener(a -> {
            // Drawn only when he has moved a quarter of a pixel (JoybotHover): the same float, without redrawing the
            // whole lobby every frame for a move no screen can show.
            float shown = JoybotHover.drawn(JoybotHover.raw((float) a.getAnimatedValue(), getHeight()));
            if (shown == hoverOffset) return;
            hoverOffset = shown;
            applyOffsets();
        });
        hover.start();
    }

    private void stopHover() {
        if (hover == null) return;
        hover.cancel();
        hover = null;
        hoverOffset = 0f;
        applyOffsets();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(settle);
        rest();
        JoybotShowOff.left(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        // The one place that starts and stops him (BOT-bgcpu). Android calls it when he comes into a window that shows, and
        // when anything takes him out of sight: a parent hidden, the screen off, the app in the background. All of those
        // leave the view attached, and without this he would keep animating into a surface nobody sees.
        if (!visible) { rest(); return; }
        seen = true;
        startHover();
        startIdeaBreath();
        startMoodMotion();
        for (Runnable r : held) postOnAnimation(r);
        held.clear();
        if (director != null) director.shown();
    }

    private long lastReactMs = 0L;

    /**
     * Wire him to a scroll container so he reacts while it moves.
     *
     * <p>Uses {@link View#setOnScrollChangeListener}, which is scoped to the ONE view it is
     * set on. The obvious alternative — {@code getViewTreeObserver().addOnScrollChangedListener}
     * — is scoped to the whole WINDOW, so he would twitch at every scroll anywhere on the
     * screen, and it is registered against an observer that outlives this view, which leaks
     * it until the window goes away.
     *
     * <p>Throttled because a scroll fires this on every frame. Without the gate a flick
     * would post and cancel the settle runnable sixty times a second to no visible effect.
     */
    public void watch(View scrollable) {
        if (scrollable == null) return;
        scrollable.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastReactMs < 300L) return;
            lastReactMs = now;
            react();
        });
    }
}
