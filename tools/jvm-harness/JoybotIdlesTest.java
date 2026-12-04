package com.fadcam.ui.lobby;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Joybot's calm idles (owner, 12-04: "He no longer reads or falls asleep. He just sits there twitching ... He should
 * have some more calm, idle animations": paint, read his book, read the scroll). Checks the catalogue against the real
 * sheets, the rhythm (calm, never countable), the reading phase and the doze before sleep. Usage:
 * {@code bash tools/jvm-harness/run-joybot-idles.sh}
 */
public class JoybotIdlesTest {
    private static int fails = 0, checks = 0;
    private static void check(boolean ok, String what) { checks++; if (!ok) { fails++; if (fails < 40) System.out.println("FAIL " + what); } }

    private static JoybotIdles.Ctx ctx(long idle, boolean reading, int hour, String user, long ago) {
        JoybotIdles.Ctx c = new JoybotIdles.Ctx();
        c.idleSec = idle; c.reading = reading; c.room = "lobby"; c.hour = hour; c.lastUser = user; c.lastUserAgoSec = ago;
        return c;
    }

    private static JoybotIdles.Idle byId(String id) {
        for (JoybotIdles.Idle i : JoybotIdles.ALL) if (i.id.equals(id)) return i;
        return null;
    }

    public static void main(String[] a) throws Exception {
        catalogue();
        asked();
        rhythm();
        reading();
        timeline();
        System.out.println(checks + " checks, " + fails + " failed");
        if (fails > 0) System.exit(1);
        System.out.println("JoybotIdlesTest OK");
    }

    /** Every act he is asked for is there, drawn from the real sheet, starting and ending on his home pose. */
    static void catalogue() throws Exception {
        String json = new String(Files.readAllBytes(Paths.get("app/src/main/assets/joybot/acts.json")), "UTF-8");
        Map<String, Integer> count = new HashMap<>();
        Matcher m = Pattern.compile("\"name\": \"([a-z-]+)\".*?\"count\": (\\d+)", Pattern.DOTALL).matcher(json);
        while (m.find()) count.put(m.group(1), Integer.parseInt(m.group(2)));
        Set<String> ids = new HashSet<>();
        for (JoybotIdles.Idle i : JoybotIdles.ALL) {
            check(ids.add(i.id), "unique id " + i.id);
            check(i.cooldownMs >= 60_000L, i.id + ": a minute at least before it comes again");
            Integer n = count.get(i.act);
            check(n != null, i.id + ": act " + i.act + " exists");
            if (n == null) continue;
            for (int f : i.frames) check(f >= 0 && f < n, i.id + ": frame " + f + " in " + i.act + " (" + n + ")");
            check(i.holds == null || i.holds.length == i.frames.length, i.id + ": one hold per frame");
            check(i.frames[0] == 0 && i.frames[i.frames.length - 1] == 0, i.id + ": starts and ends on his home pose");
            check(i.hopDp == 0f && i.driftDp == 0f, i.id + ": calm, he stays in his seat (no hops in an idle)");
            check(!i.sparks, i.id + ": no sparks in a calm act");
            // no wild jump: a step of a few drawings, to or from his home pose, or a step the sheet itself takes
            Set<String> authored = authored(json, i.act);
            for (int k = 1; k < i.frames.length; k++) {
                int x = i.frames[k - 1], y = i.frames[k];
                boolean ok = Math.abs(y - x) <= 3 || x == 0 || y == 0 || authored.contains(x + ">" + y);
                check(ok, i.id + ": no wild jump between drawings " + x + " -> " + y);
            }
            float secs = i.ticks() / ("sleeping".equals(i.act) ? 6f : 8f);
            check(secs >= 1.5f && secs <= 14f, i.id + ": a small story, 1.5 to 14 s long: " + secs);
        }
        // the owner's three, by name
        check(byId("paint") != null && "painting".equals(byId("paint").act), "the paintbrush: painting");
        check(byId("scroll") != null && "reading-transcript".equals(byId("scroll").act), "the scroll: reading-transcript");
        check(byId("jot") != null && "taking-notes".equals(byId("jot").act), "notes: taking-notes");
        // the brush goes back and forth: the strokes (2..6) run forward, then back
        int[] p = byId("paint").frames;
        boolean back = false;
        for (int k = 1; k < p.length; k++) back |= p[k] < p[k - 1] && p[k] >= 2 && p[k - 1] <= 6;
        check(back, "paint: the brush goes back and forth");
        // his long rest is still there: reading at 45 s, asleep at 3 minutes
        check(json.contains("\"45\": \"reading\"") && json.contains("\"180\": \"sleeping\""), "reading at 45 s, sleep at 180 s");
    }

