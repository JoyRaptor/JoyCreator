package cc.joycreator.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The person's one web address: a folder with a list file in it. It may hold a private token, so only
 * {@link #place()} is ever shown, and printing it shows no more than that.
 */
public final class LibraryAddress {

    /** The list the app looks for when the address names a folder. */
    public static final String LIST = "joy-library.txt";

    /** A test's stand-in website on this phone, the only plain http there is. Nothing else sets it. */
    public static volatile int standInPort = -1;

    private final String scheme, host, port, folder, list, query;
    /** The person typed http; it was made https, and if that fails they are told so. */
    public final boolean typedHttp;

    private LibraryAddress(String scheme, String host, String port, String folder, String list, String query, boolean typedHttp) {
        this.scheme = scheme;
        this.host = host;
        this.port = port;
        this.folder = folder;
        this.list = list;
        this.query = query;
        this.typedHttp = typedHttp;
    }

    @NonNull
    public static LibraryAddress read(@NonNull String typed) throws LibraryTrouble {
        String s = typed.trim();
        String scheme = "https";
        boolean typedHttp = false;
        int colon = s.indexOf("://");
        if (colon >= 0) {
            String said = s.substring(0, colon).toLowerCase(Locale.ROOT);
            if (!said.equals("https") && !said.equals("http")) throw bad();
            typedHttp = said.equals("http");
            s = s.substring(colon + 3);
        }
        if (s.isEmpty() || s.indexOf('\\') >= 0) throw bad();
        for (int i = 0; i < s.length(); i++) if (Character.isWhitespace(s.charAt(i)) || Character.isISOControl(s.charAt(i))) throw bad();
        int hash = s.indexOf('#');
        if (hash >= 0) s = s.substring(0, hash);
        int ask = s.indexOf('?');
        String query = ask < 0 ? "" : encode(s.substring(ask), "?&=/:;,+%@!$'()*");
        if (ask >= 0) s = s.substring(0, ask);
        int slash = s.indexOf('/');
        String door = slash < 0 ? s : s.substring(0, slash);
        String path = slash < 0 ? "/" : s.substring(slash);

        if (door.indexOf('@') >= 0) throw new LibraryTrouble(LibraryTrouble.Kind.HAS_PASSWORD);
        if (door.startsWith("[")) throw new LibraryTrouble(LibraryTrouble.Kind.HOME_NETWORK);   // a bare number of the new kind: nobody's website
        String port = "";
        int at = door.lastIndexOf(':');
        if (at >= 0) {
            port = door.substring(at + 1);
            if (!port.matches("\\d{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535) throw bad();
            door = door.substring(0, at);
        }
        String host;
        try {
            host = IDN.toASCII(door).toLowerCase(Locale.ROOT).replaceFirst("\\.$", "");
        } catch (IllegalArgumentException e) {
            throw bad();
        }
        if (!host.matches("[a-z0-9_-]+(\\.[a-z0-9_-]+)*")) throw bad();
        if (host.equals("127.0.0.1") && standInPort > 0 && port.equals(String.valueOf(standInPort))) scheme = "http";
        else if (atHome(host)) throw new LibraryTrouble(LibraryTrouble.Kind.HOME_NETWORK);

        for (String part : path.split("/")) if (part.replaceAll("(?i)%2e", ".").equals("..")) throw bad();
        path = encode(path, "/%:@!$&'()*+,;=");
        String list = LIST;
        String last = path.substring(path.lastIndexOf('/') + 1);
        String low = last.toLowerCase(Locale.ROOT);
        if (low.endsWith(".txt")) list = last;
        if (low.endsWith(".txt") || low.endsWith(".html") || low.endsWith(".htm")) path = path.substring(0, path.length() - last.length());
        else if (!last.isEmpty()) path += "/";
        return new LibraryAddress(scheme, host, port.isEmpty() ? "" : ":" + port, path, list, query, typedHttp);
    }

    /** At home, on this phone, or a number written so that it doesn't look like either. The fetcher looks again at where a name leads. */
    private static boolean atHome(@NonNull String host) {
        String[] p = host.split("\\.");
        String last = p[p.length - 1];
        if (p.length == 1 || last.matches("local|localhost|lan|home|internal|intranet|arpa")) return true;
        if (!last.matches("\\d.*")) return false;   // no website's name ends in a number
        int[] n = new int[4];
        if (p.length != 4) return true;
        for (int i = 0; i < 4; i++) {
            if (!p[i].matches("0|[1-9]\\d{0,2}") || (n[i] = Integer.parseInt(p[i])) > 255) return true;
        }
        return n[0] == 0 || n[0] == 10 || n[0] == 127 || n[0] >= 224 || n[0] == 169 && n[1] == 254 || n[0] == 192 && n[1] == 168
                || n[0] == 172 && n[1] >= 16 && n[1] <= 31 || n[0] == 100 && n[1] >= 64 && n[1] <= 127;
    }

    /** Every letter a web address can't hold as it is, or that isn't in {@code asIs}, written in its code. */
    @NonNull
    private static String encode(@NonNull String s, @NonNull String asIs) {
        StringBuilder b = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (x & 0xff);
            boolean plain = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "-._~".indexOf(c) >= 0;
            if (plain || asIs.indexOf(c) >= 0) b.append(c);
            else b.append(String.format(Locale.ROOT, "%%%02X", (int) c));
        }
        return b.toString();
    }

    @NonNull
    private static LibraryTrouble bad() { return new LibraryTrouble(LibraryTrouble.Kind.BAD_ADDRESS); }

    /** The list's own name, so a list that names itself is not a mistake. */
    @NonNull
    String listName() { return list; }

    @NonNull
    public String listUrl() { return scheme + "://" + host + port + folder + list + query; }

    /** Where a file the list names is: {@code path} is a file's name, never an address. */
    @NonNull
    public String fileUrl(@NonNull String path) { return scheme + "://" + host + port + folder + encode(path, "/") + query; }

    /** The website's name: all that is ever shown. */
    @NonNull
    public String place() { return host; }

    /**
     * This address on {@code other}, when that is the same name with or without "www." and nothing else; null for every
     * other website. Only for the person to say yes to: the address goes along whole, its token too.
     */
    @Nullable
    public LibraryAddress twin(@Nullable String other) {
        if (other == null || !port.isEmpty() || host.matches("[0-9.]+")) return null;
        String o = other.toLowerCase(Locale.ROOT);
        boolean twins = host.startsWith("www.") ? o.equals(host.substring(4)) && o.indexOf('.') > 0 : o.equals("www." + host);
        return twins ? new LibraryAddress(scheme, o, port, folder, list, query, typedHttp) : null;
    }

    /** To be kept by {@link LibraryMemory}, and nowhere else. */
    @NonNull
    public String whole() { return listUrl(); }

    @NonNull
    @Override
    public String toString() { return "LibraryAddress(" + host + ")"; }
}
