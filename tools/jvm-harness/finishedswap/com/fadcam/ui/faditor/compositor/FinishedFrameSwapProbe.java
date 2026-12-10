package com.fadcam.ui.faditor.compositor;

import java.util.List;

/** Harness-only door into the package-private {@link FinishedFrameSwap} (FinishedFrameSwapTest). */
public final class FinishedFrameSwapProbe {
    private final FinishedFrameSwap s;

    /** Records "finish" and "swap" into {@code calls}; the fake clock jumps {@code gpuNs} across finish. */
    public FinishedFrameSwapProbe(List<String> calls, long[] clock, long gpuNs) {
        s = new FinishedFrameSwap(new FinishedFrameSwap.Gl() {
            @Override public void finish() { calls.add("finish"); clock[0] += gpuNs; }
            @Override public boolean swap() { calls.add("swap"); return true; }
        });
    }

    public boolean swap(long[] clock) { return s.swap(() -> clock[0]); }
    public long avgWaitNs() { return s.avgWaitNs(); }
    public long maxWaitNs() { return s.maxWaitNs(); }
}
