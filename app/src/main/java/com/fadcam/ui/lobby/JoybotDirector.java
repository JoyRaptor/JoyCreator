package com.fadcam.ui.lobby;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Random;

/**
 * Chooses what Joybot does for a mood, so he is not the same every time.
 *
 * <p>Owner, 2026-11-13: "a richly animated character that's doing lots of stuff in just about any
 * situation. It'll feel like it's alive." A mood has several animations; he picks one he did not
 * just do, plays its way in, loops it, and plays its way out before the next. A job described in
 * words ({@link #hint}) picks the animation that fits it (deleting, trimming, colour...). Left
 * idle he starts to read, and later falls asleep.</p>
 *
 * <p>He ALWAYS animates, whatever the phone's "remove animations" setting says (owner, 11-14: "he's
 * a character that guides you. He needs to be animated"). His frames run on the clock, not on
 * system animators, so that setting cannot stop them.</p>
 *
 * <p>One director per {@link JoybotView}. Everything here runs on the main thread.</p>
 */
public final class JoybotDirector implements JoybotView.Director {

    private final JoybotView bot;
    private final JoybotActs acts;
    private final Random dice = new Random();
    /** Log tag for his life at rest (an act, his book, sleep, a flick): a line every 20 s at most, for checks. */
    static final String LIFE = "JoybotLife";

    @Nullable private JoybotActs.Act now;
    @Nullable private JoybotView.Mood nowMood;
    @Nullable private String lastName;
    /** What the next WORK should be, from the job's own words; used once. */
    @Nullable private JoybotActs.Act hinted;
    /** Which idle drift comes next (0 = reading, 1 = sleeping, …); -1 while not idle. */
    private int idleStep = -1;
    @Nullable private JoybotActs.Act drift;

    private final Runnable idleTick = this::driftOn;

    public JoybotDirector(@NonNull JoybotView bot, @NonNull JoybotActs acts) {
        this.bot = bot;
        this.acts = acts;
    }

    /** Tell this Joybot what the coming job is, in the words shown to the person. No director: no-op. */
    public static void hint(@NonNull JoybotView bot, @Nullable String task) {
        JoybotView.Director d = bot.getDirector();
        if (d instanceof JoybotDirector) ((JoybotDirector) d).hinted = ((JoybotDirector) d).acts.forTask(task);
    }

    /** The flourish he does when he first arrives with no flight in, if no greeting is packed. */
    private static final String FLOURISH = "spin";
    private boolean greeted = false;
    /** While a flourish plays: what he settles into after it, and for which mood. */
    @Nullable private JoybotActs.Act chainTo;
    @Nullable private JoybotView.Mood chainMood;
    /** This play of {@link #now} faces the other way (owner, 11-15: mirror them "so he's facing different directions"). */
    private boolean nowMirror;
    /** The flourish about to play is mirrored (kept across a picture that has to open first). */
    private boolean flourishMirror;
    /** When he last saluted before a job, so back-to-back jobs do not get a salute each. */
    private long lastOnIt = 0L;
    @Nullable private String lastMomentAct;

    /**
     * A moment (owner, 11-15): greet, on-it, thanks, done, you-did-it, cheer, present, tip, point-left, point-right,
     * point-down. He plays a fitting animation once, then carries on with what he was doing. False when nothing fits.
     */
    public static boolean moment(@NonNull JoybotView bot, @NonNull String what) {
        JoybotView.Director d = bot.getDirector();
        if (!(d instanceof JoybotDirector) || !((JoybotDirector) d).hasMoment(what)) return false;
        bot.playMoment(what);
        return true;
    }

    private boolean hasMoment(@NonNull String what) {
        return acts.forMoment(what, null, dice) != null || acts.forMoment(opposite(what), null, dice) != null;
    }

    /** "point-left" can also be a point to the right played mirrored, and the other way round. */
    @NonNull
    private static String opposite(@NonNull String what) {
        if (what.endsWith("-left")) return what.substring(0, what.length() - 5) + "-right";
        if (what.endsWith("-right")) return what.substring(0, what.length() - 6) + "-left";
        return what;
    }

