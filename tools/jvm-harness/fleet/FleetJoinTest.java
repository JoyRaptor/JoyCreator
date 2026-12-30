import cc.joycreator.fleet.*;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Adding a phone: both owners confirm the number, in either order, and until both have, nothing is kept or used. */
final class FleetJoinTest {
    static final String BASE = FleetTest.BASE, CAM = "cccccccccccccccccccccccccccccccc";

    static void check(boolean ok, String what) { FleetTest.check(ok, what); }

    /** The phone that joins as a camera, on a real socket. */
    static final class Cam implements AutoCloseable {
        FleetGuard guard;
        FleetHost host;
        /** An earlier version of the app: it does not know the refusal. */
        boolean old;
        /** What it says about itself once joined; changed by a test. */
        volatile String name;
        /** How far this phone's clock has moved on. */
        volatile long later;
        final List<String> all = new ArrayList<>();
        int signed, refusals;
        /** The Wi-Fi drops the next good answer about itself. */
        volatile boolean lose;
        final HttpServer web;

        Cam(String name) throws Exception {
            be(name);
            web = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            web.createContext("/", x -> {
                Map<String, String> q = new HashMap<>();
                String raw = x.getRequestURI().getRawQuery(), path = x.getRequestURI().getPath();
                if (raw != null) for (String kv : raw.split("&")) {
                    int i = kv.indexOf('=');
                    q.put(kv.substring(0, i), java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
                }
                String pass = x.getRequestHeaders().getFirst("X-Joy-Phone"), way = x.getRequestMethod() + " " + path;
                synchronized (this) {
                    all.add(way);
                    if (pass != null && pass.matches(".* [0-9a-f]{64}")) signed++;
                    if (path.equals("/fleet/no")) refusals++;
                }
                FleetHost.Reply r = old && path.equals("/fleet/no") ? new FleetHost.Reply(401, ("run " + guard.run).getBytes("UTF-8"))
                        : host.answer("POST".equals(x.getRequestMethod()), way + (raw == null ? "" : "?" + raw), path, q, pass, now());
                if (lose && r.code == 200 && path.equals("/fleet/about")) {
                    lose = false;
                    x.close();
                    return;
                }
                x.sendResponseHeaders(r.code, r.body.length);
                x.getResponseBody().write(r.body);
                x.close();
            });
            web.start();
        }

        long now() { return System.currentTimeMillis() + later; }

        /** The phone at this address is now this one: a new door, nobody known. */
        void be(String called) {
            name = called;
            guard = new FleetGuard();
            guard.setOpen(true);
            host = new FleetHost(guard, new FleetHost.Camera() {
                public String about() { return "{\"name\":\"" + name + "\"}"; }
                public byte[] look() { return new byte[]{1}; }
                public boolean record(boolean start, String take, String who) { return true; }
                public boolean lens(String id) { return true; }
                public String files(String take, String who) { return null; }
                public byte[] piece(String take, int file, int n, String who) { return null; }
            }, CAM, called);
        }

        int port() { return web.getAddress().getPort(); }

        boolean answer(boolean yes) { return guard.answer(guard.pending(), yes, now()) != null; }

        @Override
        public void close() { web.stop(0); }
    }

    /** The asking phone. Its time moves only when the test says so, one look at a time. */
    static final class Asker implements FleetJoin.Told {
        final Semaphore asleep = new Semaphore(0), go = new Semaphore(0);
        final LinkedBlockingQueue<Runnable> screen = new LinkedBlockingQueue<>();
        final List<String> kept = new ArrayList<>(), said = new ArrayList<>();
        /** The cameras this phone has; three and itself make four. */
        final List<String> cams = java.util.Collections.synchronizedList(new ArrayList<>());
        final FleetJoin join;
        FleetJoin question;
        String secret;
        volatile boolean ended;
        volatile long now;

        Asker(int port) {
            Executor worker = r -> {
                Thread t = new Thread(() -> {
                    r.run();
                    ended = true;
                    asleep.release();
                });
                t.setDaemon(true);
                t.start();
            };
            join = new FleetJoin(new FleetLine("127.0.0.1", port, BASE, null), "Studio phone", new FleetJoin.Clock() {
                public long now() { return now; }
                public void sleep(long ms) {
                    asleep.release();
                    go.acquireUninterruptibly();
                    now += ms;
                }
            }, worker, screen::add, b -> new String(b).replaceAll(".*\"name\":\"(.*?)\".*", "$1"), new FleetJoin.Keep() {
                public boolean room(String id) { return FleetJoin.room(cams, id, 3); }
                public boolean keep(String id, String name, String sec, String host, int p) {
                    if (!room(id)) return false;
                    if (!cams.contains(id)) cams.add(id);
                    kept.add(id + " " + name + " " + host + ":" + p);
                    secret = sec;
                    return true;
                }
            }, this);
        }

