package cc.joycreator.net;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;

/**
 * A small web server a rude visitor cannot take down (12-22). Every server in the app that other machines can reach
 * builds on this one.
 *
 * <ul>
 * <li>It holds a fixed number of connections, each on its own thread. When they are all taken, whoever holds the most
 *     loses its oldest one, so a crowd from one machine never shuts another out, and a visitor that never reads its
 *     answer cannot keep a place for ever.</li>
 * <li>A visitor that hangs up in the middle of a request is let go. The library would otherwise read the same half
 *     request again and answer it over and over, which kept the phone busy (seen on the emulator).</li>
 * </ul>
 */
public abstract class SteadyServer extends NanoHTTPD {

    private final Places places;

    protected SteadyServer(int port, int atOnce, String threadName) {
        super(port);
        places = new Places(atOnce, threadName);
        setAsyncRunner(places);
    }

    /** Every answer goes out as written, with its length said once, by the library. */
    @Override
    protected boolean useGzipWhenAccepted(Response r) {
        return false;   // never zipped
    }

    @Override
    protected ClientHandler createClientHandler(Socket socket, InputStream in) {
        ClientHandler c = super.createClientHandler(socket, new HangUp(in, socket));
        places.from(c, socket.getInetAddress());
        return c;
    }

    /** Closes the line the moment the visitor has stopped sending. */
    private static final class HangUp extends FilterInputStream {
        private final Socket socket;

        HangUp(InputStream in, Socket socket) {
            super(in);
            this.socket = socket;
        }

        @Override
        public int read() throws IOException {
            return check(super.read());
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            return check(super.read(b, off, len));
        }

        private int check(int got) throws IOException {
            if (got == -1) socket.close();
            return got;
        }
    }

    private static final class Places implements AsyncRunner {
        private final int atOnce;
        private final String threadName;
        /** Who holds a place, oldest first. */
        private final Map<ClientHandler, String> held = new LinkedHashMap<>();
        private final Map<ClientHandler, String> arriving = new HashMap<>();

        Places(int atOnce, String threadName) {
            this.atOnce = atOnce;
            this.threadName = threadName;
        }

        synchronized void from(ClientHandler c, InetAddress a) {
            arriving.put(c, a == null ? "" : a.getHostAddress());
        }

        @Override
        public void exec(ClientHandler c) {
            ClientHandler out = null;
            synchronized (this) {
                String who = arriving.remove(c);
                if (who == null) who = "";
                if (held.size() >= atOnce) {
                    out = toLetGo(who);
                    held.remove(out);
                }
                held.put(c, who);
            }
            if (out != null) out.close();
            Thread t = new Thread(c, threadName);
            t.setDaemon(true);
            t.start();
        }

        /** The oldest connection of whoever holds the most, counting the one now arriving. */
        private ClientHandler toLetGo(String arrivingFrom) {
            Map<String, Integer> count = new HashMap<>();
            count.put(arrivingFrom, 1);
            for (String a : held.values()) {
                Integer n = count.get(a);
                count.put(a, n == null ? 1 : n + 1);
            }
            ClientHandler best = null;
            int most = 0;
            for (Map.Entry<ClientHandler, String> e : held.entrySet()) {
                int n = count.get(e.getValue());
                if (n > most) {
                    most = n;
                    best = e.getKey();
                }
            }
            return best;
        }

        @Override
        public synchronized void closed(ClientHandler c) {
            held.remove(c);
        }

        @Override
        public void closeAll() {
            List<ClientHandler> all;
            synchronized (this) {
                all = new ArrayList<>(held.keySet());
            }
            for (ClientHandler c : all) c.close();
        }
    }
}
