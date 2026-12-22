import cc.joycreator.fleet.*;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Two phones over a real socket: the asking side against the answering side, with someone in between. */
final class FleetLineTest {
    static final String BASE = FleetTest.BASE, TAKE = "00000000000000000000000000000aaa";

    interface Ask { void go() throws Exception; }

    static void refused(Ask a, int code, String what) {
        try {
            a.go();
            FleetTest.check(false, what);
        } catch (FleetLine.Refused r) {
            FleetTest.check(r.code == code, what + " (got " + r.code + ")");
        } catch (Exception e) {
            FleetTest.check(false, what + " (" + e + ")");
        }
    }

    static String text(byte[] b) throws Exception { return new String(b, "UTF-8"); }

    static void run() throws Exception {
        byte[] film = new byte[FleetHost.PIECE * 2 + 1234];
        new Random(3).nextBytes(film);
        String[] did = {""};
        FleetGuard guard = new FleetGuard();
        FleetHost.Camera cam = new FleetHost.Camera() {
            public String about() { return "{\"state\":\"idle\"}"; }
            public byte[] look() { return new byte[]{1, 2, 3}; }
            public boolean record(boolean start, String take, String who) { did[0] = (start ? "start " : "stop ") + who; return true; }
            public boolean lens(String id) { return "1".equals(id); }
            public String files(String take, String who) { return who.equals(BASE) ? "[" + film.length + "]" : null; }
            public byte[] piece(String take, int file, int n, String who) {
                long from = (long) n * FleetHost.PIECE;
                if (!who.equals(BASE) || file != 0 || from >= film.length) return null;
                return Arrays.copyOfRange(film, (int) from, (int) Math.min(film.length, from + FleetHost.PIECE));
            }
        };
        FleetHost host = new FleetHost(guard, cam, "cccccccccccccccccccccccccccccccc", "Kitchen phone");
        boolean[] spoil = {false};
        List<String> heard = new ArrayList<>();
        HttpServer web = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        web.createContext("/", x -> {
            Map<String, String> q = new HashMap<>();
            String raw = x.getRequestURI().getRawQuery();
            if (raw != null) for (String kv : raw.split("&")) {
                int i = kv.indexOf('=');
                q.put(kv.substring(0, i), java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
            }
            String what = x.getRequestMethod() + " " + x.getRequestURI().getRawPath() + (raw == null ? "" : "?" + raw);
            FleetHost.Reply r = host.answer("POST".equals(x.getRequestMethod()), what, x.getRequestURI().getPath(), q,
                    x.getRequestHeaders().getFirst("X-Joy-Phone"), System.currentTimeMillis());
            byte[] body = r.body.clone();
            if (r.code == 200) heard.add(new String(body, "ISO-8859-1"));
            if (spoil[0] && r.code == 200) body[body.length - 1] ^= 1;
            x.sendResponseHeaders(r.code, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        web.start();
        try {
            int port = web.getAddress().getPort();
            FleetLine me = new FleetLine("127.0.0.1", port, BASE, null);
            refused(() -> me.meet("Studio phone"), 404, "a shut screen looks like nothing is there");
            guard.setOpen(true);
            FleetLine.Meeting m = me.meet("Studio phone");
            FleetTest.check(m.name.equals("Kitchen phone") && m.number.equals(guard.pending().number), "both ends show the same number over the line");
            refused(() -> me.get("/fleet/about"), 425, "nothing until the owner says Yes");
            guard.answer(guard.pending(), true, System.currentTimeMillis());
            FleetTest.check(text(me.get("/fleet/about")).contains("idle"), "after Yes the phone answers");
            FleetTest.check(Arrays.equals(me.get("/fleet/look"), new byte[]{1, 2, 3}), "its picture arrives");
            boolean clear = false;
            for (String h : heard) if (h.contains("idle")) clear = true;
            FleetTest.check(!clear, "nobody listening on the Wi-Fi can read an answer");
            FleetTest.check(text(me.post("/fleet/record?want=start&take=" + TAKE)).equals("yes") && did[0].equals("start " + BASE), "it starts a take");
            refused(() -> me.post("/fleet/record?want=start&take=../../etc"), 404, "a take's word is only ever a plain id");
            refused(() -> me.get("/fleet/record?want=start&take=" + TAKE), 404, "looking at an address never starts a take");
            java.io.ByteArrayOutputStream got = new java.io.ByteArrayOutputStream();
            for (int n = 0; got.size() < film.length; n++) got.write(me.get("/fleet/piece?take=" + TAKE + "&file=0&n=" + n));
            FleetTest.check(Arrays.equals(got.toByteArray(), film), "a take arrives whole, piece by piece");
            refused(() -> me.get("/fleet/piece?take=" + TAKE + "&file=0&n=3"), 404, "past the end there is nothing");
            spoil[0] = true;
            try {
                me.get("/fleet/look");
                FleetTest.check(false, "a changed picture was taken");
            } catch (IOException e) {
                FleetTest.check(!(e instanceof FleetLine.Refused), "a changed answer is thrown away");
            }
            spoil[0] = false;
            FleetLine again = new FleetLine("127.0.0.1", port, BASE, m.secret);
            FleetTest.check(text(again.get("/fleet/about")).contains("idle"), "after this app starts again it goes on where the count stands");
            FleetLine eve = new FleetLine("127.0.0.1", port, BASE, FleetKey.randomId() + FleetKey.randomId());
            refused(() -> eve.get("/fleet/look"), 401, "a guessed secret opens nothing");
            byte[] sealed = FleetKey.seal(m.secret, "r", "GET /a", 1, new byte[]{9});
            FleetTest.check(FleetKey.unseal(m.secret, "r", "GET /b", 1, sealed) == null
                    && FleetKey.unseal(m.secret, "r", "GET /a", 2, sealed) == null, "an answer to one request cannot stand in for another");
            for (String far : new String[]{"8.8.8.8", "1.2.3.4"}) {
                try {
                    new FleetLine(far, 80, BASE, m.secret).get("/fleet/look");
                    FleetTest.check(false, "went out to " + far);
                } catch (IOException e) {
                    FleetTest.check("not on this Wi-Fi".equals(e.getMessage()), "never talks to the internet");
                }
            }
            guard.setOpen(false);
            refused(() -> again.get("/fleet/look"), 404, "leaving the screen ends it at once");
        } finally {
            web.stop(0);
        }
    }
}
