package com.fadcam.ui.faditor.ai.joybot;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.ai.AiKey;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.ChatPane;
import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.JoybotHands;
import cc.joycreator.joybrush.android.library.DrawingLibrary;
import cc.joycreator.textlab.TextLabActivity;

/**
 * A whole production from one request (P109): "draw a dinosaur, make it a puppet, and a music video of it singing my song". The
 * person says yes once to a plan whose parts name a room each; Joybot then goes from room to room and does one part in each, as one
 * request of that room with that room's tools and its own Undo. What a part made is told to the next one by name.
 *
 * <p>Between parts nothing depends on the chat being open. The production is on the phone as it goes, so one that was stopped, that
 * ran into trouble or that Android closed waits in the chat with Carry on. Main thread, except where said.</p>
 */
public final class Production {

    /** Where a part of a production can happen. */
    public enum Place {
        JOYBRUSH("joybrush", "JoyBrush", IdeaEngine.Room.JOYBRUSH, JoyBrushActivity.class),
        AVATAR("avatar", "Avatar Studio", IdeaEngine.Room.AVATAR, AvatarRoomActivity.class),
        MUSICSCAPE("musicscape", "MusicScape", IdeaEngine.Room.VISLAB, com.fadcam.vislab.room.VisLabActivity.class),
        TITLESCREEN("titlescreen", "TitleScreen", IdeaEngine.Room.TEXTLAB, TextLabActivity.class),
        STUDIO("studio", "Studio", IdeaEngine.Room.STUDIO, FaditorEditorActivity.class);

        @NonNull public final String word, name;
        @NonNull final IdeaEngine.Room room;
        @NonNull final Class<? extends Activity> screen;

        Place(String word, String name, IdeaEngine.Room room, Class<? extends Activity> screen) {
            this.word = word;
            this.name = name;
            this.room = room;
            this.screen = screen;
        }

        /** The place a model's word means, or null. */
        @Nullable
        public static Place of(@Nullable String said) {
            String s = said == null ? "" : said.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
            switch (s) {
                case "joybrush": case "drawing": return JOYBRUSH;
                case "avatar": case "avatarstudio": return AVATAR;
                case "musicscape": case "vislab": return MUSICSCAPE;
                case "titlescreen": case "textlab": return TITLESCREEN;
                case "studio": case "videostudio": case "spritelab": return STUDIO;
                default: return null;
            }
        }
    }

    /** One part: where, what, and once done his sentence about what he made. */
    public static final class Part {
        @NonNull public final Place place;
        @NonNull public final String words;
        @Nullable public String said;

        Part(@NonNull Place place, @NonNull String words, @Nullable String said) {
            this.place = place;
            this.words = words;
            this.said = said;
        }
    }

    private static final String TAG = "Production";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** A room that has not opened by then is not going to. */
    private static final long OPEN_MS = 45_000;
    /** How often one part may use up its steps and go on by itself. */
    private static final int GO_ON = 3;

    @Nullable private static Production standing;
    private static boolean looked;

    @NonNull public final String title;
    @NonNull public final List<Part> parts;
    /** The person's own words: what counts as said by them in every part ({@code PersonSaid}). */
    @NonNull private final String asked;
    @NonNull private final String model;
    /** The Studio projects there were before it began: a new one since then is its own. */
    @NonNull private final Set<String> before;
    /** The part now being done, or the next one. */
    private int at;
    @Nullable private String projectId, drawing;
    /** Why it waits, in words; null while it runs and when it is finished. */
    @Nullable private String waits;
    private boolean running;
    private int goneOn;
    private long partEnded;
    @Nullable private JoybotAgent.Ask asking;

    private Production(@NonNull String title, @NonNull List<Part> parts, @NonNull String asked, @NonNull String model, @NonNull Set<String> before) {
        this.title = title;
        this.parts = parts;
        this.asked = asked;
        this.model = model;
        this.before = before;
    }

    // ── what the chat sees ──

    /** The production that runs, waits or was just finished; null when there is none. */
    @Nullable
    public static Production standing(@NonNull Context c) {
        if (standing == null && !looked) {
            looked = true;
            standing = read(c);
        }
        return standing;
    }

    public boolean running() { return running; }

    public boolean finished() { return at >= parts.size(); }

    /** How many parts are done. */
    public int done() { return at; }

    @Nullable public String waits() { return waits; }

    @Nullable public String projectId() { return projectId; }

