package cc.joycreator.avatar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.StarterSet;
import cc.joycreator.avatar.perform.JoybotReach;
import cc.joycreator.avatar.studio.StudioScene;
import cc.joycreator.avatar.ui.SceneHands;
import cc.joycreator.avatar.ui.SceneStore;

import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Joybot's hands in the Avatar Studio room (spec A12): read the character, put a part in hand, switch stage, show or
 * hide a layer, move it in front or behind, save. Every call runs on the room's thread and waits for it; every change
 * is one named undo step through the same checked edit a tap makes (rule 6: never raw JSON). When the room is not
 * open, a call says so in words.
 */
public final class AvatarRoom {

    /** What Joybot is told when it cannot do the thing (words for the person, not an error code). */
    public static final class Refused extends Exception {
        public Refused(String why) {
            super(why);
        }
    }

    /** Thrown on the room's thread by a joybot* method that refuses: its words reach Joybot as they are. */
    static final class No extends RuntimeException {
        No(String why) {
            super(why);
        }
    }

    private static final Handler UI = new Handler(Looper.getMainLooper());

    private AvatarRoom() {}

    public static boolean isOpen() {
        AvatarRoomActivity a = AvatarRoomActivity.current();
        return a != null && !a.isFinishing();
    }

    @NonNull
    public static String describe() throws Refused {
        return onUi(AvatarRoomActivity::joybotDescribe);
    }

    public static boolean choosePart(@NonNull String what) throws Refused {
        return onUi(a -> a.joybotChoose(what));
    }

    public static boolean stage(@NonNull String name) throws Refused {
        return onUi(a -> a.joybotStage(name));
    }

    /** A sentence for what was done, or null when no layer is called that. */
    @Nullable
    public static String shown(@NonNull String what, boolean shown) throws Refused {
        return onUi(a -> a.joybotShown(what, shown));
    }

    @Nullable
    public static String stack(@NonNull String what, @NonNull String how) throws Refused {
        return onUi(a -> a.joybotStack(what, how));
    }

    /** One press of the room's Undo or Redo (the scene's, with a scene open): what it took back, or null when there was nothing. */
    @Nullable
    public static String undo(boolean again, @NonNull com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate) throws Refused {
        return onUi(a -> a.joybotUndo(again, gate));
    }

    public static void save() throws Refused {
        final CountDownLatch saved = new CountDownLatch(1);
        final AtomicReference<String> where = new AtomicReference<>();
        onUi(a -> {
            a.joybotSave(rel -> {
                where.set(rel);
                saved.countDown();
            });
            return Boolean.TRUE;
        });
        try {
            if (!saved.await(20, java.util.concurrent.TimeUnit.SECONDS) || where.get() == null)
                throw new Refused(cc.joycreator.avatar.file.PhoneFull.was() ? "It could not be saved: the phone is full. Nothing is lost, it is still on the stage. Tell them to make some room (the Library's Trash is a good place to start); it is saved by itself once there is some and this room is open."
                        : "It could not be saved: the Joy Creator folder is not reachable.");       // never "saved" for a save that did not happen
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Refused("Saving was interrupted.");
        }
    }

    // ── BOT4-f: characters, poses, the head, the mic ──

    /** One character Joybot can open: built-in (its asset) or the person's own (its folder entry). */
    private static final class Choice {
        final String name;
        final String asset;
        final CharacterStore.Entry entry;

        Choice(String name, String asset, CharacterStore.Entry entry) {
            this.name = name;
            this.asset = asset;
            this.entry = entry;
        }
    }

