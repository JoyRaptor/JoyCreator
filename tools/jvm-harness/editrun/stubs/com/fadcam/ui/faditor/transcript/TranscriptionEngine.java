package com.fadcam.ui.faditor.transcript;

/** Harness stand-in: no speech model on this computer. */
public class TranscriptionEngine {
    public enum ModelType { FAST }
    public interface Callback { void onProgress(String s, float f); void onResult(Transcript t); void onError(String m); }
    public TranscriptionEngine(android.content.Context c) { }
    public ModelType anyReadyModel() { return ModelType.FAST; }
    public void transcribe(android.net.Uri u, long a, long b, ModelType m, Callback c) { c.onError("no speech model here"); }
    public void shutdown() { }
}
