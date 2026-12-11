package com.arthenica.ffmpegkit;

/** Harness stand-in (run-loudness.sh ONLY). */
public final class FFmpegSession {
    private final ReturnCode rc;
    private final String logs;

    FFmpegSession(ReturnCode rc, String logs) { this.rc = rc; this.logs = logs; }

    public ReturnCode getReturnCode() { return rc; }

    public String getAllLogsAsString() { return logs; }
}
