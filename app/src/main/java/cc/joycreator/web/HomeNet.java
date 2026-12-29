package cc.joycreator.web;

import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which addresses are the phone itself or its home network, so that a link from outside can never reach them. Only an
 * address known to be out on the internet passes; everything else is refused, whatever name led to it. Plain Java.
 */
final class HomeNet {

    /** One of the phone's own addresses, and how many of its first bits its neighbours share. */
    static final class Own {
        final byte[] address;
        final int shared;

        Own(byte[] address, int shared) {
            this.address = address;
            this.shared = shared;
        }
    }

    /** IPv4 ranges that are not out on the internet: address, then how many bits count. */
    private static final int[][] CLOSED_4 = {
            {0, 0, 0, 0, 8}, {10, 0, 0, 0, 8}, {100, 64, 0, 0, 10}, {127, 0, 0, 0, 8}, {169, 254, 0, 0, 16},
            {172, 16, 0, 0, 12}, {192, 0, 0, 0, 24}, {192, 0, 2, 0, 24}, {192, 88, 99, 0, 24}, {192, 168, 0, 0, 16},
            {198, 18, 0, 0, 15}, {198, 51, 100, 0, 24}, {203, 0, 113, 0, 24}, {224, 0, 0, 0, 4}, {240, 0, 0, 0, 4}};

    /** A home is usually handed a /56 of IPv6 to share between its networks (guest Wi-Fi is one of them). */
    private static final int HOME_6 = 56;

    private HomeNet() { }

    /** True when {@code a} is out on the internet, and not one of {@code own} or a neighbour of one. */
    static boolean isOutside(InetAddress a, List<Own> own) {
        return a != null && isOutside(a.getAddress(), own);
    }

    static boolean isOutside(byte[] b, List<Own> own) {
        if (b.length == 16) {
            byte[] four = inside(b);
            if (four != null) return isOutside(four, own);
        }
        for (Own o : own) {
            int bits = o.address.length == 16 ? Math.min(o.shared, HOME_6) : o.shared;
            if (o.address.length == b.length && bits > 0 && same(b, o.address, bits)) return false;
        }
        if (b.length == 4) {
            for (int[] c : CLOSED_4) {
                if (same(b, new byte[]{(byte) c[0], (byte) c[1], (byte) c[2], (byte) c[3]}, c[4])) return false;
            }
            return true;
        }
        if (b.length != 16) return false;
        if ((b[0] & 0xE0) != 0x20) return false;                                          // the internet is 2000::/3
        int first = word(b, 0), second = word(b, 2);
        if (first == 0x2001 && (second < 0x0200 || second == 0x0db8)) return false;       // tunnels, tests, examples
        return !(first == 0x3fff && second < 0x1000);                                      // examples
    }

    /**
     * The IPv4 address an IPv6 one stands for, or null: ::ffff:a.b.c.d, the 64:ff9b:: form a phone network without IPv4
     * uses, and 2002::. Such an address is judged by where it really leads.
     */
    private static byte[] inside(byte[] b) {
        boolean zeros = true;
        for (int i = 0; i < 10; i++) zeros &= b[i] == 0;
        if (zeros && word(b, 10) == 0xffff) return at(b, 12);
        boolean known = word(b, 0) == 0x0064 && word(b, 2) == 0xff9b;
        for (int i = 4; i < 12; i++) known &= b[i] == 0;
        if (known) return at(b, 12);
        return word(b, 0) == 0x2002 ? at(b, 2) : null;
    }

    private static byte[] at(byte[] b, int i) {
        return new byte[]{b[i], b[i + 1], b[i + 2], b[i + 3]};
    }

    private static int word(byte[] b, int i) {
        return (b[i] & 0xff) << 8 | b[i + 1] & 0xff;
    }

    private static boolean same(byte[] a, byte[] b, int bits) {
        for (int i = 0; i < bits; i++) {
            if (((a[i / 8] ^ b[i / 8]) >> 7 - i % 8 & 1) != 0) return false;
        }
        return true;
    }

    /** The phone's own addresses now. Empty when it will not say: the fixed ranges still hold. */
    static List<Own> own() {
        List<Own> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InterfaceAddress a : n.getInterfaceAddresses()) {
                    if (a == null || a.getAddress() == null) continue;
                    byte[] b = a.getAddress().getAddress();
                    int bits = a.getNetworkPrefixLength();
                    out.add(new Own(b, bits > 0 && bits <= b.length * 8 ? bits : b.length * 8));
                }
            }
        } catch (Exception ignored) {
            // some phones refuse the list
        }
        return out;
    }
}
