package cc.joycreator.remote;

import android.content.Context;
import android.os.SystemClock;

import com.fadcam.FLog;
import com.fadcam.streaming.RemoteAuthManager;
import com.fadcam.streaming.RemoteGate;
import com.fadcam.streaming.RemoteLens;
import com.fadcam.streaming.RemoteLensReader;
import com.fadcam.streaming.RemoteLogin;
import com.fadcam.streaming.RemoteStreamManager;
import com.fadcam.streaming.model.SessionToken;
import com.fadcam.ui.capture.LensRule;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import cc.joycreator.net.SteadyServer;

/**
 * The Remote page's server on this phone. Every request meets {@link RemoteGate} first; past it there is the page and
 * its files, the way in, the live picture ({@link LivePieces}), the status and the controls ({@link RemoteControls}).
 * Nothing here can turn on Trust this Wi-Fi: that is the phone's alone.
 */
public final class RemoteHttpServer extends SteadyServer {

    private static final String TAG = "RemoteHttpServer";
    private static final String COOKIE = "jc_remote";
    private static final int SIGNED_IN_S = 30 * 24 * 60 * 60;

    /** The page may only use what this phone serves: no script, picture or request from anywhere else. */
    private static final String PAGE_RULES = "default-src 'self'; media-src 'self' blob:; img-src 'self' data:; "
            + "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    private final Context app;
    private final RemoteStreamManager live = RemoteStreamManager.getInstance();
    private final RemoteAuthManager auth;
    private final RemoteControls controls;
    private final RemoteRing ring;
    private final Runnable onRing;

    /** @param onRing called, on any thread, when the ring starts or stops */
    public RemoteHttpServer(Context c, int port, RemoteRing ring, Runnable onRing) {
        super(port, 64, "Remote connection");
        app = c.getApplicationContext();
        auth = RemoteAuthManager.getInstance(app);
        controls = new RemoteControls(app);
        this.ring = ring;
        this.onRing = onRing;
    }

    /** Every answer, refusals included, leaves with the same guard rails. */
    @Override
    public Response serve(IHTTPSession session) {
        Response r;
        try {
            r = answer(session);
        } catch (JSONException e) {
            r = say(Response.Status.BAD_REQUEST, "bad");
        } catch (Exception e) {
            FLog.w(TAG, session.getUri() + ": " + e);
            r = say(Response.Status.INTERNAL_ERROR, "error");
        }
        r.addHeader("X-Frame-Options", "DENY");                      // no other page may wrap this one
        r.addHeader("X-Content-Type-Options", "nosniff");
        r.addHeader("Referrer-Policy", "no-referrer");
        r.addHeader("Content-Security-Policy", PAGE_RULES);
        r.addHeader("Cross-Origin-Resource-Policy", "same-origin");  // nor show the picture inside itself
        // A body a route did not read would be taken for the start of the next request on the same connection.
        if (!Method.GET.equals(session.getMethod())) r.addHeader("connection", "close");
        return r;
    }

    private Response answer(IHTTPSession session) throws Exception {
        String uri = session.getUri(), from = session.getRemoteIpAddress();
        Method method = session.getMethod();
        boolean post = Method.POST.equals(method);
        if (!post && !Method.GET.equals(method)) return say(Response.Status.METHOD_NOT_ALLOWED, "method");

        // THE LOCK. Every route but the page itself, its files and the way in is closed without a valid session.
        Map<String, String> head = session.getHeaders();
        RemoteGate.Verdict verdict = RemoteGate.check(post, uri, head.get("host"), head.get("origin"),
                head.get("content-length"), signedIn(session), auth.trustsRequestFrom(from));
        if (verdict != RemoteGate.Verdict.OK) {
            return refuse(verdict);
        }
        return post ? act(uri, body(session), session, from) : show(uri, session, from);
    }

    // ---- looking ----