        Asker begin() throws Exception {
            join.start();
            rest();
            return this;
        }

        void look() throws Exception { looks(1); }

        void looks(int n) throws Exception {
            for (int i = 0; i < n && !ended; i++) {
                go.release();
                rest();
            }
        }

        private void rest() throws Exception {
            if (!asleep.tryAcquire(20, TimeUnit.SECONDS)) throw new Exception("the asking phone hangs");
            for (Runnable r; (r = screen.poll()) != null; ) r.run();
        }

        public void onNumber(FleetJoin j) { question = j; said.add("number"); }
        public void onJoined(String name) { said.add("joined " + name); }
        public void onNot(String why) { said.add("not " + why); }

        boolean nothing() { return kept.isEmpty() && !said.toString().contains("joined"); }
    }

    static void run() throws Exception {
        inEitherOrder();
        differentNumbers();
        changedMeanwhile();
        sameAnswerAgain();
        oldNo();
        endedWithoutYes();
        cameraForgets();
        lastAnswerLost();
        fourIsTheMost();
        earlierVersions();
    }

    static void inEitherOrder() throws Exception {
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            check(me.question != null && me.question.number().equals(cam.guard.pending().number)
                    && me.question.name().equals("Kitchen phone"), "the question is there as soon as the number is");
            cam.answer(true);
            me.looks(5);
            check(me.nothing(), "only the other phone said yes: nothing is kept");
            check(cam.signed == 0, "and nothing went out with the secret, got " + cam.all);
            check(cam.guard.known().isEmpty(), "nor does the other phone keep this one yet");
            check(me.join.yes(), "then this phone's yes counts");
            me.look();
            check(me.kept.equals(List.of(CAM + " Kitchen phone 127.0.0.1:" + cam.port())), "both said yes: the camera shown is kept, got " + me.kept);
            check(cam.guard.known().size() == 1 && cam.guard.known().get(0).secret.equals(me.secret), "and the other phone keeps this one");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            check(me.join.yes(), "this phone may answer first");
            me.looks(5);
            check(me.nothing() && cam.signed == 0, "only this phone said yes: nothing is kept, nothing went out with the secret");
            cam.answer(true);
            me.look();
            check(me.kept.size() == 1 && me.said.contains("joined Kitchen phone"), "the other phone's yes completes it");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            me.join.yes();
            cam.answer(false);
            me.look();
            check(me.nothing() && me.said.contains("not no") && cam.guard.known().isEmpty(), "the other phone's No is heard, got " + me.said);
        }
    }

    /** The two screens show different numbers: this phone reached another one than the one its owner looks at. */
    static void differentNumbers() throws Exception {
        try (Cam real = new Cam("Kitchen phone"); Cam other = new Cam("Kitchen phone")) {
            Asker me = null;
            for (int i = 0; i < 5; i++) {
                me = new Asker(other.port()).begin();
                new FleetLine("127.0.0.1", real.port(), BASE, null).meet("Studio phone");
                if (!real.guard.pending().number.equals(me.question.number())) break;
            }
            check(!real.guard.pending().number.equals(me.question.number()), "the two phones show different numbers");
            other.answer(true);
            me.looks(5);
            check(me.nothing() && other.signed == 0, "different numbers, one yes: nothing is kept or sent with the secret");
            me.join.stop();
            me.looks(5);
            check(me.nothing() && other.signed == 0, "nor after No");
        }
    }

