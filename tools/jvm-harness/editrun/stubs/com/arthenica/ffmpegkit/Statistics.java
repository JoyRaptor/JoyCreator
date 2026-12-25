package com.arthenica.ffmpegkit;

/** Harness stand-in (run-editrun.sh ONLY). */
public final class Statistics {
    private final long id;
    private final double time;
    Statistics(long id, double time) { this.id = id; this.time = time; }
    public long getSessionId() { return id; }
    public double getTime() { return time; }
}
