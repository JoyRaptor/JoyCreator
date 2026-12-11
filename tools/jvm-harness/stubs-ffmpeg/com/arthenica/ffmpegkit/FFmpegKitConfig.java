package com.arthenica.ffmpegkit;

/** Harness stand-in (run-loudness.sh ONLY): the content:// path is not exercised on the desktop. */
public final class FFmpegKitConfig {
    private FFmpegKitConfig() {}
    public static String getSafParameterForRead(android.content.Context ctx, android.net.Uri uri) { return null; }
}
