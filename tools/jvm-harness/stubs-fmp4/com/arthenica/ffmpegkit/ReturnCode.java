package com.arthenica.ffmpegkit;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class ReturnCode {
    private final int value;
    ReturnCode(int value) { this.value = value; }
    public static boolean isSuccess(ReturnCode c) { return c.value == 0; }
}
