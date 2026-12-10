package com.fadcam.ui.faditor.ai.bridge;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * What the pairing screen tells the person to say or paste (BOT-6). The commands were checked against
 * Claude Code's and Codex's docs on 2026-10-28; those tools change often, so the plain-words line (which
 * the AI acts on itself) is the main path. Pure Java (BridgeTest).
 */
public final class BridgeWords {
    private BridgeWords() { }

    /** The sentence to say to Claude Code or Codex; it adds the server itself. Also what the QR holds. */
    @NonNull
    public static String sayThis(@NonNull String url, @NonNull String code) {
        return "Please connect to Joy Creator on my phone. It's an MCP server over HTTP at " + url
                + " and needs the header \"Authorization: Bearer " + code + "\". Add it as \"joycreator\".";
    }

    /** {title, text} pairs: the exact commands per AI (the pairing screen's tabs use them via pasteFor). */
    @NonNull
    public static List<String[]> commands(@NonNull String url, int port, @NonNull String code) {
        List<String[]> out = new ArrayList<>();
        out.add(new String[]{"Claude Code (in a terminal)",
                "claude mcp add --transport http joycreator " + url + " --header \"Authorization: Bearer " + code + "\""});
        out.add(new String[]{"Codex (in ~/.codex/config.toml, then set JOYCREATOR_CODE=" + code + ")",
                "[mcp_servers.joycreator]\nurl = \"" + url + "\"\nbearer_token_env_var = \"JOYCREATOR_CODE\""});
        out.add(new String[]{"Any other MCP app (OpenCode, Hermes…)",
                "HTTP (streamable) server: " + url + "\nHeader: Authorization: Bearer " + code});
        out.add(usb(port));
        return out;
    }

    /** {title, text}: the USB cable way, for a computer that isn't on the phone's Wi-Fi. */
    @NonNull
    public static String[] usb(int port) {
        return new String[]{"No shared Wi-Fi? A USB cable (needs adb on the computer)",
                "adb forward tcp:" + port + " tcp:" + port + "\nthen use http://localhost:" + port + "/mcp"};
    }

    /** The pairing screen's AI tabs (BOT6-e, owner's pick A3), in the order shown. */
    public static final ComputerAi.Kind[] TABS = {
            ComputerAi.Kind.CLAUDE_CODE, ComputerAi.Kind.CODEX, ComputerAi.Kind.OPENCODE, ComputerAi.Kind.HERMES};

    /**
     * {where it goes, what to paste} for one tab (owner's pick A4, the command half). Claude Code and Codex
     * get the commands checked on 10-28; OpenCode and Hermes get the plain server details, because their
     * config formats weren't checked (the sentence under the line covers them: they can add it themselves).
     */
    @NonNull
    public static String[] pasteFor(@NonNull ComputerAi.Kind ai, @NonNull String url, int port, @NonNull String code) {
        List<String[]> c = commands(url, port, code);
        switch (ai) {
            case CLAUDE_CODE: return new String[]{"Paste it in a terminal on your computer", c.get(0)[1]};
            case CODEX:       return new String[]{"Paste it into ~/.codex/config.toml, then set JOYCREATOR_CODE=" + code, c.get(1)[1]};
            default:          return new String[]{"Add it in " + ai.shown + " as a remote (HTTP) MCP server", c.get(2)[1]};
        }
    }

    /** The short sentence shown after "Or tell your AI:" (A4, the sentence half); its Copy gives {@link #sayThis}. */
    @NonNull
    public static String tellShort(@NonNull String url, @NonNull String code) {
        return "Connect to Joy Creator at " + url + ", code " + BridgeAuth.spaced(code);
    }
}
