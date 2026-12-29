package cc.joycreator.web;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.net.InetAddress;
import java.util.Arrays;

/** The {@link SafeFetch} the app uses. Making it opens nothing. */
public final class SafeFetches {

    private SafeFetches() { }

    public static SafeFetch forPhone(Context context) {
        Context app = context.getApplicationContext();
        return new SafeFetch(() -> online(app), host -> Arrays.asList(InetAddress.getAllByName(host)), WebDoor.standInPort());
    }

    /** Android has seen this connection reach the internet. */
    private static boolean online(Context c) {
        ConnectivityManager m = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network n = m == null ? null : m.getActiveNetwork();
        NetworkCapabilities can = n == null ? null : m.getNetworkCapabilities(n);
        return can != null && can.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
}
