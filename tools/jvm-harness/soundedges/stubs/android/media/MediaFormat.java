package android.media;
public class MediaFormat {
    public static final String KEY_MIME = "mime", KEY_SAMPLE_RATE = "sample-rate", KEY_CHANNEL_COUNT = "channel-count", KEY_PCM_ENCODING = "pcm-encoding";
    private final java.util.Map<String, Object> m = new java.util.HashMap<>();
    MediaFormat with(String k, Object v) { m.put(k, v); return this; }
    public boolean containsKey(String k) { return m.containsKey(k); }
    public int getInteger(String k) { return (Integer) m.get(k); }
    public String getString(String k) { return (String) m.get(k); }
    public java.nio.ByteBuffer getByteBuffer(String k) { return null; }
}
