package com.fadcam.streaming;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.DhcpInfo;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import com.fadcam.Constants;

/**
 * "Trust this Wi-Fi" (owner 12-10): the opt-in, the saved network, and the phone's own reading of where it is now.
 * OFF by default. The decision itself is {@link RemoteTrust}; this class only gathers what the phone knows and
 * switches the opt-in off by itself on any other network. Never logs the network name.
 */
final class RemoteTrustStore {

    private static final String P_ON = "remote_trust_on";
    private static final String P_SSID = "remote_trust_ssid";
    private static final String P_GW = "remote_trust_gateway";

    private final Context context;
    private final SharedPreferences prefs;

    RemoteTrustStore(Context c) {
        this.context = c.getApplicationContext();
        this.prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    boolean isOn() {
        return prefs.getBoolean(P_ON, false);
    }

    /** The name of the Wi-Fi the phone is on, or null when it cannot be read. */
    String networkName() {
        String s = currentSsid();
        return RemoteTrust.known(s) ? s : null;
    }

    /** Switch on for the network the phone is on now. Refuses one it cannot read, and one without a password. */
    boolean trustThisNetwork() {
        String ssid = currentSsid(), gateway = currentGateway();
        if (!RemoteTrust.canTrust(ssid, gateway, currentLock())) return false;
        prefs.edit().putBoolean(P_ON, true).putString(P_SSID, ssid).putString(P_GW, gateway).apply();
        return true;
    }

    /** True when the Wi-Fi the phone is on has no password. */
    boolean onOpenNetwork() {
        return currentLock() == RemoteTrust.Lock.OPEN;
    }

    /** End the trust when the phone is on another network. Called whenever the network changes and on every request. */
    void endIfElsewhere() {
        if (isOn() && RemoteTrust.hasLeft(prefs.getString(P_SSID, null), prefs.getString(P_GW, null),
                currentSsid(), currentGateway(), currentLock())) {
            turnOff();
        }
    }

    void turnOff() {
        prefs.edit().putBoolean(P_ON, false).remove(P_SSID).remove(P_GW).apply();
    }

    /** True when this request may open without a code. Also switches the opt-in off after leaving the network. */
    boolean trusts(String requestIp) {
        endIfElsewhere();
        return isOn() && RemoteTrust.isTrusted(true, prefs.getString(P_SSID, null), prefs.getString(P_GW, null),
                currentSsid(), currentGateway(), currentLock(), phoneIp(), requestIp);
    }

    private WifiManager wifi() {
        return (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
    }

    @SuppressWarnings("deprecation")
    private String currentSsid() {
        try {
            WifiInfo i = wifi().getConnectionInfo();
            if (i == null || i.getSSID() == null) return null;
            String s = i.getSSID();
            if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    /** Whether the Wi-Fi the phone is on has a password. Android says so itself from 12; before that, the last scan. */
    @SuppressWarnings({"deprecation", "MissingPermission"})
    private RemoteTrust.Lock currentLock() {
        try {
            WifiInfo i = wifi().getConnectionInfo();
            if (i == null) return RemoteTrust.Lock.UNKNOWN;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                switch (i.getCurrentSecurityType()) {
                    case WifiInfo.SECURITY_TYPE_OPEN:
                    case WifiInfo.SECURITY_TYPE_OWE:       // encrypted, but still open to anyone
                        return RemoteTrust.Lock.OPEN;
                    case WifiInfo.SECURITY_TYPE_UNKNOWN:
                        return RemoteTrust.Lock.UNKNOWN;
                    default:
                        return RemoteTrust.Lock.SECURED;
                }
            }
            for (ScanResult r : wifi().getScanResults()) {
                if (r.BSSID != null && r.BSSID.equals(i.getBSSID())) {
                    String c = r.capabilities == null ? "" : r.capabilities;
                    return c.contains("WPA") || c.contains("SAE") || c.contains("EAP") || c.contains("PSK")
                            ? RemoteTrust.Lock.SECURED : RemoteTrust.Lock.OPEN;
                }
            }
        } catch (Exception e) {
            // no permission or no Wi-Fi: unknown, so not trusted
        }
        return RemoteTrust.Lock.UNKNOWN;
    }

    @SuppressWarnings("deprecation")
    private String currentGateway() {
        try {
            DhcpInfo d = wifi().getDhcpInfo();
            return d == null || d.gateway == 0 ? null : ip(d.gateway);
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private String phoneIp() {
        try {
            DhcpInfo d = wifi().getDhcpInfo();
            return d == null || d.ipAddress == 0 ? null : ip(d.ipAddress);
        } catch (Exception e) {
            return null;
        }
    }

    /** DhcpInfo holds addresses little-endian. */
    private static String ip(int a) {
        return (a & 0xff) + "." + ((a >> 8) & 0xff) + "." + ((a >> 16) & 0xff) + "." + ((a >> 24) & 0xff);
    }
}
