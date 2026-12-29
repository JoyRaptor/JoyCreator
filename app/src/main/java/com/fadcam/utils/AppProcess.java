package com.fadcam.utils;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * An export runs in a process of its own (":export"), which starts the whole {@code Application} a second time beside the
 * app. Work that must happen once (chores at the start, writing into the person's folder) asks here first.
 */
public final class AppProcess {

    private AppProcess() {}

    /** True in the app itself; false in the export's process. When it cannot be told: true. */
    public static boolean isMain(@NonNull Context c) {
        String name = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? Application.getProcessName() : fromProc();
        return isMain(name, c.getPackageName());
    }

    public static boolean isMain(String process, String app) {
        return process == null || process.isEmpty() || process.equals(app);
    }

    /** Before Android 9 the name is only in the system's own file, ended by a zero. */
    private static String fromProc() {
        try (FileInputStream in = new FileInputStream("/proc/self/cmdline")) {
            byte[] b = new byte[256];
            int n = 0, got;
            while (n < b.length && (got = in.read(b, n, b.length - n)) > 0) n += got;
            int end = 0;
            while (end < n && b[end] != 0) end++;
            return new String(b, 0, end, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
