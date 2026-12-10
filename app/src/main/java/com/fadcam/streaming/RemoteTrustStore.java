package com.fadcam.streaming;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.DhcpInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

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

    /** Switch on for the network the phone is on now. Refuses (false) when the phone cannot read its network name. */
    boolean trustThisNetwork() {
        String ssid = currentSsid();
        if (!RemoteTrust.known(ssid)) return false;
        prefs.edit().putBoolean(P_ON, true).putString(P_SSID, ssid).putString(P_GW, currentGateway()).apply();
        return true;
    }

    void turnOff() {
        prefs.edit().putBoolean(P_ON, false).remove(P_SSID).remove(P_GW).apply();
    }

    /** True when this request may open without a code. Also switches the opt-in off after leaving the network. */
    boolean trusts(String requestIp) {
        if (!isOn()) return false;
        String ssid = currentSsid();
        if (RemoteTrust.known(ssid) && !ssid.equals(prefs.getString(P_SSID, null))) {
            turnOff(); // a different network: the opt-in does not carry over
            return false;
        }
        return RemoteTrust.isTrusted(true, prefs.getString(P_SSID, null), prefs.getString(P_GW, null),
                ssid, currentGateway(), phoneIp(), requestIp);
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
