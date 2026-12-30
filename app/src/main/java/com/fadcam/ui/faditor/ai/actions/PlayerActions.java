package com.fadcam.ui.faditor.ai.actions;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.player.LookPart;
import com.fadcam.ui.player.PlayerHands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The open video player as actions (REB-REC, owner's picks 12-10: the old ⋮ sheet lives in Joybot's chat). They act
 * through {@link PlayerHands} on the video in front, the same calls its chat buttons make, so they work with no AI
 * connected (the buttons) and when asked in words (the AI). Each change is one {@code player_undo}; moving the video
 * to Recently deleted always asks the person on screen first.
 */
final class PlayerActions {
    private PlayerActions() { }

    private static final String FAMILY = "player";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("player_now", "Read the video that is playing")
                .help("Says which video the player shows: its name, length, where it is now, speed, whether it keeps"
                        + " playing with the screen off and the sleep timer. Call it before answering about the video.")
                .wing("APP", FAMILY).effect(Effect.READ).where("the video player")
                .build(), (c, a) -> ActionResult.unchanged(onMain(PlayerActions::now)));

        r.add(ActionSpec.of("player_play", "Play, pause or jump")
                .help("do: play, pause, restart, jump (at = seconds from the start), skip (at = seconds on, negative = back), sound_on.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player's own buttons")
                .choice("do", true, "What to do", java.util.Arrays.asList("play", "pause", "restart", "jump", "skip", "sound_on"))
                .number("at", false, "Seconds, for jump and skip", -86400.0, 86400.0)
                .build(), PlayerActions::play);

        r.add(ActionSpec.of("player_share", "Share the video")
                .help("Opens the share sheet for the video that is playing, to send it to an app or a person.")
                .wing("APP", FAMILY).effect(Effect.READ).where("the video player › Joybot › Share")
                .build(), (c, a) -> done(onMain(() -> video().share()), "share"));

        r.add(ActionSpec.of("player_edit_in_studio", "Edit the video in Studio")
                .help("Starts a new Studio project with the video that is playing as its clip, and opens it.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Edit in Studio")
                .build(), (c, a) -> done(onMain(() -> video().editInStudio()), "new project"));

        r.add(ActionSpec.of("player_rename", "Rename what is playing")
                .help("Gives a recording, export or sound of the Joy Creator folder this name; the file keeps its type and its"
                        + " place. With no name given, the player asks the person for one.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the player › Joybot › Rename")
                .text("name", false, "The new name, without the ending; leave it out to let the person type it")
                .build(), (c, a) -> {
                    String name = a.str("name").trim();
                    if (!name.isEmpty()) return done(waitFor(t -> video().renameTo(name, t), 60), "new name");
                    PlayerHands.Result r0 = onMain(() -> video().askToRename());
                    // the name field shows on the player; a refusal is read here, in the chat (it used to close on it, unread)
                    if (r0.said.equals(c.app.getString(com.fadcam.R.string.player_rename_asked))) c.route = "room";
                    return ActionResult.unchanged(r0.said);
                });

        r.add(ActionSpec.of("player_move", "Move what is playing to another folder")
                .help("Moves a file of the Joy Creator folder to another folder in it. With no folder given, the player asks"
                        + " the person which one.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the player › Joybot › Move")
                .text("folder", false, "The folder's name or path (\"top\" for the Joy Creator folder itself); leave it out to let the person pick")
                .build(), (c, a) -> {
                    if (a.has("folder")) return move(c, a.str("folder").trim());
                    PlayerHands.Result r0 = onMain(() -> video().askToMove());
                    if (r0.said.equals(c.app.getString(com.fadcam.R.string.player_move_asked))) c.route = "room";
                    return ActionResult.unchanged(r0.said);
                });

        r.add(ActionSpec.of("player_show_in_library", "Show what is playing in the Library")
                .help("Closes the player and opens the Library scrolled to it, lit for a moment, so you can see where it lives.")
                .wing("APP", FAMILY).effect(Effect.READ).where("the player › Joybot › Show in Library")
                .build(), (c, a) -> done(onMain(() -> video().showInLibrary()), "look in the Library"));

        r.add(ActionSpec.of("player_save_frame", "Save the frame on screen")
                .help("Saves the exact frame at the playhead, full size, as a PNG (or JPG) beside the video in the Library,"
                        + " named with the video and the moment (\"Trip @ 01m23.456s.png\"). Undo puts it in Trash."
                        + " It is what they see: with the edits when those show, else the original's.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player's camera button, or Joybot › Save this frame")
                .choice("as", false, "png (default, lossless) or jpg (smaller)", java.util.Arrays.asList("png", "jpg"))
                .build(), (c, a) -> {
                    com.fadcam.ui.library.VideoKeep.Picture kind = "jpg".equalsIgnoreCase(a.str("as"))
                            ? com.fadcam.ui.library.VideoKeep.Picture.JPG : com.fadcam.ui.library.VideoKeep.Picture.PNG;
                    return done(waitFor(t -> video().saveFrame(kind, t), 600), "saved frame");
                });

        r.add(ActionSpec.of("player_save_sound", "Save the video's sound as its own file")
                .help("Saves the sound of the video that is playing as M4A (default: the video's own sound copied as it is"
                        + " when it can be, no quality lost) or MP3, beside the video in the Library (\"Trip - sound.m4a\")."
                        + " Undo puts it in Trash. It is what they hear: with the edits when those are on, else the original's.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Save the sound, the Library's long-press sheet, or Joybot")
                .choice("as", false, "m4a (default) or mp3", java.util.Arrays.asList("m4a", "mp3"))
                .build(), (c, a) -> {
                    com.fadcam.ui.library.VideoKeep.Sound kind = "mp3".equalsIgnoreCase(a.str("as"))
                            ? com.fadcam.ui.library.VideoKeep.Sound.MP3 : com.fadcam.ui.library.VideoKeep.Sound.M4A;
                    return done(waitFor(t -> video().saveSound(kind, t), 900), "saved sound");
                });

        r.add(ActionSpec.of("player_info", "Show the video's details")
                .help("Shows the details sheet of the video that is playing (size, length, codec, frame rate, where it is).")
                .wing("APP", FAMILY).effect(Effect.READ).where("the video player › Joybot › Details")
                .build(), (c, a) -> {
                    PlayerHands.Result r0 = onMain(() -> video().info());
                    c.route = "room";                                  // the sheet shows on the player
                    return ActionResult.unchanged(r0.said);
                });

        r.add(ActionSpec.of("player_trash", "Move the video to Trash")
                .help("Asks the person on the player screen, then moves the video that is playing to Trash"
                        + " and closes the player. They can bring it back from Trash or with Undo.")
                .wing("APP", FAMILY).effect(Effect.DESTRUCTIVE).where("the video player › Joybot › Delete")
                .build(), (c, a) -> {
                    PlayerHands.Result r0 = onMain(() -> video().askToTrash());
                    // The question shows on the player: go back to it, but only when it is asking (a refusal stays here).
                    if (r0.said.equals(c.app.getString(com.fadcam.R.string.player_trash_asked))) c.route = "room";
                    return ActionResult.unchanged(r0.said);
                });

        r.add(ActionSpec.of("player_screen_off", "Keep playing with the screen off")
                .help("on: the video's sound carries on with the screen off or in another app (with a notification);"
                        + " off: it stops when the screen goes off; toggle: the other one.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Play with screen off")
                .text("on", true, "on, off or toggle")
                .build(), (c, a) -> {
                    String on = lower(a.str("on"));
                    return done(onMain(() -> {
                        PlayerHands.Video v = video();
                        boolean to = "toggle".equals(on) ? !v.playsWithScreenOff() : !"off".equals(on);
                        return v.keepPlayingWithScreenOff(to);
                    }), "screen-off change");
                });

        r.add(ActionSpec.of("player_sleep_timer", "Set the sleep timer")
                .help("Pauses the video after this many minutes (0 turns the timer off).")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Sleep timer")
                .number("minutes", true, "Minutes, 0 for off", 0.0, 600.0)
                .build(), (c, a) -> {
                    int m = (int) Math.round(a.num("minutes"));
                    return done(onMain(() -> video().sleepTimer(m)), "sleep timer");
                });

        r.add(ActionSpec.of("player_speed", "Set the playing speed")
                .help("How fast the video plays: 0.25 to 4 (1 is normal).")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player's speed button (1×), or Joybot")
                .number("speed", true, "0.25 to 4", 0.25, 4.0)
                .build(), (c, a) -> {
                    float s = (float) (double) a.num("speed");
                    return done(onMain(() -> video().setSpeed(s)), "speed change");
                });

        r.add(ActionSpec.of("player_look", "Change how the player looks")
                .help("Sets one part of the video player's look, for every video from now on. part: ambient (the film's own light"
                        + " glows around it), graffiti (off = black around the film), slanted (the slanted play buttons; off = a round"
                        + " one in the row), old_wave (the old sound wave; off = the Studio's coloured one), scissors (the edit tools'"
                        + " button on the player), middle (the earlier look: play in the middle of the film, black around it, the"
                        + " old wave; off = the new look), fill (the film fills the screen), captions (what is said, as text). on: on, off or"
                        + " toggle. Without a part it shows the person all of these as buttons.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Player look…")
                .choice("part", false, "Which part of the look", java.util.Arrays.asList("ambient", "graffiti", "slanted", "old_wave",
                        "scissors", "middle", "fill", "captions"))
                .text("on", false, "on, off or toggle")
                .build(), (c, a) -> {
                    LookPart part = LookPart.of(lower(a.str("part")));
                    String on = lower(a.str("on"));
                    PlayerHands.FollowUp row = PlayerHands.FollowUp.group(com.fadcam.ui.faditor.ai.joybot.PlayerIdeas.LOOK);
                    if (part == null) {
                        return ActionResult.unchanged(onMain(() -> {
                            video();
                            PlayerHands.followUp(row);
                            return "What should change? It stays like that for every video.";
                        }));
                    }
                    return done(onMain(() -> {
                        PlayerHands.Video v = video();
                        PlayerHands.Result r0 = v.setLook(part, "toggle".equals(on) ? !v.look(part) : !"off".equals(on));
                        PlayerHands.followUp(row);                          // the next one is a tap away
                        return r0;
                    }), "player look");
                });

        r.add(ActionSpec.of("player_undo", "Undo the last player change")
                .help("Takes back the last change made to the open video. When that is the person's own, on the player's edit strip, it asks"
                        + " them first: pass its question on, and call it again only once they say yes.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Undo")
                .build(), (c, a) -> {
                    return VisLabActions.undone(false, gate -> onMain(() -> { video(); return PlayerHands.undo(gate); }));
                });
    }

    // ── helpers (PlayerEditActions uses them too) ─────────────────────────────

    interface OnMain<T> { T go() throws ActionError; }
    interface Async { void go(@NonNull PlayerHands.Then then) throws ActionError; }

    @NonNull
    static PlayerHands.Video video() throws ActionError {
        PlayerHands.Video v = PlayerHands.open();
        if (v == null) throw new ActionError("No video is playing. Open one from the Library first.");
        return v;
    }

    @NonNull
    private static ActionResult play(@NonNull AppCtx c, @NonNull Args a) throws ActionError {
        String what = a.str("do");
        boolean at = a.has("at");
        if (("jump".equals(what) || "skip".equals(what)) && !at) throw new ActionError("How many seconds? Give at.");
        double s = at ? a.num("at") : 0;
        return done(onMain(() -> {
            PlayerHands.Video v = video();
            switch (what) {
                case "play": return v.play(true);
                case "pause": return v.play(false);
                case "sound_on": return v.soundOn();
                case "skip": return v.seek(v.positionMs() + Math.round(s * 1000));
                case "jump": return v.seek(Math.round(s * 1000));
                default: return v.seek(0L);
            }
        }), "jump");
    }

    /** Straight into the folder he was given (R-LI3). */
    @NonNull
    private static ActionResult move(@NonNull AppCtx c, @NonNull String ref) throws ActionError {
        com.fadcam.ui.library.LibraryItem it = onMain(() -> video().inFolder());
        if (it == null) return ActionResult.unchanged(c.app.getString(com.fadcam.R.string.player_not_in_folder));
        List<String> dirs;
        try {
            dirs = com.fadcam.ui.library.LibraryHands.folders(c.app, it);
        } catch (Exception e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("The folders couldn't be read", e));
        }
        String dir = LibraryThingActions.folder(c, dirs, ref);
        if (com.fadcam.joyfolder.Placement.parentOf(it.folderPath).equals(dir)) throw new ActionError("It is in there already.");
        return done(waitFor(t -> video().moveTo(dir, t), 60), "move");
    }

    @NonNull
    private static String now() throws ActionError {
        PlayerHands.Video v = video();
        StringBuilder b = new StringBuilder("Playing \"").append(v.name()).append('"');
        if (v.durationMs() > 0) b.append(", ").append(clock(v.positionMs())).append(" of ").append(clock(v.durationMs()));
        b.append(v.paused() ? ", paused" : ", playing").append(", at ").append(v.speed()).append("x");
        b.append(v.playsWithScreenOff() ? ", keeps playing with the screen off" : ", stops when the screen goes off");
        if (v.sleepMinutesLeft() > 0) b.append(", sleep timer ").append(v.sleepMinutesLeft()).append(" min");
        return b.append('.').toString();
    }

    private static String clock(long ms) {
        long s = ms / 1000L;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static String lower(String s) { return s == null ? "toggle" : s.trim().toLowerCase(Locale.ROOT); }

    @NonNull
    static ActionResult done(@NonNull PlayerHands.Result r, @NonNull String noun) {
        if (r.undo == null) return ActionResult.unchanged(r.said);
        PlayerHands.remember(r.undo, noun);
        return ActionResult.changed(r.said, new ArrayList<>());
    }

    /** Runs on the main thread (the player's views live there) and waits for the answer. */
    static <T> T onMain(@NonNull OnMain<T> f) throws ActionError {
        if (Looper.myLooper() == Looper.getMainLooper()) return f.go();
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<ActionError> err = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        MAIN.post(() -> {
            try { out.set(f.go()); } catch (ActionError e) { err.set(e); } catch (RuntimeException e) {
                err.set(new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("That didn't work on the player", e)));
            } finally { latch.countDown(); }
        });
        await(latch, 5);
        if (err.get() != null) throw err.get();
        return out.get();
    }

    /** An action that answers later (a frame being written): waits up to {@code seconds} for it. */
    @NonNull
    static PlayerHands.Result waitFor(@NonNull Async f, int seconds) throws ActionError {
        AtomicReference<PlayerHands.Result> out = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        onMain(() -> { f.go(r -> { out.set(r); latch.countDown(); }); return Boolean.TRUE; });
        await(latch, seconds);
        return out.get();
    }

    private static void await(@NonNull CountDownLatch latch, int seconds) throws ActionError {
        try {
            if (!latch.await(seconds, TimeUnit.SECONDS)) throw new ActionError("The player didn't answer in time.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ActionError("Stopped.");
        }
    }
}