    /** The built-ins, then the person's own (read on the folder's thread, never on the main one). */
    private static List<Choice> choices() throws Refused {
        String[][] built = onUi(AvatarRoomActivity::joybotBuiltIns);
        List<Choice> out = new ArrayList<>();
        for (String[] b : built) out.add(new Choice(b[0], b[1], null));
        AvatarRoomActivity a = AvatarRoomActivity.current();
        if (a == null) throw new Refused("The Avatar Studio room isn't open (open_room avatar opens it).");
        final android.content.Context app = a.getApplicationContext();
        List<CharacterStore.Entry> mine;
        if (Looper.myLooper() == Looper.getMainLooper()) mine = new ArrayList<>();      // (never wait for the folder on the main thread)
        else {
            try {
                mine = JoyFolderHome.io().submit(() -> CharacterStore.list(app)).get(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Refused("Interrupted.");
            } catch (Exception e) {
                throw new Refused("The Joy Creator folder could not be read just now; try again in a moment.");
            }
        }
        for (CharacterStore.Entry e : mine) out.add(new Choice(e.name, null, e));
        return out;
    }

    private static boolean onStage(Choice c, String name, String path) {
        return c.entry != null ? c.entry.path.equals(path) : path == null && c.name.equals(name);
    }

    /** The characters in words: the built-in ones, the person's own, and which one is on the stage. */
    @NonNull
    public static String characters() throws Refused {
        List<Choice> all = choices();
        String name = onUi(AvatarRoomActivity::characterName), path = onUi(AvatarRoomActivity::joybotPath);
        StringBuilder built = new StringBuilder(), mine = new StringBuilder();
        String here = null;
        for (Choice c : all) {
            StringBuilder to = c.entry == null ? built : mine;
            to.append(to.length() == 0 ? "" : ", ").append(c.name);
            if (here == null && onStage(c, name, path)) here = c.name + (c.entry == null ? " (built-in)" : " (yours)");
        }
        return "Built in: " + built + ". Yours in the Joy Creator folder: " + (mine.length() == 0 ? "none yet" : mine) + ". On the stage: "
                + (here != null ? here : name + (path == null ? " (not saved yet)" : "")) + ".";
    }

    /** Opens a character by name as the Menu does (the one on the stage is saved first); a sentence for what opened. */
    @NonNull
    public static String open(@NonNull String asked) throws Refused {
        List<Choice> all = choices();
        List<String> names = new ArrayList<>();
        List<Boolean> builtIn = new ArrayList<>();
        for (Choice c : all) {
            names.add(c.name);
            builtIn.add(c.entry == null);
        }
        JoybotReach.Pick p = JoybotReach.pickCharacter(asked, names, builtIn);
        if (p.index < 0) {
            if (p.several) throw new Refused("More than one character fits " + asked + ": " + JoybotReach.orList(p.close) + ". Which one? (say built-in or my to choose)");
            throw new Refused("No character called " + asked + "." + (p.close.isEmpty() ? " avatar_characters lists them." : " Did you mean " + JoybotReach.orList(p.close) + "?"));
        }
        final Choice c = all.get(p.index);
        onUi(a -> {
            if (c.entry == null) a.openBuiltIn(c.asset);
            else a.openFromFolder(c.entry);
            return Boolean.TRUE;
        });
        if (c.entry != null) {                                  // the folder's copy opens on the folder's thread: wait until it is on the stage
            long end = android.os.SystemClock.uptimeMillis() + 15_000;
            while (!c.entry.path.equals(onUi(AvatarRoomActivity::joybotPath))) {
                if (android.os.SystemClock.uptimeMillis() > end || Looper.myLooper() == Looper.getMainLooper())
                    throw new Refused(c.name + " did not open (the Joy Creator folder may not be reachable).");
                android.os.SystemClock.sleep(100);
            }
        }
        return "Opened " + c.name + (c.entry == null ? " (built-in)." : " from the Joy Creator folder.");
    }

    /** Presses a pose by name (a stance, button, colour set, quick move or mood) the way its button does; Motion or Perform only. */
    @NonNull
    public static String pose(@NonNull String asked) throws Refused {
        List<JoybotReach.Pose> poses = onUi(AvatarRoomActivity::joybotPoses);
        JoybotReach.Pick p = JoybotReach.pickPose(asked, poses);
        if (p.index < 0) {
            if (p.several) throw new Refused("More than one pose fits " + asked + ": " + JoybotReach.orList(p.close) + ". Which one?");
            throw new Refused("This character has no pose called " + asked + "." + (p.close.isEmpty() ? " avatar_describe lists its poses." : " Did you mean " + JoybotReach.orList(p.close) + "?"));
        }
        final JoybotReach.Pose chosen = poses.get(p.index);
        return onUi(a -> a.joybotPress(chosen));
    }

    /** Holds the head turned (left, right, up, down, two of those, or back to the centre); Motion or Perform only. */
    @NonNull
    public static String head(@NonNull String words) throws Refused {
        final double[] xy = JoybotReach.turn(words);
        if (xy == null) throw new Refused("The head turns left, right, up, down (or two of those, like up and left) or back to the centre.");
        onUi(a -> {
            a.joybotHead(xy[0], xy[1]);
            return Boolean.TRUE;
        });
        return xy[0] == 0 && xy[1] == 0 ? "The head is back in the centre." : "Holding the head turned " + JoybotReach.turnWords(xy) + ".";
    }

    /** Mic lip-sync on or off; refuses in words outside Motion and Perform, or before the person has allowed the microphone. */
    @NonNull
    public static String mic(boolean on) throws Refused {
        return onUi(a -> a.joybotMic(on));
    }

    /** A sheet's mouths put on the character, one named undo step; a sentence for where. */
    @NonNull
    public static String mouths(@NonNull cc.joycreator.avatar.intake.MouthSheet sheet, @Nullable String angle) throws Refused {
        return onUi(a -> a.joybotMouths(sheet, angle));
    }

    /** The sheet's drawing {@code n} says {@code sound} at every angle, one named undo step. */
    @NonNull
    public static String mouthSound(int n, @NonNull String sound) throws Refused {
        return onUi(a -> a.joybotMouthSound(n, sound));
    }

    /** The pins of a part (null: the one in hand, or the only one with pins), what they follow and what they lack. */
    @NonNull
    public static String pins(@Nullable String part) throws Refused {
        return onUi(a -> a.joybotPins(part));
    }

    /** These pins follow that, one named undo step. */
    @NonNull
    public static String pinsFollow(@Nullable String part, @NonNull String pins, @NonNull String what, double percent, @Nullable String toward, boolean bouncy) throws Refused {
        return onUi(a -> a.joybotPinsFollow(part, pins, what, percent, toward, bouncy));
    }

    /** One pin's name ("" takes it away), one named undo step. */
    @NonNull
    public static String pinName(@Nullable String part, @NonNull String pin, @NonNull String name) throws Refused {
        return onUi(a -> a.joybotPinName(part, pin, name));
    }

    /** A new pin at a place in words, one named undo step. */
    @NonNull
    public static String pinAdd(@Nullable String part, @NonNull String at, @Nullable String name) throws Refused {
        return onUi(a -> a.joybotPinAdd(part, at, name));
    }

    /** What this part is (What is this?), one named undo step. */
    @NonNull
    public static String rigPart(@NonNull String layer, @NonNull String is) throws Refused {
        return onUi(a -> a.joybotRigPart(layer, is));
    }

    // ── R-AV1 to R-AV4: the rest of the room, through its own hands ──

    /** What was done, and whether it made a step of the room's Undo. */
    public static final class Did {
        public final String words;
        public final boolean step;

        Did(String words, boolean step) {
            this.words = words;
            this.step = step;
        }
    }

    private static Did did(Function<AvatarHands, String> act) throws Refused {
        return onUi(a -> {
            AvatarHands h = a.joybotHands();
            String words = act.apply(h);
            return new Did(words, h.stepped());
        });
    }

    private static String told(Function<AvatarHands, String> ask) throws Refused {
        return onUi(a -> ask.apply(a.joybotHands()));
    }

    /** Everything the card on screen can set, and how it is set; the part and the stage are gone to first. */
    @NonNull
    public static String card(@Nullable String part, @Nullable String stage) throws Refused {
        return told(h -> h.card(part, stage));
    }

    @NonNull
    public static Did control(@NonNull String name, @Nullable String section, @Nullable String value, @Nullable String part, @Nullable String stage) throws Refused {
        return did(h -> h.control(name, section, value, part, stage));
    }

    @NonNull
    public static String partName(@Nullable String part) throws Refused {
        return told(h -> h.partName(part));
    }

    @NonNull
    public static Did part(@NonNull String how, @Nullable String part, @Nullable String to) throws Refused {
        return did(h -> how.equals("rename") ? h.renamePart(part, to) : how.equals("kind") ? h.partKind(part, to) : h.removePart(part));
    }

    @NonNull
    public static String stanceName(@Nullable String name) throws Refused {
        return told(h -> h.stanceName(name));
    }

    @NonNull
    public static Did stance(@NonNull String how, @Nullable String name, @Nullable String kind, @Nullable String to) throws Refused {
        return did(h -> h.stance(how, name, kind, to));
    }

    @NonNull
    public static String coloursName(@Nullable String name) throws Refused {
        return told(h -> h.coloursName(name));
    }

    @NonNull
    public static Did colours(@NonNull String how, @Nullable String name, @Nullable String to, @Nullable List<int[]> changes) throws Refused {
        return did(h -> h.colours(how, name, to, changes));
    }

    @NonNull
    public static String lookName(@Nullable String name) throws Refused {
        return told(h -> h.lookName(name));
    }

    @NonNull
    public static Did look(@NonNull String how, @Nullable String name, @Nullable String to) throws Refused {
        return did(h -> h.look(how, name, to));
    }

    @NonNull
    public static Did take(@NonNull String how) throws Refused {
        return did(h -> h.take(how));
    }

    // ── scenes ──

    /** The scene on the stage in words, and the ones in the folder. */
    @NonNull
    public static String scenes() throws Refused {
        String now = told(AvatarHands::sceneNow);
        List<String> names = new ArrayList<>();
        for (SceneStore.Entry e : sceneFiles()) names.add(e.name);
        return now + "\nIn the folder: " + (names.isEmpty() ? "no scenes yet" : String.join(", ", names)) + ".";
    }

    private static List<SceneStore.Entry> sceneFiles() throws Refused {
        final Context app = app();
        return onFolder(() -> SceneStore.list(app));
    }

    private static Context app() throws Refused {
        AvatarRoomActivity a = AvatarRoomActivity.current();
        if (a == null) throw new Refused("The Avatar Studio room isn't open (open_room avatar opens it).");
        return a.getApplicationContext();
    }

    private static <T> T onFolder(Callable<T> job) throws Refused {
        try {
            return JoyFolderHome.io().submit(job).get(20, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Refused("Interrupted.");
        } catch (Exception e) {
            throw new Refused("The Joy Creator folder could not be read just now; try again in a moment.");
        }
    }

    @NonNull
    public static String openScene(@NonNull String asked) throws Refused {
        List<SceneStore.Entry> all = sceneFiles();
        List<String> names = new ArrayList<>();
        for (SceneStore.Entry e : all) names.add(e.name);
        JoybotReach.Pick p = JoybotReach.pick(asked, names);
        if (p.index < 0) {
            throw new Refused(p.several ? "More than one scene fits " + asked + ": " + JoybotReach.orList(p.close) + ". Which one?"
                    : "No scene called " + asked + "." + (names.isEmpty() ? " There are none yet." : " There are: " + String.join(", ", names) + "."));
        }
        final CountDownLatch open = new CountDownLatch(1);
        onUi(a -> {
            a.sceneRoom.open(all.get(p.index).path, open::countDown);
            return Boolean.TRUE;
        });
        try {
            if (!open.await(30, TimeUnit.SECONDS)) throw new Refused("The scene did not open (the Joy Creator folder may not be reachable).");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Refused("Interrupted.");
        }
        if (!names.get(p.index).equals(onUi(a -> a.sceneRoom.scene() == null ? null : a.sceneRoom.scene().name())))
            throw new Refused("The scene " + names.get(p.index) + " could not be opened.");
        return "Opened the scene " + names.get(p.index) + ".\n" + told(AvatarHands::sceneNow);
    }

    /** Makes a scene and opens it; answers its uid. */
    @NonNull
    public static String makeScene(@Nullable String set, @NonNull String name) throws Refused {
        return told(h -> h.makeScene(set, name));
    }

    /** The scene {@code uid} goes to the folder's Trash, open or not. */
    public static void trashScene(@NonNull String uid) throws Refused {
        AvatarRoomActivity a = AvatarRoomActivity.current();
        if (a == null) throw new Refused("Open Avatar Studio first, then take the scene back.");
        boolean gone = onUi(r -> {
            if (r.sceneRoom == null || !uid.equals(r.sceneRoom.uidNow())) return Boolean.FALSE;
            r.sceneRoom.joybotDelete();
            return Boolean.TRUE;
        });
        if (gone) return;
        final Context app = app();
        if (!onFolder(() -> {
            String path = SceneStore.byUid(app, uid);
            return path == null || SceneStore.delete(app, path);
        })) throw new Refused("The scene couldn't be put in the Trash.");
    }

    @NonNull
    public static String closeScene() throws Refused {
        return onUi(a -> a.joybotHands().closeScene()) ? "The scene is saved and closed; the character stands alone again." : "No scene is open.";
    }

    /** One of the open scene's own acts. */
    @NonNull
    public static Did scene(@NonNull Function<SceneHands, String> act) throws Refused {
        return did(h -> h.scene(act));
    }

    /** A character by name, brought into the open scene. */
    @NonNull
    public static Did bringIn(@NonNull String asked) throws Refused {
        final Context app = app();
        List<String> names = new ArrayList<>(), ids = new ArrayList<>();
        List<Boolean> builtIn = new ArrayList<>();
        for (StarterSet.Entry e : CharacterAssets.set(app).characters()) {
            names.add(CharacterAssets.name(app, e));
            ids.add(e.id);
            builtIn.add(Boolean.TRUE);
        }
        for (CharacterStore.Entry e : onFolder(() -> CharacterStore.list(app))) {
            names.add(e.name);
            ids.add(e.path);
            builtIn.add(Boolean.FALSE);
        }
        JoybotReach.Pick p = JoybotReach.pickCharacter(asked, names, builtIn);
        if (p.index < 0) {
            throw new Refused(p.several ? "More than one character fits " + asked + ": " + JoybotReach.orList(p.close) + ". Which one? (say built-in or my to choose)"
                    : "No character called " + asked + "." + (p.close.isEmpty() ? " avatar_characters lists them." : " Did you mean " + JoybotReach.orList(p.close) + "?"));
        }
        final String name = names.get(p.index), id = ids.get(p.index);
        final boolean stock = builtIn.get(p.index);
        final String uid = stock ? null : onFolder(() -> {
            CharacterDoc d = CharacterStore.read(app, id);
            return d == null ? "" : d.json.optString("uid", "");
        });
        if (uid != null && uid.isEmpty()) throw new Refused(name + " could not be read from the folder.");
        return scene(s -> s.add(name, uid, stock ? id : null));
    }

    // ── a character of a drawing ──

    /** Builds a character of the layered file {@code layers}, puts it on the stage and saves it; answers its uid. */
    @NonNull
    public static String fromLayers(@NonNull File layers, @NonNull String name) throws Refused {
        app();                                                     // refuses when the room is closed
        final CharacterDoc made;
        try {
            made = AvatarRoomActivity.ofLayers(layers, name);
        } catch (java.io.IOException e) {
            throw new Refused(e.getMessage() == null ? "The drawing's layers couldn't be read." : e.getMessage());
        } catch (Exception | OutOfMemoryError e) {
            android.util.Log.w("AvatarRoom", "no character of that drawing", e);
            throw new Refused("The drawing's layers couldn't be made into a character (it may be too big for this phone).");
        }
        onUi(a -> {
            a.joybotAdopt(made);
            return Boolean.TRUE;
        });
        save();
        return onUi(a -> AvatarRoomActivity.uidOf(a.character));
    }

    /** The character {@code uid} goes to the folder's Trash; {@code before} ("my Pip", "built-in Topps") comes back on the stage if it stood there. */
    public static void trashCharacter(@NonNull String uid, @NonNull String before) throws Refused {
        if (AvatarRoomActivity.current() == null) throw new Refused("Open Avatar Studio first, then take the character back.");
        final Context app = app();
        if (uid.equals(onUi(a -> a.character == null ? "" : AvatarRoomActivity.uidOf(a.character)))) open(before);
        if (!onFolder(() -> {
            CharacterStore.Entry e = CharacterStore.byUid(app, uid);
            return e == null || CharacterStore.remove(app, e.path);
        })) throw new Refused("The character couldn't be put in the Trash.");
    }

    /** How {@link #open} finds the one on the stage again. */
    @NonNull
    public static String onStage() throws Refused {
        return onUi(a -> (a.joybotPath() == null ? "built-in " : "my ") + a.characterName());
    }

    // ── export ──

    /** What goes to Studio: the open scene kept as a file, else the character's place on the shelf. */
    public static final class Export {
        public final String name;
        @Nullable public final File scene;
        @Nullable public final String character;

        Export(String name, File scene, String character) {
            this.name = name;
            this.scene = scene;
            this.character = character;
        }
    }

    @NonNull
    public static Export export() throws Refused {
        final Context app = app();
        final Callable<String> text = onUi(a -> a.sceneRoom != null && a.sceneRoom.isOpen() ? a.sceneRoom.studioText() : null);
        if (text != null) {
            String name = onUi(a -> a.sceneRoom.scene().name());
            try {
                return new Export(name, StudioScene.stash(app, text.call()), null);
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("AvatarRoom", "scene not sent", e);
                throw new Refused("The scene couldn't be made ready for Studio.");
            }
        }
        save();
        String path = onUi(AvatarRoomActivity::joybotPath);
        if (path == null) throw new Refused("The character isn't saved yet, so Studio can't take it.");
        return new Export(onUi(AvatarRoomActivity::characterName), null, path);
    }

    private static <T> T onUi(@NonNull Function<AvatarRoomActivity, T> job) throws Refused {
        AvatarRoomActivity a = AvatarRoomActivity.current();
        if (a == null || a.isFinishing()) throw new Refused("The Avatar Studio room isn't open (open_room avatar opens it).");
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<RuntimeException> err = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        Runnable run = () -> {
            try {
                out.set(job.apply(a));
            } catch (RuntimeException e) {
                err.set(e);
            } finally {
                done.countDown();
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) run.run();
        else {
            UI.post(run);
            try {
                if (!done.await(5, TimeUnit.SECONDS)) throw new Refused("Avatar Studio is busy; try again in a moment.");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Refused("Interrupted.");
            }
        }
        if (err.get() instanceof No) throw new Refused(err.get().getMessage());
        if (err.get() != null) throw new Refused("That didn't work: " + err.get().getMessage());
        return out.get();
    }
}
