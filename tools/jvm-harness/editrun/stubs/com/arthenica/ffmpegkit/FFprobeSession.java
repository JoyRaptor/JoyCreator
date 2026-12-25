package com.arthenica.ffmpegkit;

/** Harness stand-in (run-editrun.sh ONLY). */
public final class FFprobeSession {
    private final String out;
    FFprobeSession(String out) { this.out = out; }
    public String getOutput() { return out; }
}
