package cc.joycreator.web;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.net.UnknownServiceException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

import javax.net.SocketFactory;

import okhttp3.Authenticator;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.Buffer;
import okio.BufferedSource;

/**
 * Brings one thing from a web address the person gave, and tells plainly when it cannot. The address and what comes back
 * are strangers: only http and https, never the phone itself or its home network (judged by the address really connected
 * to, after every redirect too), no more bytes and no more time than asked, and nothing sent that says who is asking (no
 * cookies, sign-in, or page they came from). An address may hold a secret, so it is never logged or put in a message:
 * {@code toString} gives the site's name at most, and nothing is thrown.
 *
 * <p>Two ways home that cannot be told from the phone, so they are not refused: the home's own public IPv4 address (its router,
 * seen from inside), and an IPv4 address wrapped by a network's own NAT64 prefix instead of the standard 64:ff9b::.
 *
 * <p>Making one, or an {@link Ask}, opens nothing; only {@link #get} does, once, with no second try. It waits, so never
 * call it on the main thread. What comes back is only data: whoever asked still has to read it with care.
 *
 * <pre>
 *   SafeFetch web = SafeFetches.forPhone(context);
 *   SafeFetch.Ask ask = new SafeFetch.Ask(link).types("text/html").atMost(4L << 20);
 *   SafeFetch.Got got = web.get(ask);              // ask.stop() from any thread ends it
 *   if (got.answer == SafeFetch.Answer.OK) use(got.url, got.type, got.bytes);
 * </pre>
 */
public final class SafeFetch {

    public enum Answer {
        OK,
        NO_INTERNET,
        /** Not an address this may go to; {@link Got#refused} says why. */
        REFUSED_ADDRESS,
        TOO_BIG,
        TOO_SLOW,
        /** The site said no or could not be reached; {@link Got#status} is its answer, 0 when it gave none. */
        SITE_ERROR,
        /** The site asks to be left alone for now (429 or 503); {@link Got#retryAfterSeconds} is how long. */
        BUSY,
        WRONG_TYPE,
        /** {@link Ask#stop} was called. */
        STOPPED
    }

    public enum Refused {
        /** Not a web address: not http or https, or not readable as one. */
        NOT_WEB,
        /** It carries a name and password. */
        SIGN_IN,
        /** The phone itself, or something in the home network. */
        HOME,
        /** Not one of {@link Ask#hosts}. */
        NOT_LISTED,
        /** Only to be had without protection (plain http), which the app does not allow. */
        UNPROTECTED
    }

    /** What every request says is asking, unless the caller names it. The same on every phone. */
    public static final String AGENT = "JoyCreator";
    /** The most any request may bring; {@link Ask#atMost} only makes it smaller. */
    public static final long MOST_BYTES = 16L << 20;
    /** The longest any request may take, redirects included; {@link Ask#within} only makes it shorter. */
    public static final long MOST_MS = 60_000L;
    private static final int MOST_HOPS = 10;
    /** A name with a dot, and no address written as a number: those end in a part that begins with a digit. */
    private static final Pattern NAME = Pattern.compile("[^:]+\\.[^0-9.:][^.:]*\\.?");

    /** One request. Used once. */
    public static final class Ask {
        final String url;
        String[] types = {};
        String[] hosts;
        String agent = AGENT;
        long bytes = 8L << 20;
        long ms = 20_000L;
        private boolean stopped;
        private Call call;
        private final CompletableFuture<Got> stop = new CompletableFuture<>();

        public Ask(String url) { this.url = url == null ? "" : url.trim(); }

        /** Only these kinds: "text/html", or "image/*". The kind is the site's word for it; nobody has looked inside. */
        public Ask types(String... t) {
            types = t.clone();
            for (int i = 0; i < t.length; i++) types[i] = t[i].toLowerCase(Locale.ROOT);
            return this;
        }

        /**
         * Only these sites: "en.wikipedia.org", or "*.wikipedia.org" for all below that name (not itself). A redirect to
         * another, or from https down to http, is refused and never asked for. It can only narrow what is allowed.
         */
        public Ask hosts(String... h) {
            hosts = h.clone();
            for (int i = 0; i < h.length; i++) hosts[i] = h[i].toLowerCase(Locale.ROOT);
            return this;
        }

        /** Unpacked bytes, counted as they come. */
        public Ask atMost(long most) {
            bytes = Math.max(0, Math.min(MOST_BYTES, most));
            return this;
        }

