package com.arthenica.ffmpegkit;

/** Harness stand-in (run-editrun.sh ONLY). */
public final class ReturnCode {
    private final int value;
    ReturnCode(int value) { this.value = value; }
    public static boolean isSuccess(ReturnCode rc) { return rc != null && rc.value == 0; }
    @Override public String toString() { return String.valueOf(value); }
}
