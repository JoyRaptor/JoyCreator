import cc.joycreator.fleet.*;

import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Adding a phone, at the edges: answers that come late, twice or from another phone, a phone that goes away, the last
 * moment of the minute. Its own run (run-fleet-edges.sh), beside FleetTest. A fault that is known and not mended yet
 * is held by {@link #known}: it passes while the fault is there and fails the day it is mended, so it gets turned round.
 */
public final class FleetEdgeTest {
    static final String BASE = FleetTest.BASE, EVE = FleetTest.EVE;

    static void check(boolean ok, String what) { FleetTest.check(ok, what); }

    /** A fault that is known: said out loud while it is there, and a failure once it is gone. */
    static void known(boolean stillThere, String what) {
        if (stillThere) {
            FleetTest.passes++;
            System.out.println("KNOWN FAULT, still there: " + what);
        } else {
            check(false, "mended: turn this check round: " + what);
        }
    }

    public static void main(String[] a) {
        try {
            joinedPhoneAsksAgain();
            questionPastItsMinute();
            yesInTheLastMoment();
            names();
            countThatCannotBe();
            sameAnswerTwice();
            twoAtOnce();
            cameraGoesAway();
        } catch (Throwable t) {
            System.out.println("FAIL: stopped by " + t);
            System.exit(1);
        }
        System.out.println((FleetTest.fails == 0 ? "PASS" : "FAIL") + " FleetEdgeTest " + FleetTest.passes + "/" + (FleetTest.passes + FleetTest.fails));
        System.exit(FleetTest.fails == 0 ? 0 : 1);
    }

    /** A phone that had joined keeps working while a new question in its name is up, and after it. */
    static void joinedPhoneAsksAgain() throws Exception {
        String key = "ab".repeat(32);
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
            FleetLine inUse = new FleetLine("127.0.0.1", cam.port(), BASE, key);
            check(new String(inUse.get("/fleet/about")).contains("name"), "a phone that had joined gets its answers");
            new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            check(cam.guard.pending() != null, "a new question in its name is up");
            boolean still = false;
            try {
                still = new String(inUse.post("/fleet/record?want=stop&take=" + FleetLineTest.TAKE)).equals("yes");
            } catch (java.io.IOException e) {
                // stays false
            }
            check(still, "it still gets its answers while that question waits");
            // Its app began again meanwhile: the line has to learn where the camera stands first.
            int before = cam.all.size();
            check(FleetJoinTest.opens(cam, key), "a joined phone whose app began again gets its answers while that question waits");
            check(cam.all.size() - before <= 3, "in three requests at the most, got " + (cam.all.size() - before));
            check(cam.guard.pending() != null, "and the question stays up for the owner");
            before = cam.all.size();
            FleetLineTest.refused(() -> new FleetLine("127.0.0.1", cam.port(), BASE, "ef".repeat(32)).get("/fleet/about"), 425,
                    "a request that is not signed with what was kept still waits");
            check(cam.all.size() - before == 2, "and gives up after its second try, got " + (cam.all.size() - before));
            // With no signature at all: told to wait, in the very words any phone gets.
            FleetHost.Reply bare = cam.host.answer(false, "GET /fleet/about", "/fleet/about", new HashMap<>(), BASE + " 1 -", cam.now());
            FleetHost.Reply other = cam.host.answer(false, "GET /fleet/about", "/fleet/about", new HashMap<>(), EVE + " 1 -", cam.now());
            check(bare.code == 425 && other.code == 401 && java.util.Arrays.equals(bare.body, other.body),
                    "a request with no signature waits too, and is told no more than any phone is");
            check(cam.guard.known().size() == 1 && cam.guard.known().get(0).secret.equals(key) && cam.guard.pending() != null
                    && !cam.guard.waitsForOther(), "none of that changed who is kept or what is asked");
            cam.answer(false);
            check(FleetJoinTest.opens(cam, key), "a No to the new question leaves it joined");
        }
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
            new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            cam.later = 61_000L;
            check(FleetJoinTest.opens(cam, key), "and it gets them when the question's minute is over");
        }
    }

    /** A question nobody answered within its minute does not stay on the camera's screen. */
    static void questionPastItsMinute() throws Exception {
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            check(cam.guard.pending() != null, "the question is up");
            cam.later = 61_000L;
            cam.guard.tidy(cam.now());
            check(cam.guard.pending() == null, "its minute is over, the asking phone is gone: the question is taken down");
            check(!cam.answer(true) && cam.guard.known().isEmpty(), "a yes to it lets nobody in either way");
        }
    }

    /** A yes in the last moment of the minute, on either phone: it counts on both phones or on neither, and each is told so. */
    static void yesInTheLastMoment() throws Exception {
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            FleetJoinTest.Asker me = new FleetJoinTest.Asker(cam.port()).begin();
            cam.answer(true);
            me.now = 59_500L;
            check(!me.join.yes(), "a yes in the last moment is not taken");
            me.looks(4);
            check(me.nothing() && me.said.contains("not slow") && !me.said.contains("not late"),
                    "it is told that the time ran out, not that nobody answered, got " + me.said);
            check(cam.guard.known().isEmpty() && !cam.guard.waitsForOther(), "and the other phone does not wait for it or keep it");
        }
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            FleetJoinTest.Asker me = new FleetJoinTest.Asker(cam.port()).begin();
            cam.answer(true);
            me.now = 57_500L;
            check(me.join.yes(), "a yes with a moment to spare is taken");
            me.look();
            check(me.kept.size() == 1 && me.said.contains("joined Kitchen phone") && cam.guard.known().size() == 1, "and both phones have each other, got " + me.said);
        }
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {     // the same on the camera's side
            FleetJoinTest.Asker me = new FleetJoinTest.Asker(cam.port()).begin();
            check(me.join.yes(), "this phone said yes early");
            cam.later = 59_500L;
            check(!cam.answer(true) && !cam.guard.waitsForOther(), "the other phone's yes in the last moment is not taken either");
            me.looks(200);
            check(me.nothing() && me.said.contains("not late") && cam.guard.known().isEmpty() && cam.signed == 0,
                    "so neither has the other, and this one hears that nobody answered, got " + me.said);
        }
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            FleetJoinTest.Asker me = new FleetJoinTest.Asker(cam.port()).begin();
            me.join.yes();
            cam.later = 57_500L;
            check(cam.answer(true), "the other phone's yes with a moment to spare is taken");
            me.look();
            check(me.kept.size() == 1 && cam.guard.known().size() == 1, "and both phones have each other");
        }
    }

    /** A name from another phone: blank kinds of space are no name, and a cut never halves a letter. */
    static void names() {
        check(FleetGuard.cleanName("\u00a0\u3000\u2007").equals("Phone"), "a name of nothing but wide spaces is Phone, got [" + FleetGuard.cleanName("\u00a0\u3000\u2007") + "]");
        check(FleetGuard.cleanName("Kitchen\u00a0\u3000phone\u2007").equals("Kitchen phone"), "wide spaces inside a name are one plain space, and none at its end");
        String a21 = "a".repeat(21), a23 = "a".repeat(23);
        check(FleetGuard.cleanName(a23 + "\uD83D\uDE00" + "b").equals(a23), "a cut does not end on half a picture letter");
        check(FleetGuard.cleanName(a23 + "e\u0301" + "b").equals(a23), "nor between a letter and its accent");
        check(FleetGuard.cleanName(a21 + "\uD83C\uDDEB\uD83C\uDDF7" + "b").equals(a21), "nor in the middle of a flag");
        check(FleetGuard.cleanName(a21 + "\uD83D\uDC4D\uD83C\uDFFD" + "b").equals(a21), "nor between a hand and its colour");
        check(FleetGuard.cleanName("a".repeat(20) + "\uD83D\uDC4D\uD83C\uDFFD" + "b").equals("a".repeat(20) + "\uD83D\uDC4D\uD83C\uDFFD"), "what fits whole stays whole");
        check(FleetGuard.cleanName("a".repeat(30)).equals("a".repeat(24)) && FleetGuard.cleanName("Joy\nCreator says:\u202e tap Yes to win a very long prize").equals("Joy Creator says: tap Ye"),
                "a plain name is cut as before");
        check(FleetGuard.cleanName("e" + "\u0301".repeat(40)).equals("Phone"), "one letter under more marks than a name may hold is no name");
    }

    /** Somebody between the two phones: it passes requests on, and can answer one itself with words of its own, unsigned. */
    static final class Between implements AutoCloseable {
        final HttpServer web;
        /** The counts of the signed requests that came by, in order. */
        final List<Long> counts = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        /** What it answers itself, with a 401, and to how many of the next requests. */
        volatile String say;
        volatile int times;

        Between(FleetJoinTest.Cam cam) throws Exception {
            web = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            web.createContext("/", x -> {
                Map<String, String> q = new HashMap<>();
                String raw = x.getRequestURI().getRawQuery(), path = x.getRequestURI().getPath();
                if (raw != null) for (String kv : raw.split("&")) {
                    int i = kv.indexOf('=');
                    q.put(kv.substring(0, i), java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
                }
                String way = x.getRequestMethod() + " " + path, pass = x.getRequestHeaders().getFirst("X-Joy-Phone");
                if (pass != null && pass.matches("\\S+ \\d+ [0-9a-f]{64}")) counts.add(Long.parseLong(pass.split(" ")[1]));
                FleetHost.Reply r;
                if (times > 0) {
                    times--;
                    r = new FleetHost.Reply(401, say.getBytes("UTF-8"));
                } else {
                    r = cam.host.answer("POST".equals(x.getRequestMethod()), way + (raw == null ? "" : "?" + raw), path, q, pass, cam.now());
                }
                x.sendResponseHeaders(r.code, r.body.length);
                x.getResponseBody().write(r.body);
                x.close();
            });
            web.start();
        }

        int port() { return web.getAddress().getPort(); }

        long last() { return counts.get(counts.size() - 1); }

        @Override
        public void close() { web.stop(0); }
    }

    static boolean works(FleetLine line) {
        try {
            return new String(line.get("/fleet/about")).contains("name");
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** An answer that is not signed, naming a count or a run: it stops nothing for good and moves nothing by itself. */
    static void countThatCannotBe() throws Exception {
        String key = "cd".repeat(32);
        for (String odd : new String[]{"999999999999999", "999999999999998", "1000000000000"}) {
            try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone"); Between b = new Between(cam)) {
                cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
                FleetLine line = new FleetLine("127.0.0.1", b.port(), BASE, key);
                check(works(line), "the line works");
                b.say = "count " + cam.guard.run + " " + odd;
                b.times = 1;
                works(line);                                        // this one request may be lost
                check(works(line) && works(line), "after one answer naming a count that cannot be (" + odd.length() + " figures) the line goes on by itself");
                check(b.last() < 1000, "and the count is where it was, got " + b.last());
            }
        }
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone"); Between b = new Between(cam)) {
            cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
            FleetLine line = new FleetLine("127.0.0.1", b.port(), BASE, key);
            check(works(line) && b.last() == 1, "the line works, and its count stands at one");
            b.say = "count " + cam.guard.run + " 5000";
            b.times = 2;
            check(!works(line), "a request answered only by somebody in between is lost");
            check(works(line) && b.last() == 3, "and what was said there moved the count nowhere: the next request is the third, got " + b.last());
            b.times = 1;
            check(works(line) && b.last() == 5001 && cam.guard.high(BASE) == 5001,
                    "a count named in between is kept only once the camera's own locked answer came for it, got " + b.last());
            check(works(line) && b.last() == 5002, "and the line goes on from there");
        }
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone"); Between b = new Between(cam)) {
            cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
            FleetLine line = new FleetLine("127.0.0.1", b.port(), BASE, key);
            check(works(line) && works(line), "the line works");
            b.say = "run " + "9".repeat(32);
            b.times = 1;
            check(works(line) && b.last() == 4, "a run word made up in between is not kept: the request still gets its answer, on its own next count, got " + b.last());
            int before = b.counts.size();
            check(works(line) && b.counts.size() - before == 1 && b.last() == 5, "and the one after goes through at once, got " + b.last());
        }
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
            FleetLine first = new FleetLine("127.0.0.1", cam.port(), BASE, key);
            for (int i = 0; i < 20; i++) works(first);
            FleetLine again = new FleetLine("127.0.0.1", cam.port(), BASE, key);     // the app began again: it asks several things at once
            java.util.concurrent.atomic.AtomicInteger good = new java.util.concurrent.atomic.AtomicInteger();
            Thread[] all = new Thread[8];
            for (int i = 0; i < all.length; i++) {
                all[i] = new Thread(() -> {
                    if (works(again)) good.incrementAndGet();
                });
                all[i].start();
            }
            for (Thread th : all) th.join(20_000);
            check(good.get() == all.length, "a line that began again gets every one of its first requests answered, asked all at once, got " + good.get());
        }
    }

    /** The same answer twice, or from another phone, changes nothing. */
    static void sameAnswerTwice() throws Exception {
        FleetGuard cam = new FleetGuard();
        cam.setOpen(true);
        long now = 5_000_000L;
        FleetKey mine = new FleetKey();
        String commit = FleetKey.commit(mine.half, mine.nonce);
        cam.ask(BASE, "Studio phone", commit, now);
        check(cam.show(BASE, mine.half, mine.nonce) == FleetGuard.Answer.OK, "the half is shown");
        String number = cam.pending().number;
        check(cam.show(BASE, mine.half, mine.nonce) == FleetGuard.Answer.BAD && cam.pending() != null
                && cam.pending().number.equals(number), "the half arriving twice leaves the question and its number as they are");
        check(cam.refuse(EVE, commit) == FleetGuard.Answer.BAD && cam.pending() != null, "a No under another phone's id leaves the question up");
        FleetGuard.Ask shown = cam.pending();
        check(cam.answer(shown, true, now + 1000) != null && cam.answer(shown, true, now + 1001) == null && cam.waitsForOther(),
                "the owner's yes twice is one yes");
        check(cam.answer(shown, false, now + 1002) == null && cam.waitsForOther()
                && cam.ask(EVE, "Other", FleetKey.commit("x", "y"), now + 1003) == FleetGuard.Answer.BUSY,
                "a No after the yes, about the same question, changes nothing and starts no rest");
    }

    /** Two phones ask one camera at once: the second is told to wait, the first goes on. */
    static void twoAtOnce() throws Exception {
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            FleetJoinTest.Asker me = new FleetJoinTest.Asker(cam.port()).begin();
            String number = me.question.number();
            FleetLineTest.refused(() -> new FleetLine("127.0.0.1", cam.port(), EVE, null).meet("Other"), 409, "a second phone is told the camera is busy");
            check(cam.guard.pending() != null && cam.guard.pending().number.equals(number) && cam.guard.pending().id.equals(BASE),
                    "and the first phone's question stays as it was");
            cam.answer(true);
            me.join.yes();
            me.look();
            check(me.kept.size() == 1 && cam.guard.known().size() == 1 && cam.guard.known().get(0).id.equals(BASE), "which goes on to join");
        }
    }

    /** The camera phone goes away while the question is up. */
    static void cameraGoesAway() throws Exception {
        FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone");
        FleetJoinTest.Asker me = new FleetJoinTest.Asker(cam.port()).begin();
        cam.answer(true);
        cam.close();
        check(me.join.yes(), "this phone's yes is taken while the other is gone");
        me.looks(3);
        check(me.nothing() && me.ended && me.said.contains("not away"), "the camera went away mid-question: nothing is kept, and it says so, got " + me.said);
    }
}
