package com.arthenica.ffmpegkit;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class FFmpegKit {
    /** The test's ffmpeg: writes the output path it is given, returns the exit code. */
    public static java.util.function.ToIntFunction<java.io.File> ffmpeg;
    public interface Done { void apply(FFmpegSession s); }
    public interface LogLine { void apply(Message m); }
    public interface Stats { void apply(Statistics s); }
    public static final class Message { public String getMessage() { return ""; } }
    public static final class Statistics { public long getSize() { return 0; } }
    public static void executeWithArgumentsAsync(String[] args, Done done, LogLine log, Stats stats) {
        new Thread(() -> done.apply(new FFmpegSession(new ReturnCode(
                ffmpeg.applyAsInt(new java.io.File(args[args.length - 1])))))).start();
    }
}
