package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.WorkSearch;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * P108: "the 50-minute video about security from a while back", "my last five projects". Joybot finds the person's
 * work by describing it: {@link WorkSearch} reads the words, length, time and count, and ranks the Library by name,
 * what was said in a project (its transcripts), length, time and kind. Answers like list_library, with the keys
 * open_library_item takes.
 */
final class FindWorkActions {

    private FindWorkActions() {}

    private static final String FAMILY = "library";
    private static final int DEFAULT_LIMIT = 5, MAX_LIMIT = 20;
    /** Projects whose transcripts are read (newest first): each one is a project file to open. */
    private static final int MAX_PROJECTS_READ = 40;
    /** Words read per project. */
    private static final int MAX_SAID_CHARS = 60_000;

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("find_work", "Find something by describing it")
                .help("Finds the person's work from a description in their own words: \"the 50-minute video about"
                        + " security from a while back\", \"my last five projects\", \"the dinosaur drawing from"
                        + " March\", \"yesterday's recording\". Looks at names, what was said in projects (their"
                        + " transcripts), lengths, dates and kinds, and lists the best matches with why each matched"
                        + " and the keys open_library_item takes. Pass their words as they said them.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Lobby › Library › search")
                .text("description", true, "What they said, in their words")
                .number("limit", false, "How many to list (default 5)", 1.0, (double) MAX_LIMIT)
                .build(), FindWorkActions::findWork);
    }

    @NonNull
    private static ActionResult findWork(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String said = a.str("description");
        if (said == null || said.trim().isEmpty()) throw new ActionError("Describe what you're looking for.");
        Long whole = a.whole("limit");
        int limit = whole == null ? DEFAULT_LIMIT : (int) Math.max(1L, Math.min((long) MAX_LIMIT, whole));

        long now = System.currentTimeMillis();
        WorkSearch.Query q = WorkSearch.parse(said, now, TimeZone.getDefault());
        List<LibraryItem> items = LibraryActions.readLibrary(ctx.app);
        List<LibraryItem> byNewest = new ArrayList<>(items);
        Collections.sort(byNewest, (x, y) -> Long.compare(y.modified, x.modified));
        ProjectStorage storage = new ProjectStorage(ctx.app);
        int read = 0;
        List<WorkSearch.Doc> docs = new ArrayList<>();
        java.util.Map<String, LibraryItem> byKey = new java.util.HashMap<>();
        for (LibraryItem it : byNewest) {
            if (it.kind == LibraryKind.PROJECT_MEDIA) continue;
            String words = "";
            if (!q.terms.isEmpty() && it.kind == LibraryKind.PROJECTS && it.projectId != null && read < MAX_PROJECTS_READ) {
                read++;
                words = transcriptText(storage, it.projectId);
            }
            docs.add(new WorkSearch.Doc(it.key, it.name, it.kind.name(), it.modified, it.durationMs, words));
            byKey.put(it.key, it);
        }
        List<WorkSearch.Hit> hits = WorkSearch.rank(docs, q, limit);
        if (hits.isEmpty()) {
            return ActionResult.unchanged("Nothing in the Library matches \"" + said.trim() + "\"."
                    + (q.terms.isEmpty() ? "" : " I looked for " + String.join(", ", q.terms)
                    + " in names and in what was said in projects."));
        }
        StringBuilder summary = new StringBuilder(hits.size() == 1 ? "The best match:" : "The best " + hits.size() + " matches:");
        StringBuilder keys = new StringBuilder("Keys for the next action (name, then key):");
        for (int i = 0; i < hits.size(); i++) {
            WorkSearch.Hit h = hits.get(i);
            LibraryItem it = byKey.get(h.doc.key);
            summary.append('\n').append(i + 1).append(". ").append(LibraryActions.line(ctx.app, it));
            if (!h.why.isEmpty()) summary.append(" (").append(h.why).append(')');
            keys.append('\n').append(it.name.isEmpty() ? "Untitled" : it.name).append(" = ").append(it.key);
        }
        return ActionResult.unchanged(summary.toString()).withDetail(keys.toString());
    }

    /** Every word said in a project's clips (their transcripts), as one text; "" when none or it can't be read. */
    @NonNull
    static String transcriptText(@NonNull ProjectStorage storage, @NonNull String projectId) {
        try {
            FaditorProject p = storage.load(projectId);
            if (p == null) return "";
            StringBuilder sb = new StringBuilder();
            for (Clip c : p.getTimeline().getClips()) {
                Transcript t = c.getTranscript();
                if (t == null) continue;
                for (TranscriptWord w : t.words) {
                    if (w.text == null) continue;
                    sb.append(w.text).append(' ');
                    if (sb.length() > MAX_SAID_CHARS) return sb.toString();
                }
            }
            return sb.toString();
        } catch (RuntimeException e) {
            return "";
        }
    }
}
