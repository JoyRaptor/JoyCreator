package com.fadcam.ui.faditor.ai.bridge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;

/**
 * Joybot's chat talking to the AI on the person's computer (BOT-6, the talk half): one small adapter
 * per harness, the same three calls each. {@link #check()} says whether it is there and the password
 * works; {@link #send} hands it the person's words and waits for its answer (it may use Joy Creator's
 * tools through the door meanwhile); {@link #stop()} asks it to stop and cuts the line. Blocking: call
 * off the main thread. Pure Java (TalkTest, the bench's TalkE2E).
 *
 * <p>APIs read 12-05: OpenCode's server (opencode.ai/docs/server; both the older {@code /session}
 * routes and the newer {@code /api/...} ones, found by asking), Hermes Agent's API server
 * (hermes-agent.nousresearch.com/docs/user-guide/features/api-server). These tools change often.</p>
 */
public abstract class TalkClient {

    /** What went wrong, in terms Joybot can explain ({@link TalkWords#problem}). */
    public enum Problem { NONE, OFFLINE, WIFI_NOT_YET, WRONG_PASSWORD, NOT_THERE, ITS_OWN_TROUBLE, STOPPED }

    public static final class Reply {
        @NonNull public final Problem problem;
        @NonNull public final String text;

        Reply(@NonNull Problem problem, @NonNull String text) {
            this.problem = problem;
            this.text = text;
        }

        public boolean ok() { return problem == Problem.NONE; }

        static Reply of(@NonNull String text) { return new Reply(Problem.NONE, text); }

        static Reply fail(@NonNull Problem p) { return new Reply(p, ""); }
    }

    public static final class Response {
        public final int code;
        @NonNull public final String body;

        public Response(int code, @Nullable String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }
    }

    /** The wire, so tests can stand in for the computer. */
    public interface Http {
        @NonNull Response send(@NonNull String method, @NonNull String url, @NonNull Map<String, String> headers,
                               @Nullable String body, int readTimeoutMs) throws IOException;

        /** Cut whatever request is waiting now (Stop). */
        void cancel();
    }

    /** Checking is quick; an answer may take the AI minutes of work. */
    static final int CHECK_MS = 8000;
    static final int ANSWER_MS = 15 * 60 * 1000;

    @NonNull protected final String base;
    @NonNull protected final String secret;
    @NonNull protected final Http http;
    protected volatile boolean stopped;

    TalkClient(@NonNull String base, @NonNull String secret, @NonNull Http http) {
        this.base = base;
        this.secret = secret;
        this.http = http;
    }

    /** A client for {@code kind} at {@code base} ("http://host:port"). Claude Code and Codex: refused. */
    @NonNull
    public static TalkClient of(@NonNull ComputerAi.Kind kind, @NonNull String base, @NonNull String secret,
                                @NonNull Http http) {
        switch (kind) {
            case OPENCODE: return new OpenCode(base, secret, http);
            case HERMES: return new Hermes(base, secret, http);
            default: throw new IllegalArgumentException(kind.shown + " isn't started by Joybot (S17)");
        }
    }

    @NonNull public abstract Reply check();

    @NonNull public abstract Reply send(@NonNull String text);

    /** Stop: ask the AI to stop, then cut the waiting request. Later sends answer STOPPED. */
    public void stop() {
        stopped = true;
        try {
            askToStop();
        } catch (Exception ignored) { }
        http.cancel();
    }

    void askToStop() throws IOException { }

    @NonNull
    Map<String, String> headers() {
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Accept", "application/json");
        return h;
    }

    /** A status that isn't success, as a Problem. */
    @NonNull
    static Problem problemOf(int code) {
        if (code == 401 || code == 403) return Problem.WRONG_PASSWORD;
        if (code == 404 || code == 405) return Problem.NOT_THERE;
        return Problem.ITS_OWN_TROUBLE;
    }

