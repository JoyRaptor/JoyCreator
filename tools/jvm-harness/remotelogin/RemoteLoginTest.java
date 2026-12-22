import com.fadcam.streaming.*;
import java.security.SecureRandom;

/** Remote sign-in and trusted-Wi-Fi decisions (owner 12-10). Pure Java. */
public class RemoteLoginTest {
    static int fails = 0, passes = 0;
    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
    }
    static final RemoteTrust.Lock SEC = RemoteTrust.Lock.SECURED, OPEN = RemoteTrust.Lock.OPEN, UNK = RemoteTrust.Lock.UNKNOWN;
    static boolean trust(boolean on, String tS, String tG, String cS, String cG, String phone, String req) {
        return RemoteTrust.isTrusted(on, tS, tG, cS, cG, SEC, phone, req);
    }
    static RemoteGate.Verdict gate(boolean post, String uri, String host, String origin, String len, boolean in, boolean tr) {
        return RemoteGate.check(post, uri, host, origin, len, in, tr);
    }
    public static void main(String[] a) {
        String P = "192.168.1.20", R = "192.168.1.55";
        check(trust(true, "Home", "192.168.1.1", "Home", "192.168.1.1", P, R), "all match: trusted");
        check(!trust(false, "Home", "192.168.1.1", "Home", "192.168.1.1", P, R), "opt-in off: not trusted");
        check(!trust(true, "Home", "192.168.1.1", "Cafe", "192.168.1.1", P, R), "other network name: not trusted");
        check(!trust(true, "Home", "192.168.1.1", "Home", "192.168.1.254", P, R), "same name, other gateway: not trusted");
        check(!trust(true, "Home", "192.168.1.1", "Home", null, P, R), "gateway saved but unreadable now: not trusted");
        check(!trust(true, "Home", null, "Home", "10.0.0.1", P, R), "no gateway saved: a name alone is never enough");
        check(!trust(true, "Home", null, null, null, P, R), "unknown current network: not trusted");
        check(!trust(true, "Home", null, "<unknown ssid>", null, P, R), "placeholder name: not trusted");
        check(!trust(true, null, null, "Home", null, P, R), "nothing saved: not trusted");
        check(!trust(true, "<unknown ssid>", "G", "<unknown ssid>", "G", P, R), "unknown equals unknown is NOT a match");
        check(!trust(true, "Home", "G", "Home", "G", P, "8.8.8.8"), "request from the internet: not trusted");
        check(!trust(true, "Home", "G", "Home", "G", P, "192.168.2.55"), "other subnet: not trusted");
        check(!trust(true, "Home", "G", "Home", "G", P, null), "no request address: not trusted");
        check(!trust(true, "Home", "G", "Home", "G", "8.8.8.8", "8.8.8.9"), "public phone address: not trusted");
        check(trust(true, "Home", "G", "Home", "G", "172.20.1.5", "172.20.1.9"), "172.16/12 is private");
        check(!trust(true, "Home", "G", "Home", "G", "172.40.1.5", "172.40.1.9"), "172.40 is not private");
        check(!trust(true, "Home", "G", "Home", "G", P, "192.168.1.999"), "malformed address: not trusted");

        check(!trust(true, "Home", "G", "Home", "G", P, P), "another app on the phone itself: not trusted");
        check(!RemoteTrust.isTrusted(true, "Home", "G", "Home", "G", OPEN, P, R), "an open network with the same name: not trusted");
        check(!RemoteTrust.isTrusted(true, "Home", "G", "Home", "G", UNK, P, R), "unknown security: not trusted");
        check(RemoteTrust.canTrust("Home", "G", SEC), "a readable network with a password can be trusted");
        check(!RemoteTrust.canTrust("Cafe", "G", OPEN) && !RemoteTrust.canTrust("Home", "G", UNK)
                && !RemoteTrust.canTrust("Home", null, SEC) && !RemoteTrust.canTrust(null, "G", SEC), "anything less cannot");
        check(RemoteTrust.hasLeft("Home", "G", "Cafe", "G", SEC), "another name: the trust ends");
        check(RemoteTrust.hasLeft("Home", "G", "Home", "H", SEC), "same name, another gateway: the trust ends");
        check(RemoteTrust.hasLeft("Home", "G", "Home", "G", OPEN), "same name without a password: the trust ends");
        check(!RemoteTrust.hasLeft("Home", "G", "Home", "G", SEC), "still home: it stays");
        check(!RemoteTrust.hasLeft("Home", "G", null, null, UNK), "a failed reading does not end it (and does not open it)");

        // ---- the gate, attacked ----
        final RemoteGate.Verdict OK = RemoteGate.Verdict.OK, LOCKED = RemoteGate.Verdict.LOCKED;
        String H = "192.168.1.20:8080";
        String[] camera = {"/live.m3u8", "/stream.m3u8", "/init.mp4", "/seg-1.m4s", "/status", "/camera/list", "/audio/volume", "/nothing"};
        String[] controls = {"/recording/toggle", "/recording/pause", "/recording/resume", "/torch/toggle", "/camera/switch",
            "/config/zoom", "/config/recordingMode", "/config/streamQuality", "/config/videoCodec", "/audio/volume",
            "/alarm/ring", "/alarm/stop", "/alarm/schedule", "/auth/changePassword", "/nothing"};
        for (String u : camera) {
            check(gate(false, u, H, null, null, false, false) == LOCKED, "a stranger is refused GET " + u);
            check(gate(false, u, H, null, null, true, false) == OK, "signed in: GET " + u);
            check(gate(false, u, "evil.example", null, null, true, true) == RemoteGate.Verdict.WRONG_HOST, "a borrowed browser is refused GET " + u);
        }
        for (String u : controls) {
            check(gate(true, u, H, null, "2", false, false) == LOCKED, "a stranger is refused POST " + u);
            check(gate(true, u, H, "http://" + H, "2", true, false) == OK, "signed in: POST " + u);
            check(gate(true, u, H, "http://evil.example", "2", true, true) == RemoteGate.Verdict.OTHER_SITE, "another site is refused POST " + u);
            check(gate(true, u, H, "null", "2", true, true) == RemoteGate.Verdict.OTHER_SITE, "a page that hides its origin is refused POST " + u);
            check(gate(true, u, "evil.example:8080", "http://evil.example:8080", "2", true, true) == RemoteGate.Verdict.WRONG_HOST, "a site wearing the phone's address is refused POST " + u);
        }
        check(gate(true, "/recording/toggle", H, "https://" + H, "2", true, true) == RemoteGate.Verdict.OTHER_SITE, "https is not this page");
        check(gate(true, "/recording/toggle", H, "http://192.168.1.20:9090", "2", true, true) == RemoteGate.Verdict.OTHER_SITE, "another port is another site");
        check(gate(true, "/recording/toggle", H, null, "2", false, true) == OK, "trusted Wi-Fi may control");
        check(gate(false, "/live.m3u8", H, null, null, false, true) == OK, "trusted Wi-Fi may watch");
        check(gate(true, "/auth/changePassword", H, null, "2", false, true) == LOCKED, "trusted Wi-Fi may NOT set a password");
        check(gate(true, "/trust/set", H, null, "2", true, true) == RemoteGate.Verdict.PHONE_ONLY, "nobody sets trust from a browser");
        check(gate(false, "/trust", H, null, null, true, true) == RemoteGate.Verdict.PHONE_ONLY, "nor reaches /trust at all");
        check(gate(true, "/auth/login", H, null, "999999999", false, false) == RemoteGate.Verdict.TOO_BIG, "a huge sign-in is refused before it is read");
        check(gate(true, "/auth/login", H, null, "-1", false, false) == RemoteGate.Verdict.TOO_BIG, "a negative length is refused");
        check(gate(true, "/auth/login", H, null, "x", false, false) == RemoteGate.Verdict.TOO_BIG, "a nonsense length is refused");
        check(gate(true, "/auth/login", H, null, "40", false, false) == OK, "a stranger may try the code");
        check(gate(false, "/", H, null, null, false, false) == OK && gate(false, "/js/remote.js", H, null, null, false, false) == OK, "the page itself is open");
        check(gate(true, "/", H, null, "2", false, false) == LOCKED, "posting to the page is not open");
        check(gate(false, "/js/../../secret", H, null, null, false, false) == LOCKED, "no climbing out of the page's folder");
        check(gate(false, "/auth/login", H, null, null, false, false) == LOCKED, "sign-in is a POST only");
        for (String h : new String[]{"192.168.1.20", "10.0.2.15:8080", "localhost:18080", "[fe80::1]:8080", "[::1]"})
            check(gate(false, "/", h, null, null, false, false) == OK, "opened by its number: " + h);
        for (String h : new String[]{null, "", "evil.example", "192.168.1.20.evil.example", "evil.example:8080", "192.168.1.20@evil", "localhost.evil.example"})
            check(gate(false, "/", h, null, null, false, false) == RemoteGate.Verdict.WRONG_HOST, "not a number: " + h);

        SecureRandom rnd = new SecureRandom();
        String h = RemotePassword.make("correct horse", rnd);
        check(h != null && h.startsWith("pbkdf2$"), "password stored as a pbkdf2 hash");
        check(h != null && !h.contains("correct horse"), "hash does not contain the password");
        check(RemotePassword.verify("correct horse", h), "right password verifies");
        check(!RemotePassword.verify("correct hors", h), "wrong password fails");
        check(!RemotePassword.verify("correct horse", null), "no password set: fails");
        check(!RemotePassword.verify("correct horse", "garbage"), "malformed store: fails");
        check(RemotePassword.make("abc", rnd) == null, "too short refused");
        String h2 = RemotePassword.make("correct horse", rnd);
        check(h != null && !h.equals(h2), "two hashes of one password differ (salted)");

        long now = 1_000_000L;
        RemoteLogin L = new RemoteLogin(new LoginThrottle());
        check(L.attempt("1.1.1.1", now, "123456", false, "123456", h) == RemoteLogin.Result.OK, "right code opens");
        check(L.attempt("1.1.1.1", now, "correct horse", true, "123456", h) == RemoteLogin.Result.OK, "right password opens");
        check(L.attempt("1.1.1.1", now, "12 34 56", false, "123456", h) == RemoteLogin.Result.OK, "code ignores spaces");
        check(L.attempt("1.1.1.1", now, "123456", true, "123456", h) == RemoteLogin.Result.WRONG, "the code is not the password");
        check(L.attempt("1.1.1.1", now, "correct horse", false, "123456", h) == RemoteLogin.Result.WRONG, "the password is not the code");
        RemoteLogin L2 = new RemoteLogin(new LoginThrottle());
        for (int i = 0; i < 3; i++) L2.attempt("2.2.2.2", now, "000000", false, "123456", h);
        for (int i = 0; i < 2; i++) L2.attempt("2.2.2.2", now, "wrong one", true, "123456", h);
        check(L2.waitMs("2.2.2.2", now) == 30_000L, "3 wrong codes + 2 wrong passwords lock together");
        check(L2.attempt("2.2.2.2", now, "123456", false, "123456", h) == RemoteLogin.Result.WAIT, "locked: right code still waits");
        check(L2.attempt("2.2.2.2", now, "correct horse", true, "123456", h) == RemoteLogin.Result.WAIT, "locked: right password still waits");
        check(L2.attempt("2.2.2.3", now, "123456", false, "123456", h) == RemoteLogin.Result.OK, "another address is free");
        check(L2.attempt("2.2.2.2", now + 30_000L, "123456", false, "123456", h) == RemoteLogin.Result.OK, "after the wait it opens");
        // One device taking many addresses: the strangers share a count.
        RemoteLogin L3 = new RemoteLogin(new LoginThrottle());
        check(L3.attempt("3.3.3.200", now, "123456", false, "123456", h) == RemoteLogin.Result.OK, "the owner's browser signs in");
        int tried = 0;
        for (int i = 1; i <= 200; i++) if (L3.attempt("3.3.3." + (i % 190), now, "000000", false, "123456", h) == RemoteLogin.Result.WRONG) tried++;
        check(tried <= 20, "200 guesses from 190 addresses: only 20 are looked at, got " + tried);
        check(L3.attempt("3.3.3.199", now, "123456", false, "123456", h) == RemoteLogin.Result.WAIT, "a fresh address waits too");
        check(L3.attempt("3.3.3.200", now, "123456", false, "123456", h) == RemoteLogin.Result.OK, "the browser that signed in before does not");
        L3.reset();
        check(L3.attempt("3.3.3.199", now, "123456", false, "123456", h) == RemoteLogin.Result.OK, "New code on the phone clears the wait");
        java.util.List<RemoteLens> ls = java.util.Arrays.asList(
            new RemoteLens("0", "back", "wide", true), new RemoteLens("2", "back", "ultra", false),
            new RemoteLens("1", "front", "front", true));
        String j = RemoteLens.toJson(ls, "0");
        check(j.contains("\"id\":\"0\",\"facing\":\"back\",\"kind\":\"wide\",\"switchable\":true,\"active\":true"), "the lit lens is active");
        check(j.contains("\"kind\":\"ultra\",\"switchable\":false,\"active\":false"), "ultra-wide not switchable, not active");
        check(j.contains("\"facing\":\"front\",\"kind\":\"front\",\"switchable\":true,\"active\":false"), "front not active while 0 is");
        String j2 = RemoteLens.toJson(java.util.Arrays.asList(new RemoteLens("0", "back", "wide", true), new RemoteLens("4", "back", "wide", true)), "4");
        check(j2.indexOf("\"active\":true") == j2.lastIndexOf("\"active\":true") && j2.indexOf("\"id\":\"4\"") < j2.indexOf("\"active\":true"), "only the lit lens is active");
        check(RemoteLens.toJson(ls, null).indexOf("\"active\":true") < 0, "no lit lens: none active");
        check(RemoteRoutes.isPhoneOnly("/trust/set"), "/trust/set is phone-only");
        check(!RemoteRoutes.isPhoneOnly("/status") && !RemoteRoutes.isPhoneOnly("/auth/login") && !RemoteRoutes.isPhoneOnly(null), "other routes are not phone-only");
        check(RemotePassword.isOldFormat("5e884898da28047151d0e56f8dc62927"), "old unsalted hash is found");
        check(!RemotePassword.isOldFormat(h) && !RemotePassword.isOldFormat(null) && !RemotePassword.isOldFormat(""), "new or no password is not old");
        RecordAsk ask = new RecordAsk();
        final RecordAsk.Act NO = RecordAsk.Act.NOTHING;
        check(ask.decide("start", false, false, 1000) == RecordAsk.Act.START, "Start starts");
        check(ask.decide("start", false, false, 1050) == NO, "a second browser's Start at the same moment does nothing");
        check(ask.decide("start", true, false, 9000) == NO, "Start while recording never stops the take");
        check(ask.decide("stop", true, false, 9100) == RecordAsk.Act.STOP, "Stop stops");
        check(ask.decide("stop", true, false, 9200) == NO, "two Stops are one");
        check(ask.decide("stop", false, false, 20000) == NO, "Stop with nothing running never starts the camera");
        check(ask.decide("start", true, true, 30000) == RecordAsk.Act.RESUME, "Start while paused goes on");
        check(ask.decide(null, true, false, 40000) == RecordAsk.Act.STOP, "a plain toggle still toggles");
        try {
            String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("server"))), "UTF-8");
            int gate = src.indexOf("RemoteGate.check(");
            int first = src.indexOf("return post ? act(uri, body(session), session, from) : show(uri, session, from);");
            check(gate > 0 && first > gate, "every request passes the gate before any route runs");
            check(src.contains("if (verdict != RemoteGate.Verdict.OK) {"), "and is refused unless the gate says OK");
            check(src.contains("return cookie(say(Response.Status.OK, \"in\"), in.getToken(), SIGNED_IN_S)"), "the session key is never in a page's reach");
            check(!src.contains("/trust") && !src.contains("trustThisNetwork"), "no browser route sets trust");
        } catch (Exception e) { check(false, "could not read the server source: " + e); }
        System.out.println((fails == 0 ? "PASS" : "FAIL") + " RemoteLoginTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
