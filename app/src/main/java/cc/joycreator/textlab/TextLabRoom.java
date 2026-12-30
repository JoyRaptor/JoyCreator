package cc.joycreator.textlab;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Joybot's hands in the TextLab room: read the look on screen, pick another, turn its sliders, add or take away
 * pieces, change its words, font and background, save it. Every call runs on the main thread (the room's) and
 * waits for it; a request's changes are ONE undo step (the request's token groups them, as in VisLab).
 * When the room is not open, only the shelf can be read; changes say so in words.
 */
public final class TextLabRoom {

    /** What Joybot is told when it cannot do the thing (words for the person, not an error code). */
    public static final class Refused extends Exception {
        public Refused(String why) {
            super(why);
        }
    }

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final TlJoybotStep STEPS = new TlJoybotStep();   // main thread only

    private TextLabRoom() {}

    public static boolean isOpen() {
        TextLabActivity a = TextLabActivity.current();
        return a != null && !a.isFinishing();
    }

    /** The looks on the shelf (any thread). */
    @NonNull
    public static List<String> lookNames(@NonNull Context c) {
        TextLabActivity a = TextLabActivity.current();
        if (a != null) {
            try {
                return onUi(null, null, r -> r.lookNames());
            } catch (Refused ignored) { }
        }
        List<String> out = new ArrayList<>();
        for (TextLookShelf.Item it : TlLookFiles.merged(TextLookShelf.builtIn(c), TextLookShelf.inFolder(c))) {
            out.add(it.name + (it.from == TextLookShelf.From.MINE ? " (yours)" : ""));
        }
        return out;
    }

    /** The look on screen in words: its name, words, pieces, slider groups and changed sliders. */
    @NonNull
    public static String describe() throws Refused {
        return onUi(null, null, TextLabActivity::describe);
    }

    /** One slider group's sliders: label (name), range, value now. */
    @NonNull
    public static String slot(@NonNull String slot) throws Refused {
        return onUi(null, null, r -> {
            TlParts parts = r.parts();
            String match = null;
            for (String s : parts.slots) if (s.equalsIgnoreCase(slot.trim())) match = s;
            if (match == null) return "No slider group called " + slot + ". Groups: " + parts.slots;
            JSONObject p = r.look().optJSONObject("p");
            StringBuilder b = new StringBuilder(match).append(" sliders:\n");
            for (TlParts.Knob k : parts.inSlot(match)) {
                Object v = p != null && p.has(k.name) ? p.opt(k.name) : k.colour ? k.defColour : (Object) k.def;
                b.append("• ").append(k.label).append(" (").append(k.name).append(") = ").append(v);
                if (!k.colour) b.append(String.format(Locale.US, " [%s…%s]", trim(k.min), trim(k.max)));
                else b.append(" [a colour #rrggbb]");
                b.append('\n');
            }
            return b.toString();
        });
    }

    /** The pieces a look can be built from, and which this look has. */
    @NonNull
    public static String pieces() throws Refused {
        return onUi(null, null, r -> {
            StringBuilder b = new StringBuilder("Pieces (★ = this look has it): ");
            java.util.Set<String> has = TlParts.features(r.look());
            for (TlParts.Piece p : r.parts().pieces) b.append(has.contains(p.feature) ? "★" : "").append(p.slot).append(", ");
            return b.substring(0, b.length() - 2) + ".";
        });
    }

    /** What came of asking for another look. */
    public enum Pick { SHOWN, NO_SUCH_LOOK, WOULD_LOSE_CHANGES }

    /**
     * Put {@code look} on screen. Where the look on screen has unsaved changes this is refused unless the person
     * agreed to drop them ({@code discard}): tapping a chip asks first, and so must Joybot.
     */
    @NonNull
    public static Pick pick(@NonNull String look, @Nullable String group, boolean discard) throws Refused {
        // looked at first, outside the request: a refused pick must leave no undo step behind
        Pick can = onUi(null, null, r -> !r.hasLook(look) ? Pick.NO_SUCH_LOOK
                : TlJoybotStep.pickWouldLose(r.unsaved(), r.titleLook(), discard) ? Pick.WOULD_LOSE_CHANGES : Pick.SHOWN);
        if (can != Pick.SHOWN) return can;
        return onUi(group, null, r -> {
            r.chooseByName(look);
            if (!r.titleLook()) STEPS.lookReplaced();   // a title's pick is a step among its others
            return Pick.SHOWN;
        });
    }