        public Ask within(long most) {
            ms = Math.max(1, Math.min(MOST_MS, most));
            return this;
        }

        /** An app's name and public web address. Never anything about the person: an email address is turned away. */
        public Ask agent(String a) {
            if (a.isEmpty() || a.length() > 200 || !a.matches("[\\x20-\\x7e]+") || a.indexOf('@') >= 0) {
                throw new IllegalArgumentException("Only an app name and a public web address");
            }
            agent = a;
            return this;
        }

        /** Ends it now, or before it has begun. */
        public void stop() {
            Call c;
            synchronized (this) {
                stopped = true;
                c = call;
            }
            stop.complete(new Got(Answer.STOPPED));
            if (c != null) c.cancel();
        }

        private synchronized boolean goingOn(Call c) {
            call = c;
            return !stopped;
        }

        @Override public String toString() {
            HttpUrl u = HttpUrl.parse(url);
            return "Ask " + (u == null ? "(not a web address)" : u.host());
        }
    }

    /** What came of it. */
    public static final class Got {
        public final Answer answer;
        /** Why, when the answer is {@link Answer#REFUSED_ADDRESS}; else null. */
        public final Refused refused;
        /** The site's own status code, 0 without one. */
        public final int status;
        /** With {@link Answer#BUSY}: how long the site asks to wait, -1 when it did not say. */
        public final long retryAfterSeconds;
        /** Where it was in the end, after redirects; null unless OK. It may hold a secret: never log it. */
        public final String url;
        /** The kind the site says it is ("text/html"; "" when it does not say); null unless OK. */
        public final String type;
        /** The letters it is written in, when the site says; else null. */
        public final Charset charset;
        /** Unpacked; null unless OK. */
        public final byte[] bytes;

        /**
         * With {@link Refused#NOT_LISTED}, when a redirect led there: the name of the site it led to, and nothing more of the
         * address ("www.example.org"), to offer to the person. It was not looked up or asked, so it may be anyone's. Null in
         * every other case, and when it led to a bare number or a name without a dot, which may be in the home.
         */
        public final String sentToHost;

        private Got(Answer answer) { this(answer, null, 0, -1, null, null, null, null); }

        private Got(Refused why) { this(why, null); }

        private Got(Refused why, String sentToHost) { this(Answer.REFUSED_ADDRESS, why, 0, -1, null, null, null, null, sentToHost); }

        private Got(Answer answer, Refused refused, int status, long retryAfterSeconds, String url, String type,
                    Charset charset, byte[] bytes) {
            this(answer, refused, status, retryAfterSeconds, url, type, charset, bytes, null);
        }

        private Got(Answer answer, Refused refused, int status, long retryAfterSeconds, String url, String type,
                    Charset charset, byte[] bytes, String sentToHost) {
            this.answer = answer;
            this.refused = refused;
            this.status = status;
            this.retryAfterSeconds = retryAfterSeconds;
            this.url = url;
            this.type = type;
            this.charset = charset;
            this.bytes = bytes;
            this.sentToHost = sentToHost;
        }

        private static Got failed(Answer answer, int status) {
            return new Got(answer, null, status, -1, null, null, null, null);
        }

        @Override public String toString() {
            return "Got " + answer + (refused == null ? "" : " " + refused) + (status == 0 ? "" : " " + status);
        }
    }

    /** Is there internet at all? Only asked once something has failed. */
    interface Online { boolean now(); }

    /** Finds the addresses behind a name. */
    interface Names { List<InetAddress> of(String host) throws UnknownHostException; }

    private static final class HomeAddress extends UnknownHostException {
        HomeAddress() { super("Not out on the internet"); }
    }

    private final OkHttpClient client;
    private final Online online;
    private final int standInPort;