    /**
     * Every step between drawings the sheet itself takes, "x>y": along its way in, loop (round again too) and way out,
     * from its way in into its loop, and from any drawing of its loop into its way out (the app leaves a loop wherever
     * it is, JoybotActs.outFilm).
     */
    static Set<String> authored(String json, String act) {
        Set<String> s = new HashSet<>();
        int at = json.indexOf("\"name\": \"" + act + "\"");
        if (at < 0) return s;
        int end = json.indexOf("\"name\": ", at + 10);
        String block = end < 0 ? json.substring(at) : json.substring(at, end);
        Map<String, String[]> parts = new HashMap<>();
        for (String part : new String[]{"in", "loop", "out"}) {
            Matcher m = Pattern.compile("\"" + part + "\": \\[([^\\]]*)\\]").matcher(block);
            if (!m.find() || m.group(1).trim().isEmpty()) continue;
            String[] v = m.group(1).replaceAll("\\s", "").split(",");
            parts.put(part, v);
            for (int k = 1; k < v.length; k++) s.add(v[k - 1] + ">" + v[k]);
            if (part.equals("loop") && v.length > 1) s.add(v[v.length - 1] + ">" + v[0]);
        }
        String[] in = parts.get("in"), loop = parts.get("loop"), out = parts.get("out");
        if (in != null && loop != null) s.add(in[in.length - 1] + ">" + loop[0]);
        if (loop != null && out != null) for (String l : loop) s.add(l + ">" + out[0]);
        return s;
    }

    /** What the person just did. */
    static void asked() {
        check(byId("wave").trigger.weight(ctx(5, false, 14, "open", 3)) > 0f, "a wave when they just opened the chat");
        check(byId("wave").trigger.weight(ctx(5, false, 14, null, Long.MAX_VALUE)) == 0f, "no wave out of nowhere");
        check(byId("bow").trigger.weight(ctx(40, false, 14, "job-done", 30)) > 0f, "a bow after a job");
        check(byId("bow").trigger.weight(ctx(40, false, 14, null, Long.MAX_VALUE)) == 0f, "no bow out of nowhere");
        JoybotIdles.Ctx afterPonder = ctx(60, false, 14, null, Long.MAX_VALUE);
        afterPonder.lastIdle = "ponder";
        check(byId("idea").trigger.weight(afterPonder) > byId("idea").trigger.weight(ctx(60, false, 14, null, Long.MAX_VALUE)),
                "a light bulb is likelier straight after a ponder");
    }

    /** Calm: never a countable rhythm, never closer than the gap. */
    static void rhythm() {
        Random r = new Random(5);
        Set<Long> waits = new HashSet<>();
        for (int k = 0; k < 200; k++) {
            long f = JoybotIdles.nextDelayMs(r, true, false), d = JoybotIdles.nextDelayMs(r, false, false), b = JoybotIdles.nextDelayMs(r, false, true);
            check(f >= 10_000 && f < 18_000, "first act 10 to 18 s after he settles: " + f);
            check(d >= 20_000 && d < 40_000, "then 20 to 40 s apart: " + d);
            check(b >= 40_000 && b < 70_000, "40 to 70 s apart while he reads: " + b);
            waits.add(d);
        }
        check(waits.size() > 150, "waits vary");
        check(JoybotIdles.pick(ctx(3, false, 12, null, Long.MAX_VALUE), new JoybotIdles.History(), 100_000L, r) == null, "nothing at 3 s");
    }

