package com.fadcam.streaming;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import fi.iki.elonen.NanoHTTPD;

/**
 * Runs each connection on its own thread, up to a limit (12-22). Without one, a stranger opening connections could use
 * up the phone's memory and stop a recording. Past the limit a new connection is closed at once.
 */
final class BoundedRunner implements NanoHTTPD.AsyncRunner {

    static final int MAX_CONNECTIONS = 64;

    private final Set<NanoHTTPD.ClientHandler> running = new HashSet<>();

    @Override
    public void exec(NanoHTTPD.ClientHandler client) {
        boolean full;
        synchronized (running) {
            full = running.size() >= MAX_CONNECTIONS;
            if (!full) running.add(client);
        }
        if (full) {
            client.close();
            return;
        }
        Thread t = new Thread(client, "Remote connection");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void closed(NanoHTTPD.ClientHandler client) {
        synchronized (running) {
            running.remove(client);
        }
    }

    @Override
    public void closeAll() {
        List<NanoHTTPD.ClientHandler> all;
        synchronized (running) {
            all = new ArrayList<>(running);
        }
        for (NanoHTTPD.ClientHandler c : all) c.close();
    }
}