    /** The animation for a moment and whether to mirror it: {act, Boolean}. */
    @Nullable
    private Object[] resolve(@NonNull String what) {
        JoybotActs.Act straight = acts.forMoment(what, lastMomentAct, dice);
        String other = opposite(what);
        JoybotActs.Act turned = other.equals(what) ? null : acts.forMoment(other, lastMomentAct, dice);
        if (straight == null && turned == null) return null;
        boolean useTurned = straight == null || (turned != null && dice.nextInt(3) == 0);
        JoybotActs.Act a = useTurned ? turned : straight;
        lastMomentAct = a.name;
        return new Object[]{a, useTurned};
    }

    @Override
    public boolean flourishing() { return chainTo != null; }

    // ── touch and tricks (owner, 11-15 midday) ──────────────────────────────
    // "Asleep, tap or double-tap: he wakes with a scramble or an 'oopsies'. Awake, tap: one of many different actions,
    // and he moves around while doing it. Asked 'do a backflip': a backflip, then confetti or a bow. A directional poke
    // nudges him. A flick flings him round the screen: he bounces off the edges, comes back and settles."

    /** The flourish about to play was asked for by a tap: he moves about while he does it. */
    private boolean flourishLively;
    private long wokeAt = -10_000L, lastTap = -10_000L;
    private static final String[] TAP_WORDS = {"boop!", "hehe!", "hi!", "wheee!", "ta-da!"};
    /** Counts quick taps: the third shows off ({@link JoybotShowOff}). */
    private final JoybotTriple triple = new JoybotTriple();

    @Nullable
    private static JoybotDirector of(@NonNull JoybotView bot) {
        JoybotView.Director d = bot.getDirector();
        return d instanceof JoybotDirector ? (JoybotDirector) d : null;
    }

    /** True while he is asleep (the last of his idle drifts). */
    public static boolean asleep(@NonNull JoybotView bot) {
        JoybotDirector d = of(bot);
        return d != null && d.now != null && "sleeping".equals(d.now.name);
    }

    /** A tap on him: asleep, he wakes up with a start; awake, one of many actions (now and then with a backflip). */
    public static void tapped(@NonNull JoybotView bot) {
        JoybotDirector d = of(bot);
        if (d == null) { bot.react(); return; }
        long t = android.os.SystemClock.uptimeMillis();
        // three quick taps: he shows off (BOT5-d, owner's pick B6); counted before the tap-on-a-tap filter below
        if (!asleep(bot) && JoybotShowOff.tapped(bot, d.triple)) { d.lastTap = t; return; }
        // the second tap of the double-tap that woke him, or a tap on a tap
        if (t - d.wokeAt < 900L || t - d.lastTap < 380L) return;
        d.lastTap = t;
        d.lastUser = "tap"; d.lastUserAt = t;
        android.util.Log.i(LIFE, "tapped" + (asleep(bot) ? " awake" : ""));
        if (asleep(bot)) {
            d.wokeAt = t;
            bot.say(d.dice.nextInt(3) == 0 ? "huh?!" : "oopsies!");
            moment(bot, "wake");
            return;
        }
        if (d.dice.nextInt(5) == 0) bot.backflip();
        if (d.dice.nextInt(3) == 0) bot.say(TAP_WORDS[d.dice.nextInt(TAP_WORDS.length)]);
        moment(bot, "tap");
    }

    /** A poke ({@code dx, dy} px, the way the finger went): he is nudged that way and springs back. */
    public static void poked(@NonNull JoybotView bot, float dx, float dy) {
        bot.nudge(dx, dy);
        JoybotDirector d = of(bot);
        if (d == null) return;
        if (asleep(bot)) { tapped(bot); return; }
        if (d.dice.nextInt(4) == 0) bot.say(d.dice.nextBoolean() ? "hey!" : "oof!");
    }

    /**
     * A flick ({@code vx, vy} px/s): flung round the chat, tumbling in his own drawings (his drawn turn and his alarmed
     * poses, owner 12-04: never a flipped card), then dizzy or a bow once he is back.
     */
    public static void flung(@NonNull JoybotView bot, float vx, float vy) {
        JoybotDirector d = of(bot);
        if (d != null) d.wokeAt = android.os.SystemClock.uptimeMillis();
        JoybotFilm spin = d != null ? d.art(TUMBLE_TURN) : null, oops = d != null ? d.art(TUMBLE_OOPS) : null;
        android.util.Log.i(LIFE, "flung, tumble drawings " + (spin != null ? "ready" : "not open yet"));
        bot.fling(vx, vy, spin, oops, () -> {
            if (d == null || !bot.isAttachedToWindow()) return;
            int r = d.dice.nextInt(4);
            if (r < 2) moment(bot, "dizzy");
            else if (r == 2) moment(bot, "bow");
            else bot.trick(JoybotView.TRICK_DUST);                // dusts himself off
        });
    }