    /** While he reads: only the calm ones that put the book down for a moment, and the doze only near sleep. */
    static void reading() {
        for (JoybotIdles.Idle i : JoybotIdles.ALL) {
            boolean ok = i.id.equals("paint") || i.id.equals("scroll") || i.id.equals("jot") || i.id.equals("doze");
            if (!ok) check(i.trigger.weight(ctx(100, true, 14, "open", 3)) == 0f, i.id + ": not while he reads");
        }
        check(byId("doze").trigger.weight(ctx(60, true, 14, null, Long.MAX_VALUE)) == 0f, "no doze early in his reading");
        check(byId("doze").trigger.weight(ctx(JoybotIdles.DOZE_FROM_SEC, true, 14, null, Long.MAX_VALUE)) > 0f, "a doze late in his reading");
        check(byId("doze").trigger.weight(ctx(60, false, 14, null, Long.MAX_VALUE)) == 0f, "no doze in the day while awake");
    }

    /**
     * Three hours of rest, the way the director runs it: he settles, acts now and then, reads from 45 s, sleeps at
     * 180 s; a tap wakes him and the clock starts again. Cooldowns hold, no act twice running, the gap holds, few acts.
     */
    static void timeline() {
        Random r = new Random(11);
        JoybotIdles.History h = new JoybotIdles.History();
        Map<String, Long> last = new HashMap<>();
        Map<String, Integer> plays = new HashMap<>();
        String prev = null;
        long t = 0L, settled = 0L, awakeActs = 0L, awakeMs = 0L, readActs = 0L, readMs = 0L;
        boolean first = true;
        while (t < 3L * 3600_000L) {
            long idle = (t - settled) / 1000L;
            boolean reading = idle >= 45 && idle < 180;
            long next = t + JoybotIdles.nextDelayMs(r, first, reading);
            first = false;
            long readAt = settled + 45_000L, sleepAt = settled + 180_000L;
            if (next >= sleepAt) {                                     // asleep: no acts; a tap 0-10 min later wakes him
                awakeMs += Math.max(0L, Math.min(readAt, sleepAt) - t);
                readMs += sleepAt - Math.max(t, readAt);
                t = sleepAt + r.nextInt(600_000);
                settled = t;
                first = true;
                continue;
            }
            awakeMs += Math.max(0L, Math.min(next, readAt) - t);
            readMs += Math.max(0L, next - Math.max(t, readAt));
            t = next;
            idle = (t - settled) / 1000L;
            reading = idle >= 45;
            JoybotIdles.Ctx c = ctx(idle, reading, (int) ((t / 3600_000L + 20) % 24), "open", idle);
            JoybotIdles.Idle p = JoybotIdles.pick(c, h, t, r);
            if (p == null) continue;
            check(!p.id.equals(prev), "no act twice running " + p.id);
            Long l = last.get(p.id);
            check(l == null || t - l >= p.cooldownMs, "cooldown held " + p.id);
            check(prev == null || t - h.lastAnyAt >= JoybotIdles.MIN_GAP_MS, "the gap between acts holds");
            if (p.id.equals("doze")) check(reading ? idle >= JoybotIdles.DOZE_FROM_SEC : JoybotIdles.night(c.hour), "doze only late in his reading (or at night)");
            if (reading) readActs++; else awakeActs++;
            h.played(p.id, t);
            last.put(p.id, t);
            plays.merge(p.id, 1, Integer::sum);
            prev = p.id;
        }
        float awakePerMin = awakeActs * 60_000f / Math.max(1L, awakeMs), readPerMin = readActs * 60_000f / Math.max(1L, readMs);
        check(awakePerMin <= 3f, "calm while awake: at most 3 acts a minute, got " + awakePerMin);
        check(readPerMin <= 1.5f, "calmer while he reads: got " + readPerMin + " a minute");
        for (String id : new String[]{"paint", "scroll", "jot", "look-round", "ponder", "doze"})
            check(plays.getOrDefault(id, 0) > 0, id + " gets a turn: " + plays);
        System.out.println("idle timeline: " + plays + "; awake " + awakePerMin + "/min, reading " + readPerMin + "/min");
    }
}
