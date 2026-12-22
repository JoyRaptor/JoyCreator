package cc.joycreator.net;

import androidx.annotation.Nullable;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

/** This phone's own number on its Wi-Fi or hotspot: what someone types to reach it. */
public final class LanAddress {

    private LanAddress() {}

    /** Null without a Wi-Fi, hotspot or cable. Never the mobile network's or a VPN's number: nobody near can use those. */
    @Nullable
    public static String now() {
        String other = null;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint()) continue;
                String name = n.getName();
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) {
                        return a.getHostAddress();
                    }
                    if (!name.startsWith("rmnet") && !name.startsWith("ccmni") && !name.startsWith("seth")) {
                        other = a.getHostAddress();
                    }
                }
            }
        } catch (Exception e) {
            return null;
        }
        return other;
    }
}