    /** The sheets his tumble is drawn from: his turn round (spin) and his alarmed poses (oops). */
    static final String TUMBLE_TURN = "spin", TUMBLE_OOPS = "oops";

    /** A finger is on him: open his tumble's pictures now, so a flick finds them ready. */
    public static void ready(@NonNull JoybotView bot) {
        JoybotDirector d = of(bot);
        if (d == null) return;
        for (String n : new String[]{TUMBLE_TURN, TUMBLE_OOPS}) {
            JoybotActs.Act a = d.acts.named(n);
            if (a != null && d.acts.opened(a) == null) d.acts.open(a, bot, got -> { });
        }
    }

    /** As {@link #art} for {@code bot}'s director (his show-off moves); null without one or when not open yet. */
    @Nullable
    static JoybotFilm artOf(@NonNull JoybotView bot, @NonNull String name) {
        JoybotDirector d = of(bot);
        return d != null ? d.art(name) : null;
    }

    /** Every cell of {@code name}'s picture, to pick from by hand; null when it is not open yet (it opens for next time). */
    @Nullable
    private JoybotFilm art(@NonNull String name) {
        JoybotActs.Act a = acts.named(name);
        if (a == null) return null;
        Bitmap p = acts.opened(a);
        if (p == null) { acts.open(a, bot, got -> { }); return null; }
        return acts.cellsFilm(a, p);
    }

    /**
     * Options have just come in (chips, buttons on a card; {@code where}: the row they sit in). Now and then (owner,
     * 12-03, 12-04: cinematic, but calm) he hops over and lands on them, points down at them and flies back; or, out of
     * reach, he perks up on his seat and points down at them. One gesture at most ({@link JoybotHops}).
     */
    public static void optionsArrived(@NonNull JoybotView bot, int options, @Nullable android.view.View where) {
        JoybotDirector d = of(bot);
        if (d == null || asleep(bot) || bot.tossed() || !bot.isShown()) return;
        // Whether he can reach them is known only once they are laid out; hopOnto checks, and he perks up instead.
        boolean reach = where != null && bot.getParent() instanceof android.view.View;
        JoybotHops.Hop h = d.hops.arrive(options, reach);
        if (h == null) return;
        bot.postDelayed(() -> {
            if (!bot.isAttachedToWindow() || asleep(bot) || bot.tossed()) return;
            if (h.kind == JoybotHops.Kind.LAND && where != null && bot.hopOnto(where, () -> {
                moment(bot, "point-down");
                bot.postDelayed(() -> { if (bot.isAttachedToWindow() && !bot.tossed()) bot.hopHome(); }, 1700L);
            })) return;
            bot.trick(JoybotView.TRICK_PERK);
            bot.postDelayed(() -> { if (bot.isAttachedToWindow()) moment(bot, "point-down"); }, 380L);
        }, h.delayMs);
    }

    /** As {@link #optionsArrived(JoybotView, int, android.view.View)} with nowhere to land. */
    public static void optionsArrived(@NonNull JoybotView bot, int options) { optionsArrived(bot, options, null); }

    private final JoybotHops hops = new JoybotHops(new java.util.Random());

    // ── what he is told (owner, 12-04: "every possible thing ... he should have some animation for responding") ──

    /**
     * You are typing: out comes the notepad, every time (not one listening act in three), and his pencil follows your
     * keys ({@link JoybotView#keystroke}).
     */
    public static void notes(@NonNull JoybotView bot) {
        JoybotDirector d = of(bot);
        if (d != null) {
            JoybotActs.Act a = d.acts.named(JoybotActs.NOTES);
            if (a != null) d.hinted = a;
            d.lastUser = "typed";
            d.lastUserAt = android.os.SystemClock.uptimeMillis();
        }
        bot.setMood(JoybotView.Mood.LISTEN);
    }