    /**
     * Apply lines: "<slider label or name> = <number or #colour>", "piece <name> on|off", "words = …",
     * "font = <name>", "background = <name>". Returns one line per change, in words. {@code what} names the request's undo step.
     */
    @NonNull
    public static List<String> change(@NonNull List<String> lines, @Nullable String group, @Nullable String what) throws Refused {
        TextLabActivity room = TextLabActivity.current();
        List<String> fonts = new ArrayList<>();
        for (String l : lines) if (room != null && fonts.isEmpty() && l.trim().toLowerCase(Locale.US).startsWith("font")) fonts = room.folderFonts();
        final List<String> own = fonts;
        return onUi(group, what, r -> {
            List<String> done = new ArrayList<>();
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty()) continue;
                String low = line.toLowerCase(Locale.US);
                if (low.startsWith("piece ")) {
                    String rest = line.substring(6).trim();
                    boolean on = !rest.toLowerCase(Locale.US).endsWith(" off");
                    String name = rest.replaceAll("(?i)\\s+(on|off)$", "").trim();
                    String s = r.setPieceFromJoybot(name, on);
                    done.add(s == null ? "No piece called " + name + "." : (on ? "Added " : "Took away ") + s + ".");
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq < 0) {
                    done.add("Not understood: " + line);
                    continue;
                }
                String key = line.substring(0, eq).trim(), val = line.substring(eq + 1).trim();
                String k = key.toLowerCase(Locale.US);
                if (k.equals("words") || k.equals("text")) {
                    r.setWordsFromJoybot(val.replace("\\n", "\n"));
                    done.add("Words: " + val);
                } else if (k.equals("font")) {
                    done.add(r.setFontFromJoybot(val, own));
                } else if (k.matches("join( the)? letters|joined( letters)?|weld")) {
                    boolean on = val.matches("(?i)on|true|yes|1");
                    JSONObject f = r.look().optJSONObject("font");
                    if (on == (f != null && f.optBoolean("weld"))) done.add("Not understood: the letters are " + (on ? "joined" : "apart") + " already");
                    else {
                        r.setWeld(on);
                        done.add(on ? "The letters are joined" : "The letters are apart");
                    }
                } else if ((k.equals("drawing") || k.equals("material")) && val.matches("(?i)off|own|none|(the )?look'?s own")) {
                    boolean drawing = k.equals("drawing");
                    if (!r.look().has(drawing ? TlInk.KEY : TlMatcap.KEY)) done.add("Not understood: " + (drawing ? "no drawing stands in for the letters" : "it wears its own material already"));
                    else {
                        if (drawing) r.inkOff();
                        else r.materialOff();
                        done.add(drawing ? "The words are letters again" : "Its own material is back");
                    }
                } else if ((k.equals("background") || k.equals("stage")) && val.matches("(?i)own|(the )?look'?s own|original")) {
                    r.setStage("");
                    done.add("Background: the look's own");
                } else if (k.equals("background") || k.equals("stage")) {
                    done.add(r.setStageFromJoybot(val));
                } else {
                    Object v = val.startsWith("#") ? val : (Object) val;
                    String label = r.setKnobFromJoybot(key, v);
                    done.add(label == null ? "No slider called " + key + " (textlab_describe lists them)." : label + " = " + val);
                }
            }
            return done;
        });
    }

    /** One press of the room's Undo or Redo: what it took back, or null when there was nothing. */
    @Nullable
    public static String undo(boolean again, @NonNull com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate) throws Refused {
        return onUi(null, null, r -> r.undoFromJoybot(again, gate));
    }

    /** Save the look on screen (over itself, or as a new look named {@code asNew}). */
    @NonNull
    public static String save(@Nullable String asNew) throws Refused {
        return onUi(null, null, r -> r.saveFromJoybot(asNew));
    }

    // ---- main thread --------------------------------------------------------------------------------

    static <T> T onUi(@Nullable String group, @Nullable String what, @NonNull Function<TextLabActivity, T> job) throws Refused {
        TextLabActivity a = TextLabActivity.current();
        if (a == null || a.isFinishing()) {
            throw new Refused("The TitleScreen room isn't open (open_room textlab opens it).");
        }
        if (a.draftWaiting()) {
            throw new Refused("TitleScreen is asking about unsaved changes from last time. Ask the person to answer it"
                    + " first (Bring them back, or Let them go), then try again.");
        }
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<RuntimeException> err = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean opening = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicInteger state = new java.util.concurrent.atomic.AtomicInteger();   // 1 begun, 2 called off
        Runnable run = () -> {
            if (!state.compareAndSet(0, 1)) return;
            try {
                if (a.look() == null) {   // the look it was opened for is still being read
                    opening.set(true);
                    return;
                }
                // one request, one undo step: the first change of a request remembers how the look was
                a.joybotStep(STEPS.first(group), group != null, what);
                out.set(job.apply(a));
            } catch (RuntimeException e) {
                err.set(e);
            } finally {
                a.joybotDone();
                done.countDown();
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) run.run();
        else {
            UI.post(run);
            try {
                // called off when it has not begun by then; once begun it is waited for: he never says no to what is done after all
                if (!done.await(60, TimeUnit.SECONDS)) {
                    if (state.compareAndSet(0, 2)) throw new Refused("TitleScreen is busy; try again in a moment.");
                    done.await();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Refused("Interrupted.");
            }
        }
        if (opening.get()) throw new Refused("TitleScreen is still opening the look; try again in a moment.");
        if (err.get() != null) throw new Refused("That didn't work: " + err.get().getMessage());
        return out.get();
    }

    private static String trim(double v) {
        String s = String.format(Locale.US, "%.3f", v).replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }
}
