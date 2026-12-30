package com.arthenica.ffmpegkit;

/** Harness stand-in (run-loudness.sh ONLY): the content:// path is not exercised on the desktop. */
public final class FFmpegKitConfig {
    private FFmpegKitConfig() {}
    public static String getSafParameterForRead(android.content.Context ctx, android.net.Uri uri) { return null; }
    public static String[] parseArguments(String cmd) { return FFmpegKit.split(cmd).toArray(new String[0]); }
    public static void ffmpegExecute(FFmpegSession s) {
        FFmpegSession done = FFmpegKit.run(java.util.Arrays.asList(s.args));
        s.rc = done.rc;
        s.logs = done.logs;
    }
}
