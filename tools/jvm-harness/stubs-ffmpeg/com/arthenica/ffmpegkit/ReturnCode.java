package com.arthenica.ffmpegkit;

/** Harness stand-in (run-loudness.sh ONLY). */
public final class ReturnCode {
    private final int value;

    public ReturnCode(int value) { this.value = value; }

    public int getValue() { return value; }

    public static boolean isSuccess(ReturnCode rc) { return rc != null && rc.value == 0; }

    @Override public String toString() { return String.valueOf(value); }
}