    /** He starts thinking about {@code asked}: the kind of thinking your words call for ({@link JoybotCues#thinkingFor}). */
    public static void thinking(@NonNull JoybotView bot, @Nullable String asked) {
        JoybotDirector d = of(bot);
        if (d != null) {
            String n = JoybotCues.thinkingFor(asked);
            d.hinted = n != null ? d.acts.named(n) : null;
        }
        bot.setMood(JoybotView.Mood.THINK);
    }

    private long lastOops = -60_000L;

    /**
     * A tool has finished: when it failed, a puzzled look (question marks, now and then, never a run of them); when it
     * changed something, a small nod. He then carries on with what he is doing.
     */
    public static void toolDone(@NonNull JoybotView bot, boolean failed, boolean changed) {
        JoybotDirector d = of(bot);
        if (d == null || asleep(bot) || bot.tossed()) return;
        long t = android.os.SystemClock.uptimeMillis();
        if (failed) {
            if (t - d.lastOops < 20_000L) return;
            d.lastOops = t;
            moment(bot, "dizzy");
        } else if (changed) {
            bot.nod();
        }
    }

    /** "Do a backflip" (asked in the chat): a backflip, then confetti or a bow. */
    public static void backflip(@NonNull JoybotView bot) {
        JoybotDirector d = of(bot);
        bot.backflip();
        bot.say("hup!");
        boolean confetti = d == null || d.dice.nextBoolean();
        bot.postDelayed(() -> { if (bot.isAttachedToWindow()) moment(bot, confetti ? "confetti" : "bow"); }, 560L);
    }

    // ── tricks on command (owner, 11-15) ────────────────────────────────────
    // "Go to sleep; hop on one foot (hopping around, moving up and down with springy squash and stretch); backflip; beg
    // (built from the frames we have); roll over; shake, with little electric zaps on him for a joke." Each is a named
    // action, so the Joybot brain (BOT-7) can trigger one from words as well as the chat.

    /** Every trick he knows, by the name {@link #trick} takes. */
    public static final String[] TRICKS = {"sleep", "hop", "backflip", "beg", "roll-over", "shake"};

    /** Do a trick by name (one of {@link #TRICKS}). False for a name he doesn't know. */
    public static boolean trick(@NonNull JoybotView bot, @NonNull String name) {
        JoybotDirector d = of(bot);
        if (!"sleep".equals(name) && asleep(bot)) moment(bot, "wake");          // woken up to do it
        switch (name) {
            case "sleep":
                if (d != null) d.sleepNow();
                bot.say("zzz…");
                return true;
            case "hop":
                bot.trick(JoybotView.TRICK_HOP);
                bot.say("hop!");
                return true;
            case "backflip":
                backflip(bot);
                return true;
            case "beg":
                if (d != null) d.beg();
                bot.trick(JoybotView.TRICK_BEG);
                bot.say("pleeease?");
                return true;
            case "roll-over":
                moment(bot, "roll");
                bot.trick(JoybotView.TRICK_ROLL);
                return true;
            case "shake":
                moment(bot, "shake");
                bot.trick(JoybotView.TRICK_SHAKE);
                bot.say("bzzzt!");
                return true;
            default:
                return false;
        }
    }

    /**
     * The trick a short message asks for ("go to sleep", "can you hop on one foot?", "roll over please"), or null. Only
     * the whole message as a command counts, so "trim the sleep scene" is not a trick.
     */
    @Nullable
    public static String trickFor(@Nullable String text) {
        return TrickWords.trickFor(text);
    }

    /** "Do a backflip", "can you do a flip?": asked for one, in a short message. */
    public static boolean asksForBackflip(@Nullable String text) {
        return "backflip".equals(trickFor(text));
    }

    /** Asleep now, until tapped or asked to do something (his last idle drift, played on command). */
    private void sleepNow() {
        JoybotActs.Act s = acts.named("sleeping");
        if (s == null) return;
        drift = s;
        idleStep = acts.idleSteps();                     // nothing comes after sleep
        bot.setMood(JoybotView.Mood.IDLE);
    }

    /** Begging: his excited clasp held (hands together under his chin), the bounces are the trick on top. */
    private void beg() {
        final JoybotActs.Act a = acts.named("excited");
        if (a == null) return;
        Bitmap p = acts.opened(a);
        if (p != null) { playOnce(acts.framesFilm(a, p, new int[]{0, 1, 0}, new int[]{1, 15, 1})); return; }
        acts.open(a, bot, got -> {
            if (got != null && bot.isAttachedToWindow() && bot.getDirector() == this) {
                playOnce(acts.framesFilm(a, got, new int[]{0, 1, 0}, new int[]{1, 15, 1}));
            }
        });
    }

