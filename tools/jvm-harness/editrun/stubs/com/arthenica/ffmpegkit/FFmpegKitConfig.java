package com.arthenica.ffmpegkit;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Harness stand-in (run-editrun.sh ONLY): the PC's ffmpeg, with its progress as the statistics the phone's gives. */
public final class FFmpegKitConfig {
    static final Map<Long, FFmpegSession> RUNNING = new ConcurrentHashMap<>();
    /** Every command that ran, for the test to look at. */
    public static final List<String> RAN = java.util.Collections.synchronizedList(new ArrayList<>());
    /** Called at each progress line, for the test to change something meanwhile. */
    public static volatile Runnable whileRunning;

    public static String getSafParameterForRead(android.content.Context c, android.net.Uri u) { return null; }
    public static String registerNewFFmpegPipe(android.content.Context c) { throw new UnsupportedOperationException(); }
    public static void closeFFmpegPipe(String p) { }

    public static String[] parseArguments(String cmd) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"([^\"]*)\"|'([^']*)'|(\\S+)").matcher(cmd);
        while (m.find()) out.add(m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3));
        return out.toArray(new String[0]);
    }

    /** Windows takes 32000 characters on a command line and the phone (in its own process) any number: long filters go in a file. */
    private static void inFiles(List<String> all) {
        for (int i = 1; i < all.size(); i++) {
            if (all.get(i).length() < 6000) continue;
            String o = all.get(i - 1);
            String to = o.equals("-filter_complex") ? "-filter_complex_script" : o.equals("-vf") ? "-filter_script:v" : o.equals("-af") ? "-filter_script:a" : null;
            if (to == null) continue;
            try {
                java.io.File f = java.io.File.createTempFile("editrun", ".txt");
                f.deleteOnExit();
                java.nio.file.Files.write(f.toPath(), all.get(i).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                all.set(i - 1, to);
                all.set(i, f.getPath());
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }
    }

    public static void ffmpegExecute(FFmpegSession s) {
        List<String> all = new ArrayList<>(Arrays.asList("ffmpeg", "-hide_banner", "-progress", "pipe:1", "-stats_period", "0.1"));
        all.addAll(Arrays.asList(s.args));
        inFiles(all);
        RAN.add(String.join(" ", s.args));
        RUNNING.put(s.id, s);
        try {
            if (s.cancelled) { s.rc = new ReturnCode(255); return; }
            Process p = new ProcessBuilder(all).redirectErrorStream(true).start();
            s.process = p;
            if (s.cancelled) p.destroy();
            StringBuilder log = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                for (String l; (l = r.readLine()) != null; ) {
                    if (l.startsWith("out_time_us=") && !l.endsWith("N/A")) {
                        if (whileRunning != null) whileRunning.run();
                        if (s.stats != null) s.stats.apply(new Statistics(s.id, Long.parseLong(l.substring(12)) / 1000.0));
                    } else if (!l.matches("[a-z_0-9]+=.*")) log.append(l).append('\n');
                }
            }
            s.rc = new ReturnCode(s.cancelled ? 255 : p.waitFor());
            s.logs = log.toString();
        } catch (Exception e) {
            s.rc = new ReturnCode(255);
            s.logs = String.valueOf(e);
        } finally {
            RUNNING.remove(s.id);
        }
    }
}
