package cc.joycreator.fleet;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Map;

/**
 * Phones on the same Wi-Fi finding each other (pick A3). A phone says its name out loud only while "Join as a camera"
 * is open. What is heard is a hint of where to knock, never proof of who is there: {@link FleetLine} checks that.
 */
final class FleetFinder {

    interface Listener {
        /** A phone with "Join as a camera" open. Main thread. */
        void onPhone(@NonNull String id, @NonNull String name, @NonNull String host, int port);

        void onGone(@NonNull String id);
    }

    private static final String TAG = "FleetFinder", TYPE = "_joycreator-cam._tcp.";

    private final NsdManager nsd;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private NsdManager.RegistrationListener saying;
    @Nullable private NsdManager.DiscoveryListener hearing;
    @Nullable private Listener listener;
    private final ArrayDeque<NsdServiceInfo> toAsk = new ArrayDeque<>();
    private boolean asking;

    FleetFinder(@NonNull Context c) {
        nsd = (NsdManager) c.getApplicationContext().getSystemService(Context.NSD_SERVICE);
    }

    /** Say "this phone can be a camera". */
    void say(@NonNull String id, @NonNull String name, int port) {
        if (nsd == null || saying != null) return;
        NsdServiceInfo i = new NsdServiceInfo();
        i.setServiceName("joy-" + id);
        i.setServiceType(TYPE);
        i.setPort(port);
        i.setAttribute("n", name);
        saying = new NsdManager.RegistrationListener() {
            @Override
            public void onRegistrationFailed(NsdServiceInfo s, int code) {
                FLog.w(TAG, "cannot be found by name: " + code);
            }

            @Override
            public void onUnregistrationFailed(NsdServiceInfo s, int code) {
            }

            @Override
            public void onServiceRegistered(NsdServiceInfo s) {
            }

            @Override
            public void onServiceUnregistered(NsdServiceInfo s) {
            }
        };
        try {
            nsd.registerService(i, NsdManager.PROTOCOL_DNS_SD, saying);
        } catch (Exception e) {
            saying = null;
        }
    }

    void hush() {
        if (saying != null) {
            try {
                nsd.unregisterService(saying);
            } catch (Exception ignored) {
                // never got as far as being registered
            }
        }
        saying = null;
    }

    void listen(@NonNull Listener l) {
        listener = l;
        if (nsd == null || hearing != null) return;
        hearing = new NsdManager.DiscoveryListener() {
            @Override
            public void onStartDiscoveryFailed(String type, int code) {
                FLog.w(TAG, "cannot look for phones: " + code);
                main.post(() -> hearing = null);
            }

            @Override
            public void onStopDiscoveryFailed(String type, int code) {
            }

            @Override
            public void onDiscoveryStarted(String type) {
            }

            @Override
            public void onDiscoveryStopped(String type) {
            }

            @Override
            public void onServiceFound(NsdServiceInfo s) {
                main.post(() -> {
                    if (idOf(s) == null || toAsk.size() > 16) return;
                    toAsk.add(s);
                    askNext();
                });
            }

            @Override
            public void onServiceLost(NsdServiceInfo s) {
                String id = idOf(s);
                if (id != null) main.post(() -> {
                    if (listener != null) listener.onGone(id);
                });
            }
        };
        try {
            nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, hearing);
        } catch (Exception e) {
            hearing = null;
        }
    }

    void deaf() {
        listener = null;
        toAsk.clear();
        if (hearing != null) {
            try {
                nsd.stopServiceDiscovery(hearing);
            } catch (Exception ignored) {
                // was not running
            }
        }
        hearing = null;
    }

    /** Older Androids answer one question at a time. */
    private void askNext() {
        if (asking || toAsk.isEmpty()) return;
        asking = true;
        try {
            nsd.resolveService(toAsk.poll(), new NsdManager.ResolveListener() {
                @Override
                public void onResolveFailed(NsdServiceInfo s, int code) {
                    main.post(FleetFinder.this::asked);
                }

                @Override
                public void onServiceResolved(NsdServiceInfo s) {
                    String id = idOf(s);
                    InetAddress at = s.getHost();
                    Map<String, byte[]> said = s.getAttributes();
                    byte[] n = said == null ? null : said.get("n");
                    String name = FleetGuard.cleanName(n == null ? null : new String(n, StandardCharsets.UTF_8));
                    int port = s.getPort();
                    main.post(() -> {
                        if (id != null && at instanceof Inet4Address && listener != null) {
                            listener.onPhone(id, name, at.getHostAddress(), port);
                        }
                        asked();
                    });
                }
            });
        } catch (Exception e) {
            asked();
        }
    }

    private void asked() {
        asking = false;
        askNext();
    }

    @Nullable
    private static String idOf(NsdServiceInfo s) {
        String n = s == null ? null : s.getServiceName();
        if (n == null || !n.startsWith("joy-") || n.length() < 36) return null;
        String id = n.substring(4, 36);
        return FleetGuard.isId(id) ? id : null;
    }

    /** This phone's number on its Wi-Fi, to type on the other phone when it cannot be found by name; or null. */
    @Nullable
    static String address() {
        String other = null;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    if (n.getName().startsWith("wlan") || n.getName().startsWith("ap") || n.getName().startsWith("swlan")) {
                        return a.getHostAddress();
                    }
                    if (!n.getName().startsWith("rmnet") && !n.getName().startsWith("ccmni")) other = a.getHostAddress();
                }
            }
        } catch (Exception e) {
            return null;
        }
        return other;
    }
}
