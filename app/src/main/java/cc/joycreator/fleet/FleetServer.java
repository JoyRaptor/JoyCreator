package cc.joycreator.fleet;

import androidx.annotation.NonNull;

import cc.joycreator.net.SteadyServer;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The camera phone's little server (REM-fleet). It runs only while "Join as a camera" is on screen and answers only
 * {@link FleetHost}'s addresses. It is separate from Remote, so joining never opens Remote to browsers, and Remote's
 * lower streaming quality never touches the take.
 */
final class FleetServer extends SteadyServer {

    static final int FIRST_PORT = 8096;
    private static final int PORTS = 8, AT_ONCE = 16, QUIET_MS = 10_000;

    private final FleetHost host;

    private FleetServer(int port, @NonNull FleetHost host) {
        super(port, AT_ONCE, "Fleet connection");   // a few and no more, so a crowd cannot starve a take
        this.host = host;
    }

    /** Started on the first free port, or null. */
    static FleetServer start(@NonNull FleetHost host) {
        for (int p = FIRST_PORT; p < FIRST_PORT + PORTS; p++) {
            FleetServer s = new FleetServer(p, host);
            try {
                s.start(QUIET_MS, true);
                return s;
            } catch (Exception e) {
                s.stop();
            }
        }
        return null;
    }

    @Override
    public Response serve(IHTTPSession s) {
        Map<String, String> head = s.getHeaders();
        String uri = s.getUri(), raw = s.getQueryParameterString();
        // A web page in somebody's browser always names its site here; a phone never does. Nothing sends a body.
        String length = head.get("content-length");
        boolean post = Method.POST.equals(s.getMethod());
        if (head.get("origin") != null || head.get("referer") != null || (length != null && !"0".equals(length.trim()))
                || head.get("transfer-encoding") != null || !(post || Method.GET.equals(s.getMethod()))) {
            return reply(new FleetHost.Reply(400, new byte[0]));
        }
        Map<String, String> query = new HashMap<>();
        for (Map.Entry<String, List<String>> e : s.getParameters().entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) query.put(e.getKey(), e.getValue().get(0));
        }
        String what = (post ? "POST " : "GET ") + uri + (raw == null || raw.isEmpty() ? "" : "?" + raw);
        try {
            return reply(host.answer(post, what, uri, query, head.get("x-joy-phone"), System.currentTimeMillis()));
        } catch (RuntimeException e) {
            return reply(new FleetHost.Reply(500, new byte[0]));
        }
    }

    private static Response reply(FleetHost.Reply r) {
        Response out = newFixedLengthResponse(status(r.code), "application/octet-stream",
                new ByteArrayInputStream(r.body), r.body.length);
        out.addHeader("Connection", "close");
        out.addHeader("Cache-Control", "no-store");
        out.addHeader("X-Content-Type-Options", "nosniff");
        return out;
    }

    private static Response.IStatus status(int code) {
        return new Response.IStatus() {
            @Override
            public String getDescription() {
                return code + (code == 200 ? " OK" : " No");
            }

            @Override
            public int getRequestStatus() {
                return code;
            }
        };
    }
}
