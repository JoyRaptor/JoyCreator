package com.fadcam.ui.faditor.ai.bridge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * The AIs on a person's own computer that Joybot's chat can talk to (BOT-6, the talk half), and where
 * on the home network they are. Only home addresses are accepted: the owner's rule is that nothing
 * goes through anyone else, and a password over plain http must not cross the internet. Pure Java
 * (TalkTest).
 *
 * <p>Claude Code and Codex are listed so Joybot can say plainly why he doesn't start them yet (their
 * makers haven't said in writing that an app may: S17 on the roadmap). Their tools half works.</p>
 */
public final class ComputerAi {
    private ComputerAi() { }

    public enum Kind {
        /** {@code opencode serve}: a local HTTP server (default port 4096). */
        OPENCODE("OpenCode", 4096, true),
        /** Hermes Agent's API server ({@code hermes gateway}, default port 8642). */
        HERMES("Hermes", 8642, true),
        CLAUDE_CODE("Claude Code", 0, false),
        CODEX("Codex", 0, false);

        @NonNull public final String shown;
        public final int port;
        /** Joybot can send it a message himself. */
        public final boolean canTalk;

        Kind(@NonNull String shown, int port, boolean canTalk) {
            this.shown = shown;
            this.port = port;
            this.canTalk = canTalk;
        }

        @Nullable
        public static Kind named(@Nullable String name) {
            if (name == null) return null;
            for (Kind k : values()) if (k.name().equals(name)) return k;
            return null;
        }
    }

    /**
     * What the person typed as the computer's address ("192.168.1.20", "10.0.0.5:5000",
     * "http://studio-pc.local:4096/", "usb") as the server's base ("http://192.168.1.20:4096"), or null
     * when it isn't a home address.
     */
    @Nullable
    public static String address(@Nullable String typed, @NonNull Kind kind) {
        if (typed == null) return null;
        String t = typed.trim().toLowerCase(Locale.US);
        if (t.equals("usb") || t.equals("cable") || t.equals("usb cable") || t.equals("the cable")) t = "127.0.0.1";
        if (t.startsWith("https://")) return null;
        if (t.startsWith("http://")) t = t.substring(7);
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        if (t.isEmpty() || t.contains("/") || t.contains(" ") || t.contains("@")) return null;
        String host = t;
        int port = kind.port;
        int colon = t.lastIndexOf(':');
        if (colon > 0 && t.indexOf(':') == colon) {
            host = t.substring(0, colon);
            try {
                port = Integer.parseInt(t.substring(colon + 1));
            } catch (NumberFormatException e) {
                return null;
            }
            if (port < 1 || port > 65535) return null;
        }
        if (port <= 0 || !isHome(host)) return null;
        return "http://" + host + ":" + port;
    }

    /** A loopback, private (RFC 1918), link-local or ".local" name: never the internet. */
    public static boolean isHome(@NonNull String host) {
        String h = host.toLowerCase(Locale.US);
        if (h.equals("localhost")) return true;
        if (h.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?\\.local")) return true;
        if (!h.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return false;
        String[] p = h.split("\\.");
        int[] o = new int[4];
        for (int i = 0; i < 4; i++) {
            o[i] = Integer.parseInt(p[i]);
            if (o[i] > 255) return false;
        }
        return o[0] == 127 || o[0] == 10
                || (o[0] == 192 && o[1] == 168)
                || (o[0] == 172 && o[1] >= 16 && o[1] <= 31)
                || (o[0] == 169 && o[1] == 254);
    }
}