    /** One line a part: "✓ 1. Draw the dinosaur (JoyBrush)". */
    @NonNull
    public String lines() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            b.append(i == 0 ? "" : "\n").append(i < at ? "✓ " : i == at && running ? "▸ " : "   ").append(i + 1).append(". ").append(p.words)
                    .append(" (").append(p.place.name).append(")");
        }
        return b.toString();
    }

    /** Starts the plan the person said yes to. */
    public static void begin(@NonNull Context c, @NonNull JoybotAgent.Plan plan, @NonNull String model) {
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < plan.steps.size(); i++) parts.add(new Part(plan.places.get(i), plan.steps.get(i), null));
        Production old = standing(c);
        if (old != null && old.running) old.stop(c);
        final Context app = c.getApplicationContext();
        JoybotJobs.execute(() -> {
            Set<String> had = new HashSet<>();
            for (ProjectStorage.ProjectSummary p : new ProjectStorage(app).listProjects()) had.add(p.id);
            MAIN.post(() -> {
                standing = new Production(plan.title, parts, plan.asked, model, had);
                standing.projectId = plan.projectId;
                standing.carryOn(app);
            });
        });
    }

    /** Goes on from the part it stands at. */
    public void carryOn(@NonNull Context c) {
        if (running || finished()) return;
        running = true;
        waits = null;
        goneOn = 0;
        keep(c);
        ProductionStrip.show(this);
        prepare(c.getApplicationContext());
    }

    /** The person's Stop: what is made stays, and it waits. */
    public void stop(@NonNull Context c) {
        if (!running) return;
        JoybotAgent.Ask a = asking;
        pause(c, "You stopped me.");
        if (a != null) JoybotAgent.cancel(a.key());
    }

    /** Done with it: the card goes, everything it made stays. */
    public static void forget(@NonNull Context c) {
        if (standing != null) standing.running = false;
        standing = null;
        File f = file(c);
        if (f.isFile() && !f.delete()) FLog.w(TAG, "could not delete " + f);
    }

    private void pause(@NonNull Context c, @NonNull String why) {
        running = false;
        asking = null;
        waits = why;
        keep(c);
        ProductionStrip.hide();
        JoyToast.warn(c, why + " “" + title + "” waits with Joybot: " + at + " of " + parts.size() + " parts are done.", Toast.LENGTH_LONG).show();
    }

    // ── one part: get the room ready, go there, do it ──

    private void prepare(@NonNull Context app) {
        if (!running) return;
        if (finished()) {
            running = false;
            keep(app);
            ProductionStrip.hide();
            JoyToast.done(app, "“" + title + "” is ready.", Toast.LENGTH_LONG).show();
            return;
        }
        final Place place = parts.get(at).place;
        JoybotJobs.execute(() -> {
            Intent go = null;
            String why = null;
            try {
                go = door(app, place);
            } catch (Exception e) {
                why = PlainTrouble.why(e, place.name + " couldn't be opened.");
            }
            final Intent intent = go;
            final String trouble = why;
            MAIN.post(() -> {
                if (!running) return;
                keep(app);
                if (intent == null) pause(app, trouble == null ? place.name + " couldn't be opened." : trouble);
                else arrive(app, intent, 0);
            });
        });
    }

    /** What opens the room on this production's own work. Not the main thread. */
    @NonNull
    private Intent door(@NonNull Context app, @NonNull Place place) throws Exception {
        if (place == Place.JOYBRUSH) {
            boolean there = false;
            for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) there |= d.file.equals(drawing);
            if (!there) {
                drawing = DrawingLibrary.create(app);
                if (drawing == null) throw new Exception("A new drawing couldn't be made (is the phone full?).");
                DrawingLibrary.rename(app, drawing, title);
                final String made = drawing;
                AppUndo.did("drawing “" + title + "”", null, () -> {
                    String not = DrawingLibrary.delete(app, made);
                    if (not != null) throw new IllegalStateException(not);
                    return "The drawing “" + title + "” is in the Trash.";
                });
            }
            return DrawingLibrary.openIntent(app, drawing);
        }
        if (place == Place.STUDIO) {
            ProjectStorage storage = new ProjectStorage(app);
            if (projectId == null || storage.load(projectId) == null) {
                projectId = newest(storage);                                  // the one Avatar Studio sent its character to
                if (projectId == null) {
                    String made = AppActions.execute(app, null, "new_studio_project", new JSONObject().put("name", title));
                    AppActions.takePendingRoute();                            // it is opened here, not by the chat
                    projectId = newest(storage);
                    if (projectId == null) throw new Exception(made.replaceFirst("^Error: ", ""));
                    final String id = projectId;
                    AppUndo.did("project “" + title + "”", null, () -> {
                        if (JoybotStorage.isLive(id)) throw new IllegalStateException("“" + title + "” is open. Close it first, then take it back.");
                        if (!storage.delete(id)) throw new IllegalStateException("The project couldn't be taken back.");
                        return "The project “" + title + "” is gone again.";
                    });
                }
            }
            return new Intent(app, place.screen).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, projectId);
        }
        return new Intent(app, place.screen);
    }

    @Nullable
    private String newest(@NonNull ProjectStorage storage) {
        ProjectStorage.ProjectSummary best = null;
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) {
            if (!before.contains(p.id) && (best == null || p.lastModified > best.lastModified)) best = p;
        }
        return best == null ? null : best.id;
    }

    /** {@code until}: 0 before the room was asked for. While the app is away it only waits: Android lets nobody open a screen then. */
    private void arrive(@NonNull Context app, @NonNull Intent go, long until) {
        if (!running) return;
        Activity on = JoyToast.resumedActivity();
        long now = SystemClock.uptimeMillis(), next = until;
        // The chat goes away first: under it may be the very room this part needs. While the person has it open, this waits.
        boolean chat = on instanceof ChatAssistantActivity && !on.isTaskRoot();
        if (chat && until != 0) next = now + OPEN_MS;
        if (on != null && !chat) {
            if (there(on)) {
                MAIN.postDelayed(() -> work(app), 1000);
                return;
            }
            if (until == 0) {
                next = now + OPEN_MS;
                try {
                    on.startActivity(go);
                } catch (RuntimeException e) {
                    FLog.w(TAG, "not opened: " + e);
                    pause(app, parts.get(at).place.name + " couldn't be opened.");
                    return;
                }
            } else if (now > until) {
                pause(app, parts.get(at).place.name + " didn't open.");
                return;
            }
        }
        final long left = next;
        MAIN.postDelayed(() -> arrive(app, go, left), 300);
    }

    /** The room of this part is in front, with this production's work on it. */
    private boolean there(@NonNull Activity on) {
        Place p = parts.get(at).place;
        if (!p.screen.isInstance(on)) return false;
        if (p == Place.JOYBRUSH) return JoybotHands.isOpen() && drawing != null && drawing.equals(on.getIntent().getStringExtra(DrawingLibrary.EXTRA_DRAWING));
        if (p == Place.STUDIO) return JoybotStorage.isLive(projectId);
        if (p == Place.AVATAR) return cc.joycreator.avatar.AvatarRoom.isOpen();
        return true;
    }

    private void work(@NonNull Context app) {
        if (!running) return;
        if (at > 0 && parts.get(at - 1).place == Place.JOYBRUSH && drawing != null) {
            // The drawing is saved as its screen is left: what is read of it next must have the last stroke.
            final File f = new File(String.valueOf(DrawingLibrary.dir(app)), drawing);
            final long ended = partEnded;
            JoybotJobs.execute(() -> {
                long stamp = f.lastModified(), still = SystemClock.uptimeMillis(), end = still + 15_000;
                while (SystemClock.uptimeMillis() < end) {
                    long m = f.lastModified();
                    if (m != stamp) {
                        stamp = m;
                        still = SystemClock.uptimeMillis();
                    }
                    if (SystemClock.uptimeMillis() - still > (m >= ended && ended > 0 ? 500 : 5000)) break;
                    SystemClock.sleep(100);
                }
                MAIN.post(() -> ask(app, null));
            });
        } else ask(app, null);
    }

    private void ask(@NonNull Context app, @Nullable String more) {
        if (!running) return;
        final Part part = parts.get(at);
        final Place place = part.place;
        JoybotAgent.Situation where = new JoybotAgent.Situation();
        where.room = place.room;
        JoybotAgent.Ask a = new JoybotAgent.Ask(place == Place.STUDIO ? projectId : null, more != null ? more : task(), model,
                AiKey.get(app), "Joybot: " + title + ", part " + (at + 1), where);
        a.person = asked;
        a.title = title + ", part " + (at + 1) + " of " + parts.size();
        a.focus = part.words + " " + place.word;
        a.director = true;
        a.maxSteps = JoybotAgent.DIRECTOR_STEPS;
        a.after = f -> answered(app, a, f);
        asking = a;
        ChatPane.prime(JoybotAgent.history(a.key()));
        JoybotAgent.ask(app, a);
        ProductionStrip.show(this);
    }

    /** What the model is told for the part it does now. */
    @NonNull
    private String task() {
        Part now = parts.get(at);
        StringBuilder b = new StringBuilder("You are making “").append(title).append("”. The person asked: “").append(asked)
                .append("”, and said yes to the whole plan:\n");
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            b.append(i + 1).append(". In ").append(p.place.name).append(": ").append(p.words);
            if (i < at) b.append(" [DONE: ").append(p.said).append("]");
            b.append('\n');
        }
        b.append("NOW do part ").append(at + 1).append(", in ").append(now.place.name).append(", which is open: ").append(now.words).append('\n');
        if (now.place == Place.JOYBRUSH) b.append("The drawing on the page is called “").append(title).append("”; it is this production's own.\n");
        if (now.place == Place.AVATAR && drawing != null) b.append("The drawing to make the character of is called “").append(title).append("”.\n");
        b.append("Read what is there first: some of this part may be done already. Do all of this part and nothing of the others, with this"
                + " room's tools and without asking. Don't export, don't remove anything that isn't this production's, and leave the microphone and"
                + " the camera alone. When it is done, say in one sentence what you made and its exact name.");
        return b.toString();
    }

    private void answered(@NonNull Context app, @NonNull JoybotAgent.Ask a, @NonNull JoybotAgent.Finished f) {
        if (!running || asking != a) return;                                  // stopped, or another one by now
        asking = null;
        if (f.budgetHit && goneOn++ < GO_ON) {
            ask(app, "Keep going with part " + (at + 1) + " until it is done.");
            return;
        }
        if (f.reply == null) {
            pause(app, "That was stopped.");
            return;
        }
        if (!f.ok || f.held != null || f.budgetHit || !f.changed) {
            pause(app, "Part " + (at + 1) + " didn't work out: " + f.reply);
            return;
        }
        parts.get(at).said = f.reply;
        partEnded = System.currentTimeMillis();
        at++;
        goneOn = 0;
        keep(app);
        prepare(app);
    }

    // ── on the phone ──

    @NonNull
    private static File file(@NonNull Context c) {
        return new File(new File(c.getApplicationContext().getFilesDir(), "joybot"), "production.json");
    }

    private void keep(@NonNull Context c) {
        try {
            JSONArray all = new JSONArray();
            for (Part p : parts) all.put(new JSONObject().put("place", p.place.word).put("words", p.words).putOpt("said", p.said));
            JobFile.write(file(c), new JSONObject().put("title", title).put("asked", asked).put("model", model).put("at", at).put("parts", all)
                    .put("before", new JSONArray(before)).putOpt("project", projectId).putOpt("drawing", drawing).putOpt("waits", waits).toString());
        } catch (Exception e) {
            FLog.w(TAG, "not kept: " + e.getMessage());
        }
    }

    /** One that was under way when Android closed the app comes back waiting. */
    @Nullable
    private static Production read(@NonNull Context c) {
        String s = JobFile.read(file(c));
        if (s == null) return null;
        try {
            JSONObject o = new JSONObject(s);
            List<Part> parts = new ArrayList<>();
            JSONArray all = o.getJSONArray("parts");
            for (int i = 0; i < all.length(); i++) {
                JSONObject p = all.getJSONObject(i);
                Place place = Place.of(p.getString("place"));
                if (place == null) return null;
                parts.add(new Part(place, p.getString("words"), p.has("said") ? p.getString("said") : null));
            }
            Set<String> had = new HashSet<>();
            JSONArray b = o.getJSONArray("before");
            for (int i = 0; i < b.length(); i++) had.add(b.getString(i));
            Production p = new Production(o.getString("title"), parts, o.getString("asked"), o.getString("model"), had);
            p.at = Math.min(o.getInt("at"), parts.size());
            p.projectId = o.has("project") ? o.getString("project") : null;
            p.drawing = o.has("drawing") ? o.getString("drawing") : null;
            p.waits = p.finished() ? null : o.has("waits") ? o.getString("waits") : "The phone closed the app in the middle.";
            return p;
        } catch (Exception e) {
            FLog.w(TAG, "unreadable, left out: " + e.getMessage());
            return null;
        }
    }
}
