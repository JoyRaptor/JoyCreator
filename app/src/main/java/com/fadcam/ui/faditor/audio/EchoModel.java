package com.fadcam.ui.faditor.audio;

/**
 * VOX-2: a 16 kHz speech model that takes room echo (and some noise) out of a voice: whole buffer in,
 * same-length buffer out, time-aligned. {@link OrtEchoModel} is LocalVQE v1.2; the harness swaps in fakes.
 */
public interface EchoModel extends AutoCloseable {
    float[] run(float[] mic16k) throws Exception;

    @Override
    void close();
}