    /** {@code standInPort}: the one port on 127.0.0.1 where a test's own server is, or -1. A release has only -1 (WebDoor). */
    SafeFetch(Online online, Names names, int standInPort) {
        this.online = online;
        this.standInPort = standInPort;
        client = new OkHttpClient.Builder()
                .followRedirects(false)                  // each new address is judged by get()
                .followSslRedirects(false)
                .cookieJar(CookieJar.NO_COOKIES)
                .authenticator(Authenticator.NONE)
                .proxyAuthenticator(Authenticator.NONE)
                .cache(null)
                .proxy(Proxy.NO_PROXY)                   // through a proxy the real address would be out of sight
                .dns(host -> {
                    List<InetAddress> all = names.of(host);
                    // one home address among them is enough: a site out on the internet has none
                    for (InetAddress a : all) if (!HomeNet.isOutside(a, HomeNet.own())) throw new HomeAddress();
                    return all;
                })
                .socketFactory(new Fence())
                .connectTimeout(MOST_MS, TimeUnit.MILLISECONDS)
                .readTimeout(MOST_MS, TimeUnit.MILLISECONDS)
                .addNetworkInterceptor(chain -> {
                    Response r = chain.proceed(chain.request());
                    // OkHttp would ask again by itself after these; the real code waits in the message
                    return r.code() == 408 || r.code() == 421 || r.code() == 503
                            ? r.newBuilder().code(500).message("was " + r.code()).build() : r;
                })
                .build();
    }

    /** The last word on every connection: the address it is about to be made to. */
    private final class Fence extends SocketFactory {
        @Override public Socket createSocket() {
            return new Socket() {
                @Override public void connect(SocketAddress to) throws IOException { connect(to, 0); }

                @Override public void connect(SocketAddress to, int timeout) throws IOException {
                    InetSocketAddress a = (InetSocketAddress) to;
                    if (!isStandIn(a) && !HomeNet.isOutside(a.getAddress(), HomeNet.own())) throw new HomeAddress();
                    super.connect(to, timeout);
                }
            };
        }

        @Override public Socket createSocket(String h, int p) throws IOException { throw new HomeAddress(); }
        @Override public Socket createSocket(String h, int p, InetAddress l, int lp) throws IOException { throw new HomeAddress(); }
        @Override public Socket createSocket(InetAddress h, int p) throws IOException { throw new HomeAddress(); }
        @Override public Socket createSocket(InetAddress h, int p, InetAddress l, int lp) throws IOException { throw new HomeAddress(); }
    }

    private boolean isStandIn(InetSocketAddress a) {
        return standInPort > 0 && a.getPort() == standInPort && a.getAddress() != null
                && Arrays.equals(a.getAddress().getAddress(), new byte[]{127, 0, 0, 1});
    }

