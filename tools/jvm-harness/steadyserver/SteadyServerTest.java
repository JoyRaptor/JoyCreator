import cc.joycreator.net.SteadyServer;
import fi.iki.elonen.NanoHTTPD;

import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Rude visitors against the real server on this machine: 127.0.0.2 is the crowd, 127.0.0.1 the owner's browser. */
public class SteadyServerTest {
    static int bad = 0, n = 0;
    static final AtomicInteger served = new AtomicInteger();
    static final int PLACES = 8;
    static int port;
    static final String BIG = new String(new char[8_000_000]).replace('\0', 'x');

    static void ok(String what, boolean good) {
        n++;
        if (!good) { bad++; System.out.println("  FAIL " + what); }
    }

    static Socket dial(String from) throws Exception {
        Socket s = new Socket();
        s.setReceiveBufferSize(4096);
        s.bind(new InetSocketAddress(InetAddress.getByName(from), 0));
        s.connect(new InetSocketAddress("127.0.0.1", port), 3000);
        s.setSoTimeout(3000);
        return s;
    }

    static boolean answers(String from) {
        try (Socket s = dial(from)) {
            s.getOutputStream().write("GET /small HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n".getBytes());
            byte[] b = new byte[64];
            int got = s.getInputStream().read(b);
            return got > 12 && new String(b, 0, got).startsWith("HTTP/1.1 200");
        } catch (Exception e) {
            return false;
        }
    }

    static long threads() {
        return Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().equals("steady")).count();
    }

    public static void main(String[] a) throws Exception {
        SteadyServer s = new SteadyServer(0, PLACES, "steady") {
            @Override
            public Response serve(IHTTPSession q) {
                served.incrementAndGet();
                if (q.getUri().equals("/json")) return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json", "{}");
                String body = q.getUri().equals("/big") ? BIG : "hello";
                return NanoHTTPD.newFixedLengthResponse(body);
            }
        };
        s.start(60_000, true);
        port = s.getListeningPort();
        ok("an ordinary visitor is answered", answers("127.0.0.1"));

        // Two requests on one connection still work.
        try (Socket k = dial("127.0.0.1")) {
            InputStream in = k.getInputStream();
            byte[] b = new byte[4096];
            for (int i = 0; i < 2; i++) {
                k.getOutputStream().write("GET /small HTTP/1.1\r\nHost: x\r\n\r\n".getBytes());
                Thread.sleep(200);
                int got = in.read(b);
                ok("request " + (i + 1) + " on one connection", got > 0 && new String(b, 0, got).contains("200 OK"));
            }
        }

        // A strict visitor turns away an answer whose length is missing or said twice (seen with a real phone, 12-23).
        try (Socket k = dial("127.0.0.1")) {
            k.getOutputStream().write("GET /json HTTP/1.1\r\nHost: x\r\nAccept-Encoding: gzip\r\nConnection: close\r\n\r\n".getBytes());
            String all = new String(k.getInputStream().readAllBytes(), "ISO-8859-1").toLowerCase();
            ok("the length is said exactly once: " + all.split("\r\n\r\n")[0].replace("\r\n", " | "), all.split("content-length:", -1).length == 2);
            ok("and the answer is as it was written", all.endsWith("\r\n\r\n{}"));
        }

        // Half a request, then nothing more, while still listening.
        served.set(0);
        try (Socket h = dial("127.0.0.2")) {
            h.getOutputStream().write("GET /".getBytes());
            h.shutdownOutput();
            long until = System.currentTimeMillis() + 1000;
            byte[] b = new byte[65536];
            try {
                while (System.currentTimeMillis() < until && h.getInputStream().read(b) >= 0) { }
            } catch (Exception ignored) { }
        }
        ok("half a request is not answered over and over (" + served.get() + ")", served.get() <= 1);

        // A crowd that asks for something big and never reads it.
        for (int i = 0; i < 50 && threads() > 0; i++) Thread.sleep(100);        // every place is free when the crowd comes
        List<Socket> crowd = new ArrayList<>();
        for (int i = 0; i < PLACES * 4; i++) {
            Socket c = dial("127.0.0.2");
            crowd.add(c);
            try {
                c.getOutputStream().write("GET /big HTTP/1.1\r\nHost: x\r\n\r\n".getBytes());
            } catch (Exception turnedAway) { }
        }
        Thread.sleep(700);
        for (int i = 0; i < 30 && threads() > PLACES; i++) Thread.sleep(100);   // the ones let go are on their way out
        ok("the crowd holds no more than its places (" + threads() + ")", threads() <= PLACES);
        ok("somebody else still gets in", answers("127.0.0.1"));
        ok("and so does the crowd's own machine", answers("127.0.0.2"));

        // The owner's open connection outlives another crowd.
        try (Socket mine = dial("127.0.0.1")) {
            boolean kept;
            try {
                mine.getOutputStream().write("GET /sm".getBytes());
                Thread.sleep(200);
                for (int i = 0; i < PLACES * 4; i++) crowd.add(dial("127.0.0.2"));
                Thread.sleep(500);
                mine.getOutputStream().write("all HTTP/1.1\r\nHost: x\r\n\r\n".getBytes());
                kept = mine.getInputStream().read(new byte[64]) > 0;
            } catch (Exception e) {
                kept = false;
            }
            ok("a crowd never closes another machine's connection", kept);
        }
        for (Socket c : crowd) c.close();
        s.stop();
        Thread.sleep(300);
        ok("stopping lets everyone go (" + threads() + ")", threads() == 0);
        System.out.println((bad == 0 ? "PASS" : "FAIL") + " SteadyServerTest " + (n - bad) + "/" + n);
        System.exit(bad == 0 ? 0 : 1);
    }
}