    private final Runnable ponderTick = this::ponder;
    private final Runnable idleLifeTick = this::idleLife;

    // ── idle life (job 22) ──────────────────────────────────────────────────
    private final JoybotIdles.History idleHistory = new JoybotIdles.History();
    private long idleSince = android.os.SystemClock.uptimeMillis();
    @Nullable private String room;
    @Nullable private String lastUser;
    private long lastUserAt;

    /** Which room he is in ("chat", "home", "music", "studio"…), so an idle can suit it. */
    public static void noteRoom(@NonNull JoybotView bot, @Nullable String room) {
        JoybotDirector d = of(bot);
        if (d != null) d.room = room;
    }

    /** What the person just did ("tap", "job-done", "open", "typed"…), so an idle can answer it. */
    public static void noteUser(@NonNull JoybotView bot, @NonNull String what) {
        JoybotDirector d = of(bot);
        if (d != null) { d.lastUser = what; d.lastUserAt = android.os.SystemClock.uptimeMillis(); }
    }

    /** True while his long rest has reached his book. */
    private boolean reading() { return now != null && "reading".equals(now.name); }

    /**
     * Resting, awake or reading, nothing else on: now and then one of his calm acts, picked by {@link JoybotIdles}. While
     * he reads he puts the book down first and picks it up again after ({@link #playOnce}). Never while asleep.
     */
    private void idleLife() {
        String held = !bot.isAttachedToWindow() ? "not on screen" : bot.getDirector() != this ? "another director"
                : bot.getMood() != JoybotView.Mood.IDLE ? "mood " + bot.getMood() : chainTo != null ? "a flourish playing"
                : asleep(bot) ? "asleep" : bot.hasMoment() ? "a moment waiting"
                : waiting != null ? "opening " + waiting.name : bot.tossed() ? "in the air" : null;
        if (held != null) {
            if (!held.equals(lastHeld)) android.util.Log.i(LIFE, "no act now: " + held);
            lastHeld = held;
            // Some holds end with no new start to post the next one (he lands from a flick and dusts himself off), so
            // while he rests the tick keeps coming; a new start replaces it.
            if (bot.isAttachedToWindow() && bot.getDirector() == this && bot.getMood() == JoybotView.Mood.IDLE) {
                bot.postDelayed(idleLifeTick, JoybotIdles.nextDelayMs(dice, false, reading()));
            }
            return;
        }
        lastHeld = null;
        long t = android.os.SystemClock.uptimeMillis();
        JoybotIdles.Ctx c = new JoybotIdles.Ctx();
        c.idleSec = (t - idleSince) / 1000L;
        c.reading = reading();
        c.room = room;
        c.hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        c.lastUser = lastUser;
        c.lastUserAgoSec = lastUser == null ? Long.MAX_VALUE : (t - lastUserAt) / 1000L;
        final JoybotIdles.Idle i = JoybotIdles.pick(c, idleHistory, t, dice);
        final JoybotActs.Act a = i == null ? null : acts.named(i.act);
        if (a == null) { bot.postDelayed(idleLifeTick, JoybotIdles.nextDelayMs(dice, false, c.reading)); return; }
        idleHistory.played(i.id, t);
        android.util.Log.i(LIFE, "act " + i.id + " at " + c.idleSec + " s" + (c.reading ? " (reading)" : ""));
        final boolean mirror = a.mirrorable && dice.nextBoolean();
        Bitmap p = acts.opened(a);
        if (p != null) { playOnce(acts.idleFilm(a, p, i, mirror)); return; }
        acts.open(a, bot, got -> {
            if (got != null && bot.isAttachedToWindow() && bot.getDirector() == this && bot.getMood() == JoybotView.Mood.IDLE && chainTo == null) {
                playOnce(acts.idleFilm(a, got, i, mirror));
            }
        });
    }