    /** Brings what {@code ask} names. Waits for it; never throws for anything the site or the network does. */
    public Got get(Ask ask) {
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ask.ms);
        HttpUrl from = null, at = HttpUrl.parse(ask.url);
        for (int hop = 0; hop <= MOST_HOPS; hop++) {
            Got no = refused(from, at, ask);
            if (no != null) return no;
            // An unprotected link is tried protected, as browsers do: the app allows no other
            if (!at.isHttps() && at.port() == 80) {
                at = at.newBuilder().scheme("https").port(443).build();
                if (at.equals(from)) return new Got(Refused.UNPROTECTED);    // sent from https back to its own http
            }
            long left = TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime());
            if (left <= 0) return new Got(Answer.TOO_SLOW);
            Object step = step(at, ask, left);
            if (step instanceof Got) return (Got) step;
            from = at;
            at = at.resolve((String) step);
        }
        return Got.failed(Answer.SITE_ERROR, 0);                             // sent round and round
    }

    /** The answer when {@code at} may not be asked for, or null. */
    static Got refused(HttpUrl from, HttpUrl at, Ask ask) {
        Refused no = refuse(from, at, ask);
        return no == null ? null : new Got(no, no == Refused.NOT_LISTED && from != null && NAME.matcher(at.host()).matches() ? at.host() : null);
    }

    /** Why {@code at} may not be asked for, or null. {@code from}: the page that sent us there, null for the first. */
    static Refused refuse(HttpUrl from, HttpUrl at, Ask ask) {
        if (at == null) return Refused.NOT_WEB;                              // HttpUrl reads http and https only
        if (!at.username().isEmpty() || !at.password().isEmpty()) return Refused.SIGN_IN;
        String host = at.host();
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")
                || host.endsWith(".internal") || host.endsWith(".home.arpa")) return Refused.HOME;
        if (ask.hosts == null) return null;
        boolean listed = false;
        for (String h : ask.hosts) {
            listed |= h.startsWith("*.") ? h.length() > 2 && host.length() >= h.length() && host.endsWith(h.substring(1)) : host.equals(h);
        }
        if (!listed) return Refused.NOT_LISTED;
        return from != null && from.isHttps() && !at.isHttps() ? Refused.UNPROTECTED : null;
    }

    /** One request: a {@link Got}, or the address (String) it is sent on to. */
    private Object step(HttpUrl at, Ask ask, long left) {
        Call call = client.newCall(new Request.Builder().url(at)
                .header("User-Agent", ask.agent)
                .header("Accept", ask.types.length == 0 ? "*/*" : String.join(", ", ask.types))
                .build());
        call.timeout().timeout(left, TimeUnit.MILLISECONDS);
        if (!ask.goingOn(call)) return new Got(Answer.STOPPED);
        CompletableFuture<Object> done = new CompletableFuture<>();
        ask.stop.thenAccept(done::complete);
        // On another thread, because looking up a name can hang and nothing can interrupt that
        call.enqueue(new Callback() {
            @Override public void onResponse(Call c, Response r) {
                try (Response open = r) {
                    done.complete(read(open, ask));
                } catch (IOException | RuntimeException e) {
                    done.complete(why(e));
                }
            }

            @Override public void onFailure(Call c, IOException e) {
                done.complete(why(e));
            }
        });
        try {
            return done.get(left, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            call.cancel();
            return new Got(online.now() ? Answer.TOO_SLOW : Answer.NO_INTERNET);
        } catch (InterruptedException e) {
            call.cancel();
            Thread.currentThread().interrupt();
            return new Got(Answer.STOPPED);
        } catch (ExecutionException e) {
            return Got.failed(Answer.SITE_ERROR, 0);
        }
    }

    private static Object read(Response r, Ask ask) throws IOException {
        int status = r.code() == 500 && r.message().matches("was \\d+") ? Integer.parseInt(r.message().substring(4)) : r.code();
        if (status == 429 || status == 503) return new Got(Answer.BUSY, null, status, wait(r), null, null, null, null);
        String to = r.header("Location");
        if (to != null && (status == 301 || status == 302 || status == 303 || status == 307 || status == 308)) return to;
        if (status != 200) return Got.failed(Answer.SITE_ERROR, status);
        MediaType kind = MediaType.parse(r.header("Content-Type", ""));
        String type = kind == null ? "" : (kind.type() + "/" + kind.subtype()).toLowerCase(Locale.ROOT);
        if (!wanted(type, ask.types)) return Got.failed(Answer.WRONG_TYPE, status);
        Buffer in = new Buffer();
        BufferedSource body = r.body().source();                             // unpacked already, so this counts what it holds
        while (body.read(in, 8192) != -1) {
            if (in.size() > ask.bytes) return Got.failed(Answer.TOO_BIG, status);
        }
        return new Got(Answer.OK, null, status, -1, r.request().url().toString(), type, kind == null ? null : kind.charset(), in.readByteArray());
    }

    private static boolean wanted(String type, String[] types) {
        for (String t : types) {
            if (t.endsWith("/*") ? type.startsWith(t.substring(0, t.length() - 1)) : type.equals(t)) return true;
        }
        return types.length == 0;
    }

    /** Retry-After is seconds, or a date. */
    private static long wait(Response r) {
        String v = r.header("Retry-After");
        if (v == null) return -1;
        try {
            return Math.max(0, Long.parseLong(v.trim()));
        } catch (NumberFormatException e) {
            Date d = r.headers().getDate("Retry-After");
            return d == null ? -1 : Math.max(0, (d.getTime() - System.currentTimeMillis() + 999) / 1000);
        }
    }

    private Got why(Throwable e) {
        if (has(e, HomeAddress.class)) return new Got(Refused.HOME);
        if (has(e, UnknownServiceException.class)) return new Got(Refused.UNPROTECTED);
        if (!online.now()) return new Got(Answer.NO_INTERNET);
        return e instanceof InterruptedIOException ? new Got(Answer.TOO_SLOW) : Got.failed(Answer.SITE_ERROR, 0);
    }

    private static boolean has(Throwable e, Class<?> kind) {
        List<Throwable> all = new ArrayList<>(Arrays.asList(e));
        for (int i = 0; i < all.size() && i < 50; i++) {
            Throwable t = all.get(i);
            if (kind.isInstance(t)) return true;
            if (t.getCause() != null) all.add(t.getCause());
            all.addAll(Arrays.asList(t.getSuppressed()));
        }
        return false;
    }
}