    private Response show(String uri, IHTTPSession session, String from) throws Exception {
        switch (uri) {
            case "/":
                return file("/index.html");
            case "/auth/check": {
                boolean in = signedIn(session), trusted = auth.trustsRequestFrom(from);
                return json(Response.Status.OK, new JSONObject().put("authenticated", in || trusted).put("tokenValid", in)
                        .put("trusted", trusted).put("hasPassword", auth.hasPassword())
                        .put("passwordReset", auth.needsPasswordReset()).toString());
            }
            case "/live.m3u8": {
                live.watched();
                String list = live.pieces.list();
                return list == null ? say(Response.Status.SERVICE_UNAVAILABLE, "no picture yet")
                        : bytes(Response.Status.OK, "application/vnd.apple.mpegurl", list.getBytes(StandardCharsets.UTF_8));
            }
            case "/init.mp4":
                return picture(live.pieces.header(), from);
            case "/status":
                return json(Response.Status.OK, RemoteStatus.json(app));
            case "/camera/list": {
                List<LensRule.Lens> row = RemoteLensReader.row(app);
                return json(Response.Status.OK, RemoteLens.toJson(RemoteLensReader.read(app, row),
                        RemoteLensReader.activeId(app, row)));
            }
            default:
                if (uri.matches("/seg-\\d{1,9}\\.m4s")) {
                    LivePieces.Piece p = live.pieces.piece(Integer.parseInt(uri.substring(5, uri.length() - 4)));
                    return picture(p == null ? null : p.data, from);
                }
                return uri.startsWith("/css/") || uri.startsWith("/js/") || uri.startsWith("/assets/") ? file(uri) : missing();
        }
    }

    private Response picture(byte[] data, String from) {
        if (data == null) return missing();
        live.watchers.gave(from, data.length, SystemClock.elapsedRealtime());
        return bytes(Response.Status.OK, "video/mp4", data);
    }

    // ---- doing ----

    private Response act(String uri, JSONObject body, IHTTPSession session, String from) throws Exception {
        switch (uri) {
            case "/auth/login":
                return signIn(body, session, from);
            case "/auth/logout": {
                String key = key(session);
                if (key != null) auth.revokeSession(key);
                return cookie(say(Response.Status.OK, "out"), "", 0);
            }
            case "/auth/changePassword":
                return password(body, from);
            case "/recording/toggle":
                return json(Response.Status.OK, new JSONObject().put("status", "success")
                        .put("action", controls.record(body.has("want") ? body.getString("want") : null)).toString());
            case "/recording/pause":
            case "/recording/resume":
                return controls.pause(uri.endsWith("pause")) ? done() : say(Response.Status.CONFLICT, "nothing to do");
            case "/torch/toggle":
                controls.torch();
                return done();
            case "/camera/switch": {
                String no = controls.lens(body.optString("id"));
                return no == null ? done() : say("no-such-lens".equals(no) ? Response.Status.NOT_FOUND : Response.Status.CONFLICT, no);
            }
            case "/config/zoom":
                return json(Response.Status.OK, new JSONObject().put("status", "success")
                        .put("ratio", controls.zoom(body.getDouble("ratio"))).toString());
            case "/config/streamQuality":
                return controls.quality(body.optString("quality")) ? done() : say(Response.Status.BAD_REQUEST, "bad");
            case "/alarm/ring": {
                boolean rings = ring.start();
                onRing.run();
                return rings ? done() : say(Response.Status.INTERNAL_ERROR, "error");
            }
            case "/alarm/stop":
                ring.stop();
                onRing.run();
                return done();
            default:
                return missing();
        }
    }

    // ---- the way in ----

    private Response signIn(JSONObject body, IHTTPSession session, String from) throws JSONException {
        boolean viaPassword = "password".equals(body.optString("mode"));
        RemoteLogin.Result result = auth.attemptLogin(from, body.getString("password").trim(), viaPassword);
        if (result == RemoteLogin.Result.WAIT) return wait(from);
        if (result != RemoteLogin.Result.OK) return say(Response.Status.UNAUTHORIZED, "wrong");
        String agent = session.getHeaders().get("user-agent");
        SessionToken in = auth.createSession(from + " - " + (agent == null ? "" : agent.replaceAll("[\"\\\\\\p{Cntrl}]", "")));
        return cookie(say(Response.Status.OK, "in"), in.getToken(), SIGNED_IN_S);   // the key goes in the cookie only
    }

