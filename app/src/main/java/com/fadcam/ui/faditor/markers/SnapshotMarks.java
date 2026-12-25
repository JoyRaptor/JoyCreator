package com.fadcam.ui.faditor.markers;

import androidx.annotation.NonNull;

/** Puts the timeline's marks into a project's text without reading the whole project again: an hour of film is megabytes. */
public final class SnapshotMarks {

    private SnapshotMarks() {}

    /**
     * {@code projectJson} (one JSON object) with {@code marksJson} added as its last member {@code key}.
     *
     * @throws IllegalArgumentException when either is no JSON object
     */
    @NonNull
    public static String with(@NonNull String projectJson, @NonNull String key, @NonNull String marksJson) {
        String marks = marksJson.trim();
        int end = projectJson.length() - 1;
        while (end >= 0 && Character.isWhitespace(projectJson.charAt(end))) end--;
        if (end < 1 || projectJson.charAt(end) != '}' || !marks.startsWith("{") || !marks.endsWith("}")) {
            throw new IllegalArgumentException("not a JSON object");
        }
        int last = end - 1;
        while (last > 0 && Character.isWhitespace(projectJson.charAt(last))) last--;
        StringBuilder out = new StringBuilder(end + key.length() + marks.length() + 8);
        out.append(projectJson, 0, last + 1);
        if (projectJson.charAt(last) != '{') out.append(',');
        return out.append('"').append(key).append("\":").append(marks).append('}').toString();
    }
}
