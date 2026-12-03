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

/** Job 22: the idle schedule. Eight idles, triggers fire only when they should, cooldowns hold, no back-to-back repeat. */
public class JoybotIdlesTest {
    private static int fails = 0;
    private static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }

    private static JoybotIdles.Ctx ctx(long idle, String room, int hour, String user, long ago) {
        JoybotIdles.Ctx c = new JoybotIdles.Ctx();
        c.idleSec = idle; c.room = room; c.hour = hour; c.lastUser = user; c.lastUserAgoSec = ago;
        return c;
    }

    private static JoybotIdles.Idle byId(String id) {
        for (JoybotIdles.Idle i : JoybotIdles.ALL) if (i.id.equals(id)) return i;
        return null;
    }

    public static void main(String[] a) throws Exception {
        check(JoybotIdles.ALL.length == 8, "eight idles");
        Set<String> ids = new HashSet<>();
        for (JoybotIdles.Idle i : JoybotIdles.ALL) { check(ids.add(i.id), "unique id " + i.id); check(i.cooldownMs >= 60_000L, "cooldown " + i.id); }

        // frames exist in the sheets: every cell index is inside the act's count (acts.json)
        String json = new String(Files.readAllBytes(Paths.get("app/src/main/assets/joybot/acts.json")), "UTF-8");
        Map<String, Integer> count = new HashMap<>();
        Matcher m = Pattern.compile("\"name\": \"([a-z-]+)\".*?\"count\": (\\d+)", Pattern.DOTALL).matcher(json);
        while (m.find()) count.put(m.group(1), Integer.parseInt(m.group(2)));
        for (JoybotIdles.Idle i : JoybotIdles.ALL) {
            Integer n = count.get(i.act);
            check(n != null, i.id + ": act " + i.act + " exists");
            if (n == null) continue;
            for (int f : i.frames) check(f >= 0 && f < n, i.id + ": frame " + f + " in " + i.act + " (" + n + ")");
            check(i.holds == null || i.holds.length == i.frames.length, i.id + ": one hold per frame");
        }

        Random r = new Random(5);
        JoybotIdles.History h = new JoybotIdles.History();

        // too early: nothing plays in the first seconds
        check(JoybotIdles.pick(ctx(3, "chat", 12, null, Long.MAX_VALUE), h, 100_000L, r) == null, "nothing at 3 s idle");

        // room trigger: the dance only in the music room
        JoybotIdles.Ctx chat = ctx(60, "chat", 14, null, Long.MAX_VALUE), music = ctx(60, "music", 14, null, Long.MAX_VALUE);
        check(!JoybotIdles.eligible(byId("music-dance"), chat, new JoybotIdles.History(), 1_000_000L), "no dance in chat");
        check(JoybotIdles.eligible(byId("music-dance"), music, new JoybotIdles.History(), 1_000_000L), "dance in music room");
        int dance = 0;
        for (int k = 0; k < 400; k++) { JoybotIdles.Idle p = JoybotIdles.pick(music, new JoybotIdles.History(), 1_000_000L, r); if (p != null && p.id.equals("music-dance")) dance++; }
        check(dance > 400 / 8, "dance is favoured in the music room: " + dance);

        // what the user just did: over-bow after a job, wave on return
        JoybotIdles.Ctx noJob = ctx(40, "chat", 14, null, Long.MAX_VALUE), job = ctx(40, "chat", 14, "job-done", 30);
        check(byId("over-bow").trigger.weight(job) > byId("over-bow").trigger.weight(noJob), "bow likelier after a job");
        check(byId("wave").trigger.weight(ctx(5, "chat", 14, "open", 3)) > 0f, "wave when they just opened it");
        check(byId("wave").trigger.weight(ctx(5, "chat", 14, null, Long.MAX_VALUE)) == 0f, "no wave with no user at all");

        // time of day: nodding off is likelier at night
        check(byId("nod-off").trigger.weight(ctx(60, "chat", 23, null, Long.MAX_VALUE)) > byId("nod-off").trigger.weight(ctx(60, "chat", 14, null, Long.MAX_VALUE)), "nod off likelier at night");

        // cooldown + no back to back, over a simulated 3 hours of idling in the music room and chat
        JoybotIdles.History hh = new JoybotIdles.History();
        Map<String, Long> last = new HashMap<>();
        String prev = null;
        long t = 0L; int plays = 0; Set<String> seen = new HashSet<>();
        while (t < 3L * 3600_000L) {
            t += JoybotIdles.nextDelayMs(r);
            JoybotIdles.Ctx c = ctx(Math.min(t / 1000L, 600L), (t / 600_000L) % 2 == 0 ? "music" : "chat", (int) ((t / 3600_000L + 20) % 24),
                    (t / 900_000L) % 3 == 0 ? "job-done" : "open", (t / 1000L) % 900L);
            JoybotIdles.Idle p = JoybotIdles.pick(c, hh, t, r);
            if (p == null) continue;
            check(!p.id.equals(prev), "no back to back " + p.id);
            Long l = last.get(p.id);
            check(l == null || t - l >= p.cooldownMs, "cooldown held " + p.id);
            check(prev == null || t - hh.lastAnyAt >= JoybotIdles.MIN_GAP_MS, "global gap");
            hh.played(p.id, t); last.put(p.id, t); prev = p.id; plays++; seen.add(p.id);
        }
        check(plays > 20, "plays happen: " + plays);
        check(seen.size() == 8, "all eight get a turn: " + seen);

        // the wait is never a rhythm
        Set<Integer> waits = new HashSet<>();
        for (int k = 0; k < 50; k++) { int d = (int) JoybotIdles.nextDelayMs(r); check(d >= 14_000 && d < 30_000, "delay range " + d); waits.add(d); }
        check(waits.size() > 30, "delays vary");

        System.out.println(fails == 0 ? "JoybotIdlesTest: all passed (" + plays + " plays in 3 h)" : "JoybotIdlesTest: " + fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