    /** Mid-think: he stops in his thinking pose a moment (hand at his chin), then thinks on. */
    private void ponder() {
        if (!bot.isAttachedToWindow() || bot.getDirector() != this || bot.getMood() != JoybotView.Mood.THINK || chainTo != null) return;
        final JoybotActs.Act still = acts.named("thinking-still");
        if (still == null) return;
        final int hold = 12 + dice.nextInt(12);
        Bitmap p = acts.opened(still);
        if (p != null) { playOnce(acts.framesFilm(still, p, new int[]{1}, new int[]{hold})); return; }
        acts.open(still, bot, got -> {
            if (got != null && bot.isAttachedToWindow() && bot.getMood() == JoybotView.Mood.THINK && chainTo == null) {
                playOnce(acts.framesFilm(still, got, new int[]{1}, new int[]{hold}));
            }
        });
    }

    /**
     * A film played once as a flourish, then back to what he was doing. He leaves what he is doing first (the book
     * shut and put away, his hand down from his chin), so an act never starts in the middle of another pose, and takes
     * it up again after through its way in.
     */
    private void playOnce(@NonNull JoybotFilm film) {
        final JoybotView.Mood m = bot.getMood();
        final JoybotActs.Act next = now != null ? now : pick(m.sheetName);
        if (next == null) return;
        final JoybotFilm out = leave();
        chainTo = next;
        chainMood = m;
        now = null;
        nowMood = null;
        final JoybotFilm act = film.thenRun(() -> {
            if (chainTo != next) return;
            chainTo = null;
            chainMood = null;
            if (!bot.isAttachedToWindow() || bot.getDirector() != this) return;
            if (bot.getMood() != m || bot.hasMoment()) { bot.refreshMood(); return; }
            reopened = next;
            bot.setMood(m);
        });
        if (out == null) { bot.setFilm(act); return; }
        bot.setFilm(out.thenRun(() -> {
            if (chainTo == next && bot.isAttachedToWindow() && bot.getDirector() == this) bot.setFilm(act);
        }));
    }

    /** "No", "nah", "not that one", "never mind": told no to an idea (he throws it in the bin). The whole message. */
    public static boolean isNo(@Nullable String text) {
        if (text == null) return false;
        String t = text.toLowerCase(java.util.Locale.ROOT).replace('’', '\'').replaceAll("[^a-z' ]", " ").replaceAll("\\s+", " ").trim();
        return t.matches("(no|nope|nah|no thanks|no thank you|not that|not that one|not now|don't|dont|never mind|nevermind"
                + "|forget it|forget that|cancel|cancel that|skip|skip it|skip that|scrap that|bin it|no way|i don't like it"
                + "|i dont like it|not really)( please| joybot)?");
    }