    /**
     * A line that never opened. This phone refuses to send unprotected words over Wi-Fi (network_security_config); it says so
     * as "Cleartext HTTP traffic to … not permitted" before anything is sent, and that is not the computer's fault.
     */
    @NonNull
    static Problem problemOf(@NonNull IOException e) {
        return isRefusedHere(e) ? Problem.WIFI_NOT_YET : Problem.OFFLINE;
    }

    /** Whether this phone itself refused the line because the address isn't protected (http over Wi-Fi). */
    public static boolean isRefusedHere(@NonNull IOException e) {
        return String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT).contains("cleartext");
    }

    static boolean good(int code) { return code >= 200 && code < 300; }

    // ------------------------------------------------------------------ OpenCode

    /** {@code opencode serve}. The password ({@code OPENCODE_SERVER_PASSWORD}) is HTTP Basic, user "opencode". */
    static final class OpenCode extends TalkClient {
        /** null until checked: which routes this server speaks. */
        @Nullable private Boolean older;
        @Nullable private volatile String session;

        OpenCode(String base, String secret, Http http) { super(base, secret, http); }

        @NonNull @Override Map<String, String> headers() {
            Map<String, String> h = super.headers();
            if (!secret.isEmpty()) {
                h.put("Authorization", "Basic " + base64(("opencode:" + secret).getBytes(StandardCharsets.UTF_8)));
            }
            return h;
        }

        @NonNull @Override public Reply check() {
            try {
                Response r = http.send("GET", base + "/global/health", headers(), null, CHECK_MS);
                if (good(r.code)) { older = true; return Reply.of(""); }
                if (r.code != 404) return Reply.fail(problemOf(r.code));
                r = http.send("GET", base + "/api/info", headers(), null, CHECK_MS);
                if (good(r.code)) { older = false; return Reply.of(""); }
                return Reply.fail(problemOf(r.code));
            } catch (IOException e) {
                return Reply.fail(stopped ? Problem.STOPPED : problemOf(e));
            }
        }

        @NonNull @Override public Reply send(@NonNull String text) {
            if (stopped) return Reply.fail(Problem.STOPPED);
            try {
                if (older == null) {
                    Reply c = check();
                    if (!c.ok()) return c;
                }
                return Boolean.TRUE.equals(older) ? sendOlder(text) : sendNewer(text);
            } catch (IOException e) {
                return Reply.fail(stopped ? Problem.STOPPED : problemOf(e));
            } catch (Exception e) {
                return Reply.fail(stopped ? Problem.STOPPED : Problem.ITS_OWN_TROUBLE);
            }
        }

        private Reply sendOlder(String text) throws Exception {
            if (session == null) {
                Response r = http.send("POST", base + "/session", headers(),
                        new JSONObject().put("title", "Joybot").toString(), CHECK_MS);
                if (!good(r.code)) return Reply.fail(problemOf(r.code));
                session = new JSONObject(r.body).getString("id");
            }
            JSONObject body = new JSONObject().put("parts", new JSONArray()
                    .put(new JSONObject().put("type", "text").put("text", text)));
            Response r = http.send("POST", base + "/session/" + session + "/message", headers(), body.toString(), ANSWER_MS);
            if (stopped) return Reply.fail(Problem.STOPPED);
            if (!good(r.code)) return Reply.fail(problemOf(r.code));
            return words(new JSONObject(r.body).optJSONArray("parts"));
        }

        private Reply sendNewer(String text) throws Exception {
            if (session == null) {
                Response r = http.send("POST", base + "/api/session", headers(),
                        new JSONObject().put("title", "Joybot").toString(), CHECK_MS);
                if (!good(r.code)) return Reply.fail(problemOf(r.code));
                session = new JSONObject(r.body).getJSONObject("data").getString("id");
            }
            String s = base + "/api/session/" + session;
            Response r = http.send("POST", s + "/prompt", headers(), new JSONObject().put("text", text).toString(), CHECK_MS);
            if (!good(r.code)) return Reply.fail(problemOf(r.code));
            r = http.send("POST", base + "/api/experimental/session/" + session + "/wait", headers(), "{}", ANSWER_MS);
            if (stopped) return Reply.fail(Problem.STOPPED);
            if (!good(r.code)) return Reply.fail(problemOf(r.code));
            r = http.send("GET", s + "/message?limit=10&order=desc", headers(), null, CHECK_MS);
            if (!good(r.code)) return Reply.fail(problemOf(r.code));
            JSONArray all = new JSONObject(r.body).optJSONArray("data");
            if (all != null) {
                for (int i = 0; i < all.length(); i++) {
                    JSONObject m = all.optJSONObject(i);
                    if (m == null || !"assistant".equals(m.optString("type"))) continue;
                    Object c = m.opt("content");
                    JSONArray parts = c instanceof JSONArray ? (JSONArray) c
                            : c instanceof JSONObject ? new JSONArray().put(c) : null;
                    return words(parts);
                }
            }
            return Reply.fail(Problem.ITS_OWN_TROUBLE);
        }

        @Override void askToStop() throws IOException {
            String s = session;
            if (s == null) return;
            if (Boolean.FALSE.equals(older)) http.send("POST", base + "/api/session/" + s + "/interrupt", headers(), "{}", CHECK_MS);
            else http.send("POST", base + "/session/" + s + "/abort", headers(), "{}", CHECK_MS);
        }
    }

    /** The text parts of an answer, joined; tool and reasoning steps left out. No words = its own trouble. */
    @NonNull
    static Reply words(@Nullable JSONArray parts) {
        StringBuilder b = new StringBuilder();
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.optJSONObject(i);
                if (p == null || !"text".equals(p.optString("type"))) continue;
                String t = p.optString("text").trim();
                if (t.isEmpty()) continue;
                if (b.length() > 0) b.append("\n\n");
                b.append(t);
            }
        }
        return b.length() == 0 ? Reply.fail(Problem.ITS_OWN_TROUBLE) : Reply.of(b.toString());
    }

    // ------------------------------------------------------------------ Hermes

    /**
     * Hermes Agent's API server: OpenAI-style chat, Bearer {@code API_SERVER_KEY}. One
     * {@code X-Hermes-Session-Id} per chat, so Hermes keeps the conversation and only new words go.
     */
    static final class Hermes extends TalkClient {
        @NonNull private final String conversation;

        Hermes(String base, String secret, Http http) {
            super(base, secret, http);
            byte[] r = new byte[8];
            new SecureRandom().nextBytes(r);
            StringBuilder id = new StringBuilder("joybot-");
            for (byte x : r) id.append(String.format("%02x", x & 0xff));
            conversation = id.toString();
        }

        @NonNull @Override Map<String, String> headers() {
            Map<String, String> h = super.headers();
            if (!secret.isEmpty()) h.put("Authorization", "Bearer " + secret);
            h.put("X-Hermes-Session-Id", conversation);
            return h;
        }

        @NonNull @Override public Reply check() {
            try {
                Response r = http.send("GET", base + "/health", headers(), null, CHECK_MS);
                if (!good(r.code)) return Reply.fail(problemOf(r.code));
                r = http.send("GET", base + "/v1/models", headers(), null, CHECK_MS);   // this one checks the key
                return good(r.code) ? Reply.of("") : Reply.fail(problemOf(r.code));
            } catch (IOException e) {
                return Reply.fail(stopped ? Problem.STOPPED : problemOf(e));
            }
        }

        @NonNull @Override public Reply send(@NonNull String text) {
            if (stopped) return Reply.fail(Problem.STOPPED);
            try {
                JSONObject body = new JSONObject().put("model", "hermes-agent").put("stream", false)
                        .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", text)));
                Response r = http.send("POST", base + "/v1/chat/completions", headers(), body.toString(), ANSWER_MS);
                if (stopped) return Reply.fail(Problem.STOPPED);
                if (!good(r.code)) return Reply.fail(problemOf(r.code));
                JSONObject m = new JSONObject(r.body).getJSONArray("choices").getJSONObject(0).getJSONObject("message");
                String said = m.optString("content").trim();
                return said.isEmpty() ? Reply.fail(Problem.ITS_OWN_TROUBLE) : Reply.of(said);
            } catch (IOException e) {
                return Reply.fail(stopped ? Problem.STOPPED : problemOf(e));
            } catch (Exception e) {
                return Reply.fail(stopped ? Problem.STOPPED : Problem.ITS_OWN_TROUBLE);
            }
        }
    }

    // ------------------------------------------------------------------ the real wire

    /**
     * HttpURLConnection. {@link #cancel()} frees the caller at once: the request runs on its own thread and
     * the caller only waits for it, because on some systems disconnect() doesn't wake a blocked read (the
     * bench on Linux, 12-05). The line is still disconnected, best effort.
     */
    public static final class UrlHttp implements Http {
        @Nullable private volatile HttpURLConnection current;
        private volatile boolean cancelled;
        private final Object lock = new Object();

        @NonNull @Override
        public Response send(@NonNull String method, @NonNull String url, @NonNull Map<String, String> headers,
                             @Nullable String body, int readTimeoutMs) throws IOException {
            if (cancelled) throw new IOException("stopped");
            final Object[] result = new Object[1];   // a Response or an IOException, once the request ends
            Thread t = new Thread(() -> {
                Object r;
                try {
                    r = fetch(method, url, headers, body, readTimeoutMs);
                } catch (IOException e) {
                    r = e;
                } catch (RuntimeException e) {
                    r = new IOException(e);
                }
                synchronized (lock) {
                    result[0] = r;
                    lock.notifyAll();
                }
            }, "joybot-talk-request");
            t.setDaemon(true);
            t.start();
            synchronized (lock) {
                while (result[0] == null && !cancelled) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted");
                    }
                }
                if (result[0] == null) throw new IOException("stopped");
            }
            if (result[0] instanceof IOException) throw (IOException) result[0];
            return (Response) result[0];
        }

        @NonNull
        private Response fetch(@NonNull String method, @NonNull String url, @NonNull Map<String, String> headers,
                               @Nullable String body, int readTimeoutMs) throws IOException {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            current = c;
            if (cancelled) { c.disconnect(); throw new IOException("stopped"); }
            try {
                c.setRequestMethod(method);
                c.setConnectTimeout(5000);
                c.setReadTimeout(readTimeoutMs);
                c.setUseCaches(false);
                for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
                if (body != null) {
                    byte[] b = body.getBytes(StandardCharsets.UTF_8);
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(b.length);
                    try (OutputStream o = c.getOutputStream()) { o.write(b); }
                }
                int code = c.getResponseCode();
                InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (in != null) {
                    try (InputStream i = in) {
                        byte[] buf = new byte[8192];
                        int k;
                        while ((k = i.read(buf)) > 0) out.write(buf, 0, k);
                    }
                }
                return new Response(code, new String(out.toByteArray(), StandardCharsets.UTF_8));
            } finally {
                c.disconnect();
                if (current == c) current = null;
            }
        }

        @Override public void cancel() {
            synchronized (lock) {
                cancelled = true;
                lock.notifyAll();
            }
            HttpURLConnection c = current;
            if (c != null) {
                // disconnect() closes the socket under a blocked read, which then throws: off the caller's thread
                // so Stop on the main thread never waits on the network.
                new Thread(c::disconnect, "joybot-talk-stop").start();
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private static final char[] B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    /** Standard Base64 (java.util.Base64 needs Android 8; the app runs on 7). */
    @NonNull
    static String base64(@NonNull byte[] in) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < in.length; i += 3) {
            int n = (in[i] & 0xff) << 16 | (i + 1 < in.length ? (in[i + 1] & 0xff) << 8 : 0)
                    | (i + 2 < in.length ? in[i + 2] & 0xff : 0);
            b.append(B64[n >> 18 & 63]).append(B64[n >> 12 & 63])
                    .append(i + 1 < in.length ? B64[n >> 6 & 63] : '=')
                    .append(i + 2 < in.length ? B64[n & 63] : '=');
        }
        return b.toString();
    }
}
