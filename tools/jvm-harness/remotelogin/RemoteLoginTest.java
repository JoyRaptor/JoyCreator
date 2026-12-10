import com.fadcam.streaming.*;
import java.security.SecureRandom;

/** Remote sign-in and trusted-Wi-Fi decisions (owner 12-10). Pure Java. */
public class RemoteLoginTest {
    static int fails = 0, passes = 0;
    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
    }
    static boolean trust(boolean on, String tS, String tG, String cS, String cG, String phone, String req) {
        return RemoteTrust.isTrusted(on, tS, tG, cS, cG, phone, req);
    }
    public static void main(String[] a) {
        String P = "192.168.1.20", R = "192.168.1.55";
        check(trust(true, "Home", "192.168.1.1", "Home", "192.168.1.1", P, R), "all match: trusted");
        check(!trust(false, "Home", "192.168.1.1", "Home", "192.168.1.1", P, R), "opt-in off: not trusted");
        check(!trust(true, "Home", "192.168.1.1", "Cafe", "192.168.1.1", P, R), "other network name: not trusted");
        check(!trust(true, "Home", "192.168.1.1", "Home", "192.168.1.254", P, R), "same name, other gateway: not trusted");
        check(!trust(true, "Home", "192.168.1.1", "Home", null, P, R), "gateway saved but unreadable now: not trusted");
        check(trust(true, "Home", null, "Home", "10.0.0.1", P, R), "no gateway saved: name alone decides");
        check(!trust(true, "Home", null, null, null, P, R), "unknown current network: not trusted");
        check(!trust(true, "Home", null, "<unknown ssid>", null, P, R), "placeholder name: not trusted");
        check(!trust(true, null, null, "Home", null, P, R), "nothing saved: not trusted");
        check(!trust(true, "<unknown ssid>", null, "<unknown ssid>", null, P, R), "unknown equals unknown is NOT a match");
        check(!trust(true, "Home", null, "Home", null, P, "8.8.8.8"), "request from the internet: not trusted");
        check(!trust(true, "Home", null, "Home", null, P, "192.168.2.55"), "other subnet: not trusted");
        check(!trust(true, "Home", null, "Home", null, P, null), "no request address: not trusted");
        check(!trust(true, "Home", null, "Home", null, "8.8.8.8", "8.8.8.9"), "public phone address: not trusted");
        check(trust(true, "Home", null, "Home", null, "172.20.1.5", "172.20.1.9"), "172.16/12 is private");
        check(!trust(true, "Home", null, "Home", null, "172.40.1.5", "172.40.1.9"), "172.40 is not private");
        check(!trust(true, "Home", null, "Home", null, P, "192.168.1.999"), "malformed address: not trusted");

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
        check("front".equals(RemoteLens.kind(true, 0f, 0f)), "front lens is front");
        check("ultra".equals(RemoteLens.kind(false, 2.2f, 6.4f)), "short focal length is ultra-wide");
        check("wide".equals(RemoteLens.kind(false, 5.4f, 7.0f)), "main lens is wide");
        check("tele".equals(RemoteLens.kind(false, 12.0f, 5.6f)), "long focal length is telephoto");
        check("unknown".equals(RemoteLens.kind(false, 0f, 6f)), "missing numbers are unknown");
        java.util.List<RemoteLens> ls = java.util.Arrays.asList(
            new RemoteLens("0", "back", "wide", true), new RemoteLens("2", "back", "ultra", false),
            new RemoteLens("1", "front", "front", true));
        String j = RemoteLens.toJson(ls, "back");
        check(j.contains("\"id\":\"0\",\"facing\":\"back\",\"kind\":\"wide\",\"switchable\":true,\"active\":true"), "main back lens active");
        String j2 = RemoteLens.toJson(java.util.Arrays.asList(new RemoteLens("0", "back", "wide", true), new RemoteLens("4", "back", "wide", true)), "back"); check(j2.indexOf("\"active\":true") == j2.lastIndexOf("\"active\":true"), "only one lens is active"); check(j.contains("\"kind\":\"ultra\",\"switchable\":false,\"active\":false"), "ultra-wide marked not switchable, not active");
        check(j.contains("\"facing\":\"front\",\"kind\":\"front\",\"switchable\":true,\"active\":false"), "front not active while back is");
        check(RemoteRoutes.isPhoneOnly("/trust/set"), "/trust/set is phone-only");
        check(!RemoteRoutes.isPhoneOnly("/status") && !RemoteRoutes.isPhoneOnly("/auth/login") && !RemoteRoutes.isPhoneOnly(null), "other routes are not phone-only");
        check(RemotePassword.isOldFormat("5e884898da28047151d0e56f8dc62927"), "old unsalted hash is found");
        check(!RemotePassword.isOldFormat(h) && !RemotePassword.isOldFormat(null) && !RemotePassword.isOldFormat(""), "new or no password is not old");
        try {
            String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("server"))), "UTF-8");
            int gate = src.indexOf("RemoteRoutes.isPhoneOnly(uri)");
            int lock = src.indexOf("THE LOCK");
            check(gate > 0 && lock > 0 && gate < lock, "the server refuses phone-only routes before anything else");
            check(!src.contains("handleTrustSet") && !src.contains("\"/trust/set\".equals(uri)"), "no browser route sets trust");
        } catch (Exception e) { check(false, "could not read the server source: " + e); }
        System.out.println((fails == 0 ? "PASS" : "FAIL") + " RemoteLoginTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
