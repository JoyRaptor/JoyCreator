package com.arthenica.ffmpegkit;

/** Harness stand-in (run-loudness.sh ONLY). */
public final class FFmpegSession {
    ReturnCode rc;
    String logs;
    String[] args;

    FFmpegSession(ReturnCode rc, String logs) { this.rc = rc; this.logs = logs; }

    public static FFmpegSession create(String[] args) {
        FFmpegSession s = new FFmpegSession(null, "");
        s.args = args;
        return s;
    }

    public ReturnCode getReturnCode() { return rc; }

    public String getAllLogsAsString() { return logs; }
}
