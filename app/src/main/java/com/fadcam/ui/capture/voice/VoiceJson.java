package com.fadcam.ui.capture.voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Saves and loads a voice recording's state as JSON. Format version 1:
 * {"v":1,"segments":[{"file":..,"in":..,"out":..}],"bookmarks":[{"id":..,"at":..,"name":..,"newAudio":..}],"nextId":..}
 * Undo history is not saved. Loading anything but "v":1 fails with IllegalArgumentException.
 */
public final class VoiceJson {
    public static final int VERSION = 1;

    private VoiceJson() {}

    public static String write(VoiceState st) {
        StringBuilder o = new StringBuilder("{\"v\":").append(VERSION).append(",\"segments\":[");
        List<VoiceSegment> segs = st.take.plan();
        for (int k = 0; k < segs.size(); k++) {
            VoiceSegment s = segs.get(k);
            if (k > 0) o.append(',');
            o.append("{\"file\":");
            JsonMini.string(o, s.file);
            o.append(",\"in\":").append(s.inMs).append(",\"out\":").append(s.outMs).append('}');
        }
        o.append("],\"bookmarks\":[");
        List<VoiceBookmark> marks = st.bookmarks.all();
        for (int k = 0; k < marks.size(); k++) {
            VoiceBookmark b = marks.get(k);
            if (k > 0) o.append(',');
            o.append("{\"id\":").append(b.id).append(",\"at\":").append(b.atMs).append(",\"name\":");
            JsonMini.string(o, b.name);
            o.append(",\"newAudio\":").append(b.newAudio).append('}');
        }
        return o.append("],\"nextId\":").append(st.bookmarks.nextId).append('}').toString();
    }

    @SuppressWarnings("unchecked")
    public static VoiceState read(String json) {
        Object root = JsonMini.parse(json);
        if (!(root instanceof Map)) throw new IllegalArgumentException("not a voice recording");
        Map<String, Object> m = (Map<String, Object>) root;
        if (!Long.valueOf(VERSION).equals(m.get("v"))) throw new IllegalArgumentException("unknown version " + m.get("v"));
        List<VoiceSegment> segs = new ArrayList<>();
        for (Object o : list(m, "segments")) {
            Map<String, Object> s = (Map<String, Object>) o;
            segs.add(new VoiceSegment(text(s, "file"), num(s, "in"), num(s, "out")));
        }
        List<VoiceBookmark> marks = new ArrayList<>();
        for (Object o : list(m, "bookmarks")) {
            Map<String, Object> b = (Map<String, Object>) o;
            marks.add(new VoiceBookmark(num(b, "id"), num(b, "at"), text(b, "name"), Boolean.TRUE.equals(b.get("newAudio"))));
        }
        return new VoiceState(new VoiceTake(segs), new VoiceBookmarks(marks, num(m, "nextId")));
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (!(v instanceof List)) throw new IllegalArgumentException("missing " + k);
        return (List<Object>) v;
    }

    private static long num(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (!(v instanceof Long)) throw new IllegalArgumentException("missing " + k);
        return (Long) v;
    }

    private static String text(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (!(v instanceof String)) throw new IllegalArgumentException("missing " + k);
        return (String) v;
    }
}
