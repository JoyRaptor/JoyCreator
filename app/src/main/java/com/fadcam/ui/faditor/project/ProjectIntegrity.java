package com.fadcam.ui.faditor.project;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Does every file this project points at still exist and still open?
 *
 * <p><b>Why this exists.</b> Nothing checked. A project whose source video was deleted, moved, or
 * had its permission grant revoked opened looking completely normal — the clips are still on the
 * timeline, still the right length, still showing their cached thumbnails, because the thumbnails
 * live in the project directory rather than in the source. The user found out at PREVIEW (a black
 * clip) or, worse, at EXPORT, after committing render time. The information existed at open and was
 * simply never asked for. Audit 3.4 calls the packaging half of this "the safety feature —
 * REQUIRED"; this is the half that needs no UI to be worth having.</p>
 *
 * <p><b>It reports; it never repairs.</b> Re-pointing a clip at a guessed replacement, or dropping
 * a clip whose file is missing, are both irreversible and both guesses. A missing file is very
 * often TEMPORARY — an unmounted SD card, a cloud provider that has not finished signing in, a USB
 * transfer in progress — and "helpfully" pruning the timeline in that state destroys the project
 * for a condition that would have cleared itself. So this answers a question and stops.</p>
 */
public final class ProjectIntegrity {

    private ProjectIntegrity() {}

    /** One unreadable reference. {@code label} is for humans; {@code uri} is for the log. */
    public static final class Missing {
        public final String label;
        public final String uri;
        Missing(String label, String uri) { this.label = label; this.uri = uri; }
    }

    public static final class Report {
        public final List<Missing> missing = new ArrayList<>();
        public int checked;
        /** Distinct sources checked — one file backing ten clips is one problem, not ten. */
        public int distinctSources;
        public boolean isClean() { return missing.isEmpty(); }
    }

    /**
     * Every distinct media URI this project depends on, mapped to a human label.
     *
     * <p>Deliberately keyed BY URI: a 45-minute recording split into thirty clips is one file, and
     * reporting it thirty times would bury a second, genuinely different missing file in the noise.
     * The label keeps the first clip that referenced it so the user can find it on the timeline.</p>
     *
     * <p>Android-free apart from {@link Uri#toString()}, so the collection half is testable in the
     * JVM harness while only the existence check needs a device.</p>
     */
    @NonNull
    public static Map<String, String> collectMediaUris(@Nullable FaditorProject project) {
        Map<String, String> out = new LinkedHashMap<>();
        if (project == null || project.getTimeline() == null) return out;
        Timeline tl = project.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            // A generated slide's video is MADE from its HTML (the editor renders it in the
            // background and on export), so until then it is not a missing file. Every other
            // missing-media check in the editor already skips slides; this one reported a
            // just-made Joybot title as "1 file is missing" (Note 9, 2026-10-14).
            if (c != null && c.isGeneratedSlide()) continue;
            put(out, c != null ? c.getSourceUri() : null, c == null ? "Clip " + (i + 1)
                    : com.fadcam.ui.faditor.model.ItemLabel.where(c.getName(), c.getDisplayName(), "Clip " + (i + 1)));
        }
        int n = 1;
        for (Clip oc : tl.getOverlayClips()) {
            put(out, oc != null ? oc.getSourceUri() : null, oc == null ? "Overlay " + (n++)
                    : com.fadcam.ui.faditor.model.ItemLabel.where(oc.getName(), oc.getDisplayName(), "Overlay " + (n++)));
        }
        n = 1;
        for (AudioClip ac : tl.getAudioClips()) {
            String position = "Audio " + (n++);
            put(out, ac != null ? ac.getSourceUri() : null, ac == null ? position
                    : com.fadcam.ui.faditor.model.ItemLabel.where(
                            com.fadcam.ui.faditor.model.ItemLabel.ownName(ac.getLabel(), "Audio"), null, position));
        }
        n = 1;
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) {
            if (o == null || o.getImageUri() == null || o.getImageUri().isEmpty()) continue;
            put(out, Uri.parse(o.getImageUri()),
                    com.fadcam.ui.faditor.model.ItemLabel.where(o.getName(), null, "Picture " + (n++)));
        }
        // Image-sequence frames (SPEC_IMAGE_SEQUENCE §8 Missing files): ALL N, not just the
        // sheet's nominal uri. "Sequences break the instant one file is renamed" — and a check
        // that looked at only the first frame would report a healthy project while 239 of its
        // frames were gone.
        for (com.fadcam.ui.faditor.sprite.SpriteSheet sheet : project.getSpriteSheets()) {
            if (sheet == null || !sheet.isSequence()) continue;
            java.util.List<String> uris = sheet.getFrameUris();
            for (int i = 0; i < uris.size(); i++) {
                String u = uris.get(i);
                if (u == null || u.isEmpty()) continue;
                put(out, Uri.parse(u), sheet.getName() + " frame " + (i + 1));
            }
        }
        return out;
    }

    private static void put(@NonNull Map<String, String> out, @Nullable Uri uri, String label) {
        if (uri == null) return;
        String key = uri.toString();
        if (key.isEmpty()) return;
        // First label wins — see the by-URI note above.
        if (!out.containsKey(key)) out.put(key, label);
    }

    /**
     * Ask each distinct source whether it is still there and still ours. Deliberately NOT a
     * {@code File.exists()}: a {@code content://} URI can point at a document that still exists
     * while the persisted permission grant has been dropped, which is one of the most common ways
     * a project breaks and is completely invisible to an existence check.
     */
    @NonNull
    public static Report scan(@NonNull Context context, @Nullable FaditorProject project) {
        Report r = new Report();
        Map<String, String> uris = collectMediaUris(project);
        r.distinctSources = uris.size();
        for (Map.Entry<String, String> e : uris.entrySet()) {
            r.checked++;
            if (!canOpen(context, e.getKey())) r.missing.add(new Missing(e.getValue(), e.getKey()));
        }
        return r;
    }

    private static boolean canOpen(@NonNull Context context, @NonNull String uriString) {
        try {
            Uri uri = Uri.parse(uriString);
            String scheme = uri.getScheme();
            if (scheme == null || "file".equals(scheme)) {
                String path = uri.getPath();
                return path != null && new java.io.File(path).canRead();
            }
            // QUERY, not openInputStream. The first version opened a stream on every source at
            // every project open, and for a cloud-backed document that can trigger an actual
            // DOWNLOAD — so a check meant to be reassuring could quietly pull gigabytes over
            // mobile data every time the editor opened. A metadata query answers the same
            // question: a provider that no longer holds the document, or a grant that has been
            // revoked, fails here exactly as it would on open (SecurityException / null cursor),
            // which is the failure this is looking for.
            try (android.database.Cursor c = context.getContentResolver()
                    .query(uri, null, null, null, null)) {
                if (c != null) return c.moveToFirst();
            }
            // Some providers legitimately refuse to be queried. For those, fall back to opening a
            // FILE DESCRIPTOR rather than a stream: it still proves the grant and the document
            // exist, without asking for the bytes.
            try (android.os.ParcelFileDescriptor pfd =
                         context.getContentResolver().openFileDescriptor(uri, "r")) {
                return pfd != null;
            }
        } catch (Exception e) {
            // SecurityException (grant revoked), FileNotFoundException (deleted), and a provider
            // that simply throws all mean the same thing to the user: this will not play.
            return false;
        }
    }
}
