package com.arthenica.ffmpegkit;

/** Harness stand-in (run-editrun.sh ONLY): one run of the PC's ffmpeg. */
public final class FFmpegSession implements Session {
    public interface Done { void apply(FFmpegSession s); }
    public interface Log { void apply(Object l); }
    public interface Stats { void apply(Statistics s); }
    private static final java.util.concurrent.atomic.AtomicLong IDS = new java.util.concurrent.atomic.AtomicLong();
    final long id = IDS.incrementAndGet();
    final String[] args;
    final Stats stats;
    volatile Process process;
    volatile boolean cancelled;
    ReturnCode rc;
    String logs = "";

    private FFmpegSession(String[] args, Stats stats) { this.args = args; this.stats = stats; }

    public static FFmpegSession create(String[] args) { return new FFmpegSession(args, null); }

    public static FFmpegSession create(String[] args, Done done, Log log, Stats stats) { return new FFmpegSession(args, stats); }

    @Override public long getSessionId() { return id; }

    public ReturnCode getReturnCode() { return rc; }

    public String getAllLogsAsString() { return logs; }
}
