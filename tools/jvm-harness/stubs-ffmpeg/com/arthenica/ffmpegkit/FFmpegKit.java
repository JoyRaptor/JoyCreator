package com.arthenica.ffmpegkit;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Harness stand-in (run-loudness.sh ONLY): runs the desktop ffmpeg on the same command line the app hands FFmpegKit,
 * so the app's real commands and log parsing meet a real ffmpeg. Arguments are split the way FFmpegKit does
 * (spaces, with double or single quotes grouping).
 */
public final class FFmpegKit {
    private FFmpegKit() {}

    static List<String> split(String cmd) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        boolean any = false;
        for (char c : cmd.toCharArray()) {
            if (quote != 0) { if (c == quote) quote = 0; else cur.append(c); }
            else if (c == '"' || c == '\'') { quote = c; any = true; }
            else if (c == ' ') { if (any || cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); any = false; } }
            else cur.append(c);
        }
        if (any || cur.length() > 0) out.add(cur.toString());
        return out;
    }

    public static FFmpegSession execute(String cmd) { return run(split(cmd)); }

    static FFmpegSession run(List<String> command) {
        List<String> args = new ArrayList<>();
        args.add(System.getProperty("harness.ffmpeg", "ffmpeg"));
        args.add("-hide_banner");
        args.addAll(command);
        try {
            Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = p.getInputStream()) { in.transferTo(buf); }
            return new FFmpegSession(new ReturnCode(p.waitFor()), buf.toString("UTF-8"));
        } catch (Exception e) {
            return new FFmpegSession(new ReturnCode(255), String.valueOf(e));
        }
    }
}