    static void changedMeanwhile() throws Exception {
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            cam.answer(true);
            cam.name = "Hall phone";
            me.join.yes();
            me.looks(3);
            check(me.nothing() && me.ended, "the phone has another name than the one shown: the try ends, nothing is kept, got " + me.kept);
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            cam.be("Kitchen phone");                                // same name and address, another key
            me.join.yes();
            me.looks(3);
            check(me.nothing() && me.ended && cam.guard.known().isEmpty(), "another phone at that address: the try ends, nothing is kept");
        }
        try (Cam cam = new Cam("Kitchen phone"); Cam next = new Cam("Hall phone")) {
            Asker first = new Asker(cam.port()).begin();
            cam.answer(true);
            first.join.stop();
            Asker second = new Asker(next.port()).begin();
            next.answer(true);
            check(!first.join.yes(), "a yes to the question before is not taken");
            first.looks(3);
            second.looks(3);
            check(first.nothing() && second.nothing(), "and does not count for the new one");
        }
        try (Cam cam = new Cam("Kitchen phone")) {                  // the camera's side: the asking phone begins again
            new Asker(cam.port()).begin();
            FleetGuard.Ask shown = cam.guard.pending();
            new Asker(cam.port()).begin();
            check(cam.guard.answer(shown, true, cam.now()) == null && cam.guard.known().isEmpty(), "there too a yes is only for the number shown");
        }
    }

    static void sameAnswerAgain() throws Exception {
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            boolean one = me.join.yes(), two = me.join.yes();
            cam.answer(true);
            me.looks(3);
            check(one && !two, "a double tap is one yes");
            check(me.kept.size() == 1 && me.said.toString().equals("[number, joined Kitchen phone]"), "and joins once, got " + me.said);
            check(!me.join.yes() && me.kept.size() == 1, "a yes after joining does nothing");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            cam.answer(true);
            me.join.stop();
            check(!me.join.yes(), "a yes after No is not taken");
            me.looks(3);
            check(me.nothing() && cam.guard.known().isEmpty(), "and keeps nothing");
        }
    }

    /** A No that arrives late, or again, is about its own try and no other. */
    static void oldNo() throws Exception {
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker first = new Asker(cam.port()).begin();
            Asker second = new Asker(cam.port()).begin();
            first.join.stop();
            first.looks(3);
            check(cam.refusals == 1 && cam.guard.pending() != null, "a No to the try before leaves the new question up");
            cam.answer(true);
            Asker third = new Asker(cam.port());
            check(cam.guard.refuse(BASE, "0".repeat(64)) != FleetGuard.Answer.OK && cam.guard.waitsForOther(), "nor does it undo a yes to the new one");
            second.join.yes();
            second.look();
            check(second.kept.size() == 1 && third.nothing(), "which goes on to join");
        }
    }

    static void endedWithoutYes() throws Exception {
        for (boolean theirs : new boolean[]{false, true}) {
            String when = theirs ? " (the other phone had said yes)" : " (the other phone had not answered)";
            try (Cam cam = new Cam("Kitchen phone")) {            // No, and leaving the sheet, are the same call
                Asker me = new Asker(cam.port()).begin();
                if (theirs) cam.answer(true);
                int before = cam.all.size();
                me.join.stop();
                me.looks(5);
                check(me.nothing() && me.ended, "No or leaving keeps nothing" + when);
                check(cam.all.subList(before, cam.all.size()).equals(List.of("POST /fleet/no")), "and sends only the refusal, got "
                        + cam.all.subList(before, cam.all.size()) + when);
                check(cam.guard.pending() == null && cam.guard.known().isEmpty(), "the other phone stops asking and keeps nothing" + when);
            }
            try (Cam cam = new Cam("Kitchen phone")) {
                Asker me = new Asker(cam.port()).begin();
                if (theirs) cam.answer(true);
                me.looks(200);
                check(me.nothing() && me.ended && me.said.toString().contains("not "), "time running out keeps nothing" + when + ", got " + me.said);
                check(!me.join.yes(), "a yes after that is not taken" + when);
                check(cam.signed == 0 && cam.refusals == 1 && cam.guard.known().isEmpty(), "and only the refusal went out" + when);
            }
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            me.join.yes();
            me.looks(200);
            check(me.nothing() && me.said.contains("not late") && cam.signed == 0 && cam.refusals == 1,
                    "yes here, silence there: time runs out, nothing is kept, got " + me.said + " signed " + cam.signed);
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            me.now += 60_000L;
            check(!me.join.yes(), "a yes when the time is up is not taken");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port());
            me.join.stop();
            me.begin();
            me.looks(5);
            check(me.said.isEmpty() && me.kept.isEmpty() && cam.guard.pending() == null, "left before the number came: no question stays up there");
        }
    }

    static boolean opens(Cam cam, String secret) {
        try {
            return new String(new FleetLine("127.0.0.1", cam.port(), BASE, secret).get("/fleet/about")).contains("name");
        } catch (IOException e) {
            return false;
        }
    }

    /** The camera's owner said yes and the asking phone never came: that yes is for this try and this minute only. */
    static void cameraForgets() throws Exception {
        try (Cam cam = new Cam("Kitchen phone")) {
            FleetLine.Meeting m = new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            cam.answer(true);
            cam.later = 61_000L;
            check(!opens(cam, m.secret) && cam.guard.known().isEmpty(), "a first request after the time is refused, and nothing is kept");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            FleetLine.Meeting m = new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            cam.later = 61_000L;
            check(!cam.answer(true) && !opens(cam, m.secret), "a yes after the time lets nobody in");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            FleetLine.Meeting m = new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            cam.answer(true);
            new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            cam.answer(false);
            check(!opens(cam, m.secret) && cam.guard.known().isEmpty(), "a yes to the try before does not outlive the next one");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            cam.answer(true);
            FleetLineTest.refused(() -> new FleetLine("127.0.0.1", cam.port(), FleetTest.EVE, null).meet("Eve"), 409,
                    "while it waits for the first request another phone cannot push in");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            FleetLine.Meeting m = new FleetLine("127.0.0.1", cam.port(), BASE, null).meet("Studio phone");
            cam.answer(true);
            cam.guard.setOpen(false);
            cam.guard.setOpen(true);
            check(!opens(cam, m.secret) && cam.guard.known().isEmpty(), "leaving the camera's screen forgets it too");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            String key = "ab".repeat(32);
            cam.guard.setKnown(List.of(new FleetGuard.Known(BASE, "Studio phone", key)));
            Asker me = new Asker(cam.port()).begin();
            cam.answer(true);
            me.join.stop();
            me.looks(3);
            check(opens(cam, key), "a phone that had joined stays joined when a new try ends in No");
        }
    }

    /** The camera has kept this phone, and the word of it never arrives. */
    static void lastAnswerLost() throws Exception {
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            cam.answer(true);
            me.join.yes();
            cam.lose = true;
            me.look();
            check(me.nothing() && me.said.contains("not away") && cam.guard.known().size() == 1, "the last answer is lost: kept there, not here, got " + me.said);
            String before = cam.guard.known().get(0).secret;
            Asker again = new Asker(cam.port()).begin();
            cam.answer(true);
            again.join.yes();
            again.look();
            check(again.kept.size() == 1 && cam.guard.known().size() == 1 && cam.guard.known().get(0).secret.equals(again.secret),
                    "asking again joins, in place of the entry before");
            check(!opens(cam, before) && opens(cam, again.secret), "and only the new secret opens it");
            cam.guard.setOpen(false);
            check(cam.guard.takeFresh() && cam.guard.known().size() == 1, "kept in the last moment before leaving, it is still there to store");
        }
    }

    static void fourIsTheMost() throws Exception {
        List<String> three = List.of("1".repeat(32), "2".repeat(32), "3".repeat(32));
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port());
            me.cams.addAll(three);
            me.begin();
            check(me.said.equals(List.of("not full")), "a fifth phone: said before anybody compares numbers, got " + me.said);
            cam.answer(true);
            me.join.yes();
            me.looks(3);
            check(me.nothing() && cam.signed == 0 && cam.refusals == 1 && cam.guard.pending() == null && !cam.guard.waitsForOther()
                    && cam.guard.known().isEmpty(), "and it leaves nothing on that phone");
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port()).begin();
            cam.answer(true);
            me.join.yes();
            me.cams.addAll(three);
            me.looks(3);
            check(me.nothing() && me.said.contains("not full") && cam.signed == 0 && cam.refusals == 1 && cam.guard.known().isEmpty(),
                    "the last place went after the number was shown: nothing stays on that phone, got " + me.said);
        }
        try (Cam cam = new Cam("Kitchen phone")) {
            Asker me = new Asker(cam.port());
            me.cams.addAll(List.of(CAM, three.get(0), three.get(1)));
            me.begin();
            cam.answer(true);
            me.join.yes();
            me.looks(3);
            check(me.kept.size() == 1 && me.cams.size() == 3 && cam.guard.known().size() == 1, "one of the four is added again in its own place, got " + me.said);
        }
    }

    static void earlierVersions() throws Exception {
        try (Cam cam = new Cam("Kitchen phone")) {
            cam.old = true;
            Asker me = new Asker(cam.port()).begin();
            cam.answer(true);
            me.join.yes();
            me.look();
            check(me.kept.size() == 1, "an earlier version as the camera still joins");
            Asker no = new Asker(cam.port()).begin();
            no.join.stop();
            no.looks(5);
            check(no.nothing() && no.ended, "and a No to it ends quietly");
        }
        try (Cam cam = new Cam("Kitchen phone")) {                // an earlier version asks: it looks at once, signed
            FleetLine then = new FleetLine("127.0.0.1", cam.port(), BASE, null);
            then.meet("Studio phone");
            FleetLineTest.refused(() -> then.get("/fleet/about"), 425, "an earlier version waits for this phone's yes");
            check(cam.guard.known().isEmpty(), "and is not kept before it");
            cam.answer(true);
            then.get("/fleet/about");
            check(cam.guard.known().size() == 1, "after this phone's yes an earlier version is in");
        }
    }
}