    /** A password already set needs the old one first; a wrong old one counts as a failed try. */
    private Response password(JSONObject body, String from) throws JSONException {
        if (auth.hasPassword() && !auth.needsPasswordReset()) {
            RemoteLogin.Result r = auth.attemptLogin(from, body.optString("oldPassword"), true);
            if (r == RemoteLogin.Result.WAIT) return wait(from);
            if (r != RemoteLogin.Result.OK) return say(Response.Status.UNAUTHORIZED, "wrong");
        }
        return auth.setPassword(body.getString("newPassword")) ? done() : say(Response.Status.BAD_REQUEST, "6 to 64 characters");
    }

    private Response wait(String from) throws JSONException {
        long s = (auth.loginWaitMs(from) + 999) / 1000;
        return json(Response.Status.TOO_MANY_REQUESTS, new JSONObject().put("waitSeconds", s).toString());
    }

    /** True when this browser entered the code or the password and was not signed out since. */
    private boolean signedIn(IHTTPSession session) {
        String key = key(session);
        if (key == null) return false;
        SessionToken s = auth.validateToken(key);
        return s != null && s.isValid();
    }

    private static String key(IHTTPSession session) {
        String all = session.getHeaders().get("cookie");
        if (all == null) return null;
        for (String part : all.split(";")) {
            String p = part.trim();
            if (p.startsWith(COOKIE + "=") && p.length() > COOKIE.length() + 1) return p.substring(COOKIE.length() + 1);
        }
        return null;
    }

    /** HttpOnly: page scripts cannot read it. SameSite=Strict: other sites cannot use it. */
    private static Response cookie(Response r, String key, int seconds) {
        r.addHeader("Set-Cookie", COOKIE + "=" + key + "; Path=/; Max-Age=" + seconds + "; HttpOnly; SameSite=Strict");
        return r;
    }

    private static Response refuse(RemoteGate.Verdict verdict) {
        switch (verdict) {
            case LOCKED:
                return say(Response.Status.UNAUTHORIZED, "locked");
            case TOO_BIG: {
                Response r = say(Response.Status.PAYLOAD_TOO_LARGE, "too-big");
                r.addHeader("connection", "close");
                return r;
            }
            case PHONE_ONLY:
                return say(Response.Status.FORBIDDEN, "phone-only");
            default:
                return say(Response.Status.FORBIDDEN, "other-site");
        }
    }

    // ---- answers ----

    /** The gate has checked its size already. */
    private static JSONObject body(IHTTPSession session) throws Exception {
        Map<String, String> files = new HashMap<>();
        session.parseBody(files);
        String s = files.get("postData");
        return s == null || s.isEmpty() ? new JSONObject() : new JSONObject(s);
    }

    private static Response done() {
        return say(Response.Status.OK, "success");
    }

    private static Response missing() {
        return say(Response.Status.NOT_FOUND, "missing");
    }

    private static Response say(Response.Status status, String word) {
        return json(status, "{\"status\":\"" + word + "\"}");
    }

    private static Response json(Response.Status status, String json) {
        return bytes(status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static Response bytes(Response.Status status, String type, byte[] data) {
        Response r = newFixedLengthResponse(status, type, new ByteArrayInputStream(data), data.length);
        r.addHeader("Content-Length", String.valueOf(data.length));   // said by hand, or NanoHTTPD would zip it
        r.addHeader("Cache-Control", "no-store");
        return r;
    }

    /** The page's own files, from the app. The gate let only /css, /js and /assets through, and no "..". */
    private Response file(String uri) {
        try {
            Response r = newChunkedResponse(Response.Status.OK, type(uri), app.getAssets().open("web" + uri));
            boolean mayChange = uri.endsWith(".html") || uri.endsWith(".js") || uri.endsWith(".css");  // with an app update
            r.addHeader("Cache-Control", mayChange ? "no-cache" : "max-age=86400");
            return r;
        } catch (IOException e) {
            return missing();
        }
    }

    private static String type(String uri) {
        switch (uri.substring(uri.lastIndexOf('.') + 1)) {
            case "html":
                return "text/html; charset=utf-8";
            case "css":
                return "text/css; charset=utf-8";
            case "js":
                return "text/javascript; charset=utf-8";
            case "png":
                return "image/png";
            case "jpg":
                return "image/jpeg";
            case "webp":
                return "image/webp";
            case "ttf":
                return "font/ttf";
            default:
                return "application/octet-stream";
        }
    }
}
