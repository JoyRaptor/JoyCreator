package cc.joycreator.fleet;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Map;

/**
 * Answers the phones that use this one as a camera (REM-fleet). Every address under /fleet/ comes here, and nothing
 * else does. {@link FleetGuard} decides who; this decides what they get. A joined phone can look, start and stop a
 * take, pick a lens and fetch the takes it asked for. It cannot reach anything else on this phone. Plain Java.
 */
public final class FleetHost {

    /** The phone's camera, as far as a joined phone may use it. */
    public interface Camera {
        /** What a joined phone shows about this one, as JSON. */
        String about();

        /** The picture now as a small JPEG, or null when there is none. */
        byte[] look();

        /** @param take the take's own word, chosen by the phone that asked; the same word again is the same take */
        boolean record(boolean start, String take, String forPhone);

        boolean lens(String id);

        /** The files of a take this phone asked for, as JSON, or null when it is not that phone's take. */
        String files(String take, String forPhone);

        /** Piece number {@code n} of a file, or null past its end or when it is not that phone's take. */
        byte[] piece(String take, int file, int n, String forPhone);
    }

    public static final class Reply {
        public final int code;
        public final byte[] body;

        public Reply(int code, byte[] body) {
            this.code = code;
            this.body = body;
        }
    }

    /** How much of a file crosses in one answer. A dropped Wi-Fi costs one piece, not the take. */
    public static final int PIECE = 512 * 1024;

    private final FleetGuard guard;
    private final Camera camera;
    private final String id, name;

    public FleetHost(FleetGuard guard, Camera camera, String id, String name) {
        this.guard = guard;
        this.camera = camera;
        this.id = id;
        this.name = name;
    }

    /**
     * @param what   the method and the whole address with its query, exactly as asked (it is what was signed)
     * @param uri    the address without the query
     * @param query  the query's words
     * @param pass   the X-Joy-Phone header: "id count signature", or null
     */
    public Reply answer(boolean post, String what, String uri, Map<String, String> query, String pass, long nowMs) {
        if (!guard.isOpen()) return plain(404, "closed");
        guard.tidy(nowMs);
        if (post && "/fleet/ask".equals(uri)) {
            try {
                FleetGuard.Answer a = guard.ask(query.get("id"), query.get("name"), query.get("commit"), nowMs);
                return a == FleetGuard.Answer.OK ? plain(200, id + "\n" + guard.half() + "\n" + name) : refuse(a, null);
            } catch (GeneralSecurityException e) {
                return plain(500, "no keys");
            }
        }
        if (post && "/fleet/show".equals(uri)) {
            FleetGuard.Answer a = guard.show(query.get("id"), query.get("half"), query.get("nonce"));
            return a == FleetGuard.Answer.OK ? plain(200, "ok") : refuse(a, null);
        }
        if (post && "/fleet/no".equals(uri)) {
            FleetGuard.Answer a = guard.refuse(query.get("id"), query.get("commit"));
            return a == FleetGuard.Answer.OK ? plain(200, "ok") : refuse(a, null);
        }
        String[] p = pass == null ? new String[0] : pass.split(" ");
        long count = p.length == 3 ? number(p[1], -1) : -1;
        if (count < 1) return refuse(FleetGuard.Answer.STRANGER, null);
        FleetGuard.Answer a = guard.check(p[0], count, p[2], what);
        if (a != FleetGuard.Answer.OK) return refuse(a, p[0]);

        byte[] body = act(post, uri, query, p[0]);
        if (body == null) return plain(404, "nothing");
        String secret = null;
        for (FleetGuard.Known k : guard.known()) if (k.id.equals(p[0])) secret = k.secret;
        if (secret == null) return refuse(FleetGuard.Answer.STRANGER, null);   // forgotten while it was asking
        return new Reply(200, FleetKey.seal(secret, guard.run, what, count, body));
    }

    private byte[] act(boolean post, String uri, Map<String, String> q, String from) {
        String take = q.get("take");
        if (take != null && !FleetGuard.isId(take)) return null;
        if (post) {
            switch (uri) {
                case "/fleet/record":
                    if (take == null) return null;
                    return yes(camera.record("start".equals(q.get("want")), take, from));
                case "/fleet/lens":
                    return q.get("lens") == null ? null : yes(camera.lens(q.get("lens")));
                default:
                    return null;
            }
        }
        switch (uri) {
            case "/fleet/about":
                return text(camera.about());
            case "/fleet/look":
                return camera.look();
            case "/fleet/files":
                return take == null ? null : text(camera.files(take, from));
            case "/fleet/piece": {
                long file = number(q.get("file"), -1), n = number(q.get("n"), -1);
                if (take == null || file < 0 || file > 9999 || n < 0 || n > Integer.MAX_VALUE) return null;
                return camera.piece(take, (int) file, (int) n, from);
            }
            default:
                return null;
        }
    }

    /** A refusal says why, and where the count stands, so a phone that restarted can go on. Never anything secret. */
    private Reply refuse(FleetGuard.Answer a, String known) {
        switch (a) {
            case CLOSED:
                return plain(404, "closed");
            case BUSY:
                return plain(409, "busy");
            case WAITING:
                return plain(425, "run " + guard.run);      // wait; and where this phone stands, as any phone is told
            case REPLAY:
                return plain(401, "count " + guard.run + " " + guard.high(known));
            case BAD:
                return plain(400, "bad");
            default:
                return plain(401, "run " + guard.run);
        }
    }

    private static byte[] yes(boolean ok) {
        return text(ok ? "yes" : "no");
    }

    private static byte[] text(String s) {
        return s == null ? null : s.getBytes(StandardCharsets.UTF_8);
    }

    private static Reply plain(int code, String s) {
        return new Reply(code, text(s));
    }

    private static long number(String s, long other) {
        if (s == null || !s.matches("\\d{1,15}")) return other;
        return Long.parseLong(s);
    }
}
