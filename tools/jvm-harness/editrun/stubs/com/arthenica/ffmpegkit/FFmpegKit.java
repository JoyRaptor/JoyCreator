package com.arthenica.ffmpegkit;

/** Harness stand-in (run-editrun.sh ONLY). */
public final class FFmpegKit {
    public static FFmpegSession executeWithArguments(String[] a) {
        FFmpegSession s = FFmpegSession.create(a);
        FFmpegKitConfig.ffmpegExecute(s);
        return s;
    }

    public static FFmpegSession executeWithArgumentsAsync(String[] a, FFmpegSession.Done done) {
        FFmpegSession s = FFmpegSession.create(a);
        new Thread(() -> { FFmpegKitConfig.ffmpegExecute(s); done.apply(s); }).start();
        return s;
    }

    public static FFmpegSession execute(String cmd) { return executeWithArguments(FFmpegKitConfig.parseArguments(cmd)); }

    public static void cancel(long id) {
        FFmpegSession s = FFmpegKitConfig.RUNNING.get(id);
        if (s == null) return;
        s.cancelled = true;
        if (s.process != null) s.process.destroy();
    }
}