    /** "Thanks", "great job", "love it": the person thanked or praised him (he takes a bow). */
    public static boolean isThanks(@Nullable String text) {
        if (text == null) return false;
        String t = " " + text.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z' ]", " ") + " ";
        String[] words = {" thank", " thanks", " thx", " ty ", " cheers ", " great job", " good job", " nice work", " nice job",
                " well done", " awesome", " amazing", " perfect", " love it", " love this", " you rock", " brilliant",
                " fantastic", " excellent", " good boy", " good bot", " nailed it", " bravo"};
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    @Override
    public void shown() {
        if (bot.arrived()) greeted = true;      // his flight in was the entrance (ChatArrival)
        if (greeted || bot.getMood() != JoybotView.Mood.IDLE) return;
        now = null;
        nowMood = null;
        bot.setMood(JoybotView.Mood.IDLE);   // now that he can be seen: the arrival spin
    }

    @Override
    public boolean keeps(@NonNull JoybotView.Mood m) {
        // A flourish (a bow, a salute, a point) plays to its end; the chat's next mood follows it.
        if (chainTo != null) return true;
        if (now == null) {
            // Its picture is still opening for this mood: he carries on until it opens and it comes in then. Asked the
            // same mood again meanwhile, he neither starts his rest over nor drops the book on its way in (12-04).
            if (waiting == null || waitingFor != m) return false;
            if (m == JoybotView.Mood.IDLE) return drift == null;
            if (hinted == null) return true;
            if (hinted == waiting) { hinted = null; return true; }
            return false;
        }
        if (nowMood != m) return false;
        if (m == JoybotView.Mood.IDLE) return drift == null || drift == now;
        if (hinted == null) return true;
        if (hinted == now) { hinted = null; return true; }     // already doing it: the hint is used, not left for later
        return false;
    }

    @Nullable
    @Override
    public JoybotFilm leave() {
        if (now == null) return null;
        Bitmap p = acts.opened(now);
        return p == null ? null : acts.outFilm(now, p, nowMirror);
    }

    @Nullable
    @Override
    public JoybotFilm enter(@NonNull JoybotView.Mood m) {
        bot.removeCallbacks(idleTick);
        bot.removeCallbacks(ponderTick);
        bot.removeCallbacks(idleLifeTick);
        waiting = null;
        // A long think stops now and then in his thinking pose.
        if (m == JoybotView.Mood.THINK) bot.postDelayed(ponderTick, 5500L + dice.nextInt(3500));
        // An animation whose picture has just finished opening, or the one he takes up again after an act, comes back
        // through here: take it.
        JoybotActs.Act a = reopened;
        reopened = null;
        final boolean fresh = a == null;
        if (fresh) { chainTo = null; chainMood = null; flourishMirror = false; flourishLively = false; }
        if (m == JoybotView.Mood.IDLE) {
            // His rest has one clock (owner, 12-04: "he no longer reads or falls asleep"): it starts when he settles and
            // runs on through his small acts, which come back here; only a new start (another mood, a moment) resets it.
            boolean restart = idleStep < 0 || (a == null && drift == null);
            if (restart) { idleStep = 0; idleSince = android.os.SystemClock.uptimeMillis(); }
            if (drift != null) a = drift;                       // one that came due during an act comes now
            else if (a == null) a = pick("idle");
            drift = null;
            scheduleDrift();
            // Now and then one of his calm acts (JoybotIdles): paint, read his scroll, jot, ponder, look round.
            boolean book = a != null && "reading".equals(a.name);
            bot.postDelayed(idleLifeTick, JoybotIdles.nextDelayMs(dice, restart, book));
            if (restart || book) android.util.Log.i(LIFE, (restart ? "settled, rest clock from 0" : "rest goes on")
                    + (a != null ? ", " + a.name : ", nothing to play"));
        } else {
            idleStep = -1;
            drift = null;
            // What he was told he is about to do (a job's words, the kind of thinking, your typing) picks the act.
            if (a == null) a = hinted != null ? hinted : pick(m.sheetName);
            hinted = null;
            android.util.Log.i(LIFE, "mood " + m + ", " + (a != null ? a.name : "nothing to play"));
        }
        if (a == null) { now = null; nowMood = null; return null; }
        if (fresh) {
            // A flourish first: a moment someone asked for (a thank-you, a job done, pointing at something);
            // a greeting when he arrives; a salute before he starts a job ("understood, on it"); a cheer one time in
            // two when he is excited. Only while he can be seen: a flourish nobody saw is a flourish wasted (11-14).
            if (bot.arrived()) greeted = true;
            String asked = bot.takeMoment();
            boolean arrive = m == JoybotView.Mood.IDLE && !greeted && bot.isShown();
            boolean cheer = m == JoybotView.Mood.EXCITED && dice.nextInt(2) == 0;
            long t = android.os.SystemClock.uptimeMillis();
            boolean onIt = m == JoybotView.Mood.WORK && nowMood != JoybotView.Mood.WORK && t - lastOnIt > 20_000L;
            Object[] f = asked != null ? resolve(asked)
                    : arrive ? resolve("greet")
                    : cheer ? resolve("cheer")
                    : onIt ? resolve("on-it")
                    : null;
            if (f == null && arrive) f = acts.named(FLOURISH) != null ? new Object[]{acts.named(FLOURISH), false} : null;
            if (f != null && f[0] != a) {
                if (onIt) lastOnIt = t;
                chainTo = a;
                chainMood = m;
                a = (JoybotActs.Act) f[0];
                flourishMirror = (Boolean) f[1];
                flourishLively = "tap".equals(asked) || "wake".equals(asked);
            }
        }
        Bitmap p = acts.opened(a);
        if (p == null) {
            // Not open yet: he carries on as he is for the moment it takes (JoybotView), then comes back to it.
            final JoybotActs.Act want = a;
            now = null;
            nowMood = null;
            waiting = want;
            waitingFor = m;
            android.util.Log.i(LIFE, "opening " + want.name + " for " + m);
            acts.open(a, bot, got -> {
                if (waiting != want) {                          // he has moved on to something else since
                    android.util.Log.i(LIFE, "opened " + want.name + ", no longer wanted");
                    return;
                }
                waiting = null;
                if (!bot.isAttachedToWindow() || bot.getDirector() != this) return;
                android.util.Log.i(LIFE, (got == null ? "could not open " : "opened ") + want.name);
                if (got == null) { bot.pictureFailed(); return; }
                if (bot.getMood() != m) { bot.refreshMood(); return; }
                reopened = want;
                // In it comes now, past keeps(): while a flourish's picture opened, keeps() said "carry on" (chainTo is
                // set) and would say it again here, so the flourish never played, chainTo never cleared and he froze in
                // his idle: no book, no sleep, every moment queued behind it (emulator 12-04, his log).
                bot.refreshMood();
            });
            return null;
        }
        if (chainTo != null && chainTo != a) {
            final JoybotActs.Act next = chainTo;
            now = null;
            nowMood = null;
            // Only now has he really done it: the chat changes his mood several times as it opens,
            // and each of those used to count as the greeting before a frame of it had played.
            if (m == JoybotView.Mood.IDLE) greeted = true;
            boolean mir = flourishMirror ^ (a.mirrorable && dice.nextInt(3) == 0);
            return acts.onceFilm(a, p, mir, dice.nextFloat() < a.flipChance, flourishLively).thenRun(() -> {
                if (chainTo != next) return;
                chainTo = null;
                chainMood = null;
                if (!bot.isAttachedToWindow() || bot.getDirector() != this) return;
                // The mood moved on while he did it, or another moment is waiting: go to that.
                if (bot.getMood() != m || bot.hasMoment()) { bot.refreshMood(); return; }
                reopened = next;
                bot.setMood(m);
            });
        }
        chainTo = null;
        chainMood = null;
        now = a;
        nowMood = m;
        lastName = a.name;
        nowMirror = a.mirrorable && dice.nextInt(3) == 0;
        return acts.film(a, p, nowMirror, dice.nextFloat() < a.flipChance);
    }

    @Nullable private JoybotActs.Act reopened;
    /** Why his last calm act was held back (logged once per reason, so a stuck rest shows in his log). */
    @Nullable private String lastHeld;
    /** The animation whose picture is opening, while it is, and the mood it is for. */
    @Nullable private JoybotActs.Act waiting;
    @Nullable private JoybotView.Mood waitingFor;

    @Override
    public boolean opening() { return waiting != null; }

    @Nullable
    private JoybotActs.Act pick(@NonNull String mood) {
        List<JoybotActs.Act> pool = acts.generalFor(mood);
        if (pool.isEmpty()) return null;
        if (pool.size() == 1) return pool.get(0);
        // by weight (owner, 11-15: typing his reply is how he talks; the marble from his chest only now and then),
        // never the one he did last
        float sum = 0f;
        for (JoybotActs.Act x : pool) if (!x.name.equals(lastName)) sum += x.weight;
        if (sum <= 0f) return pool.get(dice.nextInt(pool.size()));
        float r = dice.nextFloat() * sum;
        for (JoybotActs.Act x : pool) {
            if (x.name.equals(lastName)) continue;
            r -= x.weight;
            if (r <= 0f) return x;
        }
        for (JoybotActs.Act x : pool) if (!x.name.equals(lastName)) return x;
        return pool.get(0);
    }

    /** The next drift (reading, then sleep) at its time on his rest's clock, counted from when he settled. */
    private void scheduleDrift() {
        bot.removeCallbacks(idleTick);
        if (idleStep < 0 || idleStep >= acts.idleSteps()) return;
        long due = idleSince + acts.idleSeconds(idleStep) * 1000L;
        bot.postDelayed(idleTick, Math.max(500L, due - android.os.SystemClock.uptimeMillis()));
    }

    private void driftOn() {
        if (!bot.isAttachedToWindow() || bot.getMood() != JoybotView.Mood.IDLE || bot.getDirector() != this) {
            android.util.Log.i(LIFE, "no drift now: " + (bot.isAttachedToWindow() ? "mood " + bot.getMood() : "not on screen"));
            return;
        }
        if (idleStep < 0 || idleStep >= acts.idleSteps()) return;
        drift = acts.named(acts.idleAct(idleStep));
        android.util.Log.i(LIFE, "drift " + acts.idleAct(idleStep) + " at " + (android.os.SystemClock.uptimeMillis() - idleSince) / 1000L + " s");
        idleStep++;
        if (drift != null) bot.setMood(JoybotView.Mood.IDLE);
    }
}
