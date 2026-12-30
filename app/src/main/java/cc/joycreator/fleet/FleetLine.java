package cc.joycreator.fleet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

/**
 * This phone's line to one camera phone (REM-fleet): the meeting, then signed requests with locked answers. It talks
 * over a plain socket, so the app as a whole still may not use unprotected web addresses. Plain Java, blocking: call
 * it off the main thread.
 */
public final class FleetLine {

    /** The other phone answered, and the answer was no. */
    public static final class Refused extends IOException {
        public final int code;

        Refused(int code, String why) {
            super(why);
            this.code = code;
        }

        /** The other phone does not know this one (any more): it has to be asked again. */
        public boolean stranger() {
            return code == 401;
        }

        public boolean waiting() {
            return code == 425;
        }
    }

    private static final int MAX_ANSWER = 4 * 1024 * 1024;

    public final String host;
    public final int port;
    private final String myId;
    private volatile String secret, run = "", asked;
    private long count;

    public FleetLine(String host, int port, String myId, String secret) {
        this.host = host;
        this.port = port;
        this.myId = myId;
        this.secret = secret;
    }

    /** What came of asking a camera phone to join. */
    public static final class Meeting {
        /** The camera phone's id and name, the number both screens show, and the secret once both owners said Yes. */
        public final String id, name, number, secret;

        Meeting(String id, String name, String number, String secret) {
            this.id = id;
            this.name = name;
            this.number = number;
            this.secret = secret;
        }
    }

    /** Ask to use that phone as a camera. It then shows its owner the same number. */
    public Meeting meet(String myName) throws IOException {
        try {
            FleetKey mine = new FleetKey();
            asked = FleetKey.commit(mine.half, mine.nonce);
            String[] a = new String(send("POST", "/fleet/ask?id=" + myId + "&name=" + enc(myName) + "&commit=" + asked, null),
                    StandardCharsets.UTF_8).split("\n", 3);
            if (a.length != 3 || !FleetGuard.isId(a[0])) throw new IOException("not a Joy Creator phone");
            String made = mine.secret(a[1], mine.half, a[1]);
            send("POST", "/fleet/show?id=" + myId + "&half=" + mine.half + "&nonce=" + mine.nonce, null);
            secret = made;
            return new Meeting(a[0], FleetGuard.cleanName(a[2]), FleetKey.number(mine.half, mine.nonce, a[1]), made);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("keys", e);
        }
    }

    /**
     * Whether the other phone's owner seems to have answered. Nothing of the secret is in the question, so the answer is
     * only a hint about when to ask properly, and never says which answer it was.
     */
    boolean answered() throws IOException {
        try {
            send("GET", "/fleet/about", myId + " 1 -");
            return true;
        } catch (Refused r) {
            if (r.waiting()) return false;
            if (r.stranger()) return true;
            throw r;
        }
    }

    /** This phone's owner said No, or left: the other phone need not ask any longer. An earlier version ignores it. */
    void refuse() {
        try {
            send("POST", "/fleet/no?id=" + myId + "&commit=" + asked, null);
        } catch (IOException e) {
            // it gives up by itself when the minute is over
        }
    }

    public byte[] get(String address) throws IOException {
        return ask("GET", address);
    }

    public byte[] post(String address) throws IOException {
        return ask("POST", address);
    }

    private byte[] ask(String method, String address) throws IOException {
        for (int tries = 0; ; tries++) {
            String what = method + " " + address, key = secret, word = run;
            if (key == null) throw new Refused(401, "not joined");
            long n = next();
            try {
                byte[] open = FleetKey.unseal(key, word, what, n,
                        send(method, address, myId + " " + n + " " + FleetKey.sign(key, word, what, n)));
                if (open == null) throw new IOException("the answer is not from that phone");
                return open;
            } catch (Refused r) {
                // Its server started again (a new run) and this app did too (the count): learn each once, no more. Told to
                // wait, it learns the run the same way: a phone that was kept goes on while a new question in its name is up.
                if (tries > 1 || (r.code != 401 && r.code != 425) || !learn(r.getMessage(), word)) throw r;
            }
        }
    }

    private synchronized long next() {
        return ++count;
    }

    private synchronized boolean learn(String said, String tried) {
        String[] w = said == null ? new String[0] : said.split(" ");
        if (w.length == 2 && "run".equals(w[0]) && FleetGuard.isId(w[1]) && !w[1].equals(tried)) {
            if (!run.equals(w[1])) count = 0;
            run = w[1];
            return true;
        }
        if (w.length == 3 && "count".equals(w[0]) && w[1].equals(tried) && w[2].matches("\\d{1,15}")) {
            count = Math.max(count, Long.parseLong(w[2]));
            return true;
        }
        return false;
    }

    private byte[] send(String method, String address, String pass) throws IOException {
        InetAddress to = InetAddress.getByName(host);
        if (!(to instanceof Inet4Address) || !(to.isSiteLocalAddress() || to.isLoopbackAddress() || to.isLinkLocalAddress())) {
            throw new IOException("not on this Wi-Fi");      // nothing of this ever goes over the internet
        }
        try (Socket s = new Socket()) {
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(to, port), 3000);
            s.setSoTimeout(8000);
            String head = method + " " + address + " HTTP/1.1\r\nHost: " + to.getHostAddress() + ":" + port
                    + "\r\nConnection: close\r\nContent-Length: 0\r\n"
                    + (pass == null ? "" : "X-Joy-Phone: " + pass + "\r\n") + "\r\n";
            s.getOutputStream().write(head.getBytes(StandardCharsets.UTF_8));
            s.getOutputStream().flush();
            return read(s.getInputStream());
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        java.io.BufferedInputStream b = new java.io.BufferedInputStream(in, 64 * 1024);
        String[] first = line(b).split(" ");
        if (first.length < 2 || !first[1].matches("\\d{3}")) throw new IOException("not an answer");
        int code = Integer.parseInt(first[1]);
        long length = -1;
        for (String h; !(h = line(b)).isEmpty(); ) {
            int c = h.indexOf(':');
            if (c > 0 && "content-length".equalsIgnoreCase(h.substring(0, c).trim())) {
                String v = h.substring(c + 1).trim();
                if (v.matches("\\d{1,9}")) length = Long.parseLong(v);
            }
        }
        if (length < 0 || length > MAX_ANSWER) throw new IOException("answer too long");
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
        byte[] buf = new byte[64 * 1024];
        while (out.size() < length) {
            int n = b.read(buf, 0, (int) Math.min(buf.length, length - out.size()));
            if (n < 0) throw new IOException("cut short");
            out.write(buf, 0, n);
        }
        if (code != 200) throw new Refused(code, new String(out.toByteArray(), StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0 || s.length() > 4096) throw new IOException("cut short");
            if (c != '\r') s.append((char) c);
        }
        return s.toString();
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s == null ? "" : s, "UTF-8");
    }
}
