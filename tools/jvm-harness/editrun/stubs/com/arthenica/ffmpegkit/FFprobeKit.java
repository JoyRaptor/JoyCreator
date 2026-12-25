package com.arthenica.ffmpegkit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Harness stand-in (run-editrun.sh ONLY): the PC's ffprobe. */
public final class FFprobeKit {
    public static FFprobeSession executeWithArguments(String[] a) {
        List<String> all = new ArrayList<>(Arrays.asList("ffprobe"));
        all.addAll(Arrays.asList(a));
        try {
            Process p = new ProcessBuilder(all).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            String s = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            p.waitFor();
            return new FFprobeSession(s);
        } catch (Exception e) {
            return new FFprobeSession("");
        }
    }
}
