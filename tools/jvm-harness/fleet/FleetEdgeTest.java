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

    /** Known. A name from another phone: blank kinds of space are no name, and a cut never halves a letter. */
    static void names() {
        known(!FleetGuard.cleanName("\u00a0\u3000\u2007").equals("Phone"), "a name of nothing but wide spaces is shown blank, not as Phone");
        String cut = FleetGuard.cleanName("a".repeat(23) + "\uD83D\uDE00" + "b");
        known(Character.isHighSurrogate(cut.charAt(cut.length() - 1)), "a name cut short can end on half a letter");
    }

    /** Known. One answer naming a count that cannot be does not stop the line for good. */
    static void countThatCannotBe() throws Exception {
        String key = "cd".repeat(32);
        try (FleetJoinTest.Cam cam = new FleetJoinTest.Cam("Kitchen phone")) {
            cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
            boolean[] odd = {false};
            HttpServer between = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            between.createContext("/", x -> {
                Map<String, String> q = new HashMap<>();
                String raw = x.getRequestURI().getRawQuery(), path = x.getRequestURI().getPath();
                if (raw != null) for (String kv : raw.split("&")) {
                    int i = kv.indexOf('=');
                    q.put(kv.substring(0, i), java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
                }
                String way = x.getRequestMethod() + " " + path;
                FleetHost.Reply r = cam.host.answer("POST".equals(x.getRequestMethod()), way + (raw == null ? "" : "?" + raw), path, q,
                        x.getRequestHeaders().getFirst("X-Joy-Phone"), cam.now());
                if (odd[0]) {
                    odd[0] = false;
                    r = new FleetHost.Reply(401, ("count " + cam.guard.run + " 999999999999999").getBytes("UTF-8"));
                }
                x.sendResponseHeaders(r.code, r.body.length);
                x.getResponseBody().write(r.body);
                x.close();
            });
            between.start();
            try {
                FleetLine line = new FleetLine("127.0.0.1", between.getAddress().getPort(), BASE, key);
                check(new String(line.get("/fleet/about")).contains("name"), "the line works");
                odd[0] = true;
                boolean now = false, later = false;
                try {
                    now = new String(line.get("/fleet/about")).contains("name");
                } catch (java.io.IOException e) {
                    // this one request may be lost
                }
                try {
                    later = new String(line.get("/fleet/about")).contains("name");
                } catch (java.io.IOException e) {
                    // stays false
                }
                known(!now && !later, "after one answer naming a count that cannot be, the line gets no more answers");
            } finally {
                between.stop(0);
            }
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
