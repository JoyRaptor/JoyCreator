package com.arthenica.ffmpegkit;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class FFmpegSession {
    private final ReturnCode code;
    FFmpegSession(ReturnCode code) { this.code = code; }
    public ReturnCode getReturnCode() { return code; }
    public String getOutput() { return ""; }
}
