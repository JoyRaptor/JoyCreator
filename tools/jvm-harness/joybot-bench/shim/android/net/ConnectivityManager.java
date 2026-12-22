package android.net;

/**
 * Runtime shim (BOT1-a offline wording): the phone's connection service with no network at all. The bench's
 * Context hands it out only while {@code Context.benchOffline} is on; otherwise there is no connection service,
 * which NetCheck reads as "online" (as before).
 */
public class ConnectivityManager {
    public ConnectivityManager() { }

    /** No Wi-Fi, no mobile data. */
    public Network getActiveNetwork() { return null; }

    public NetworkCapabilities getNetworkCapabilities(Network network) { return null; }
}
