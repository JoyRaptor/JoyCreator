package com.fadcam;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import cc.joycreator.log.LogBook;
import cc.joycreator.log.LogLine.Kind;

import java.io.File;
import java.util.Map;
import java.util.Set;

/** The door to the debug log ({@link LogBook}) under the name the whole app calls it by. {@link FLog} also tells Android. */
public class Log {

    public static void init(Context context) { LogBook.start(context); }

    public static void setDebugEnabled(boolean enabled) { LogBook.on(enabled); }

    /** A take began or ended. */
    public static void setRecordingActive(boolean active) { LogBook.add(Kind.NOTE, "Debug", "Recording active=" + active, null); }

    public static void d(String tag, String message) { LogBook.add(Kind.DEBUG, tag, message, null); }

    public static void i(String tag, String message) { LogBook.add(Kind.INFO, tag, message, null); }

    public static void v(String tag, String message) { LogBook.add(Kind.VERBOSE, tag, message, null); }

    public static void w(String tag, String message) { LogBook.add(Kind.WARN, tag, message, null); }

    /** Words and faults, in the order they come. */
    public static void e(String tag, Object... parts) {
        StringBuilder words = new StringBuilder();
        Throwable thrown = null;
        for (Object p : parts) {
            if (p instanceof String) words.append(p);
            else if (p instanceof Throwable) thrown = (Throwable) p;
        }
        LogBook.add(Kind.ERROR, tag, words.toString(), thrown);
    }

    /** All of the log as HTML, "" when there is none. Not on the main thread. */
    @NonNull public static String readLogAsHtml(Context context) { return LogBook.read(context); }

    /** The log's address for another app, or null when there is none. Not on the main thread. */
    @Nullable public static Uri getSharableLogUri(Context context) {
        Uri log = LogBook.find(context);
        if (log == null || !"file".equals(log.getScheme())) return log;
        try {
            return FileProvider.getUriForFile(context, context.getPackageName() + ".provider", new File(log.getPath()));
        } catch (IllegalArgumentException notShared) {
            return null;
        }
    }

    /** Whether an older log could not be cleaned of private things and is therefore not shared. Not on the main thread. */
    public static boolean oldLogLeft(Context context) { return LogBook.oldLeft(context); }

    /** The debug logs this app wrote and that are still there: address, and where a person finds it. Not on the main thread. */
    @NonNull public static Map<String, String> ownLogs(Context context) { return LogBook.all(context); }

    /** Deletes these of {@link #ownLogs} and no other file. Not on the main thread. */
    public static boolean deleteLogs(Context context, Set<String> which) { return LogBook.delete(context, which); }
}