package com.fadcam.ui.faditor.ai.actions;

import android.Manifest;
import android.content.Intent;

import androidx.annotation.NonNull;

import com.fadcam.markdoc.DocLooks;
import com.fadcam.ui.capture.CaptureHands;
import com.fadcam.ui.capture.prompter.PrompterHands;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.CaptureRules;
import com.fadcam.ui.library.LibraryItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * Capture's own buttons and pages from Joybot (R-CA1 to R-CA4): a photo, the camera and its picture, the Camera and Stamp
 * pages, the voice recorder, the teleprompter ({@link CaptureHands}, {@link PrompterHands}). A photo and the microphone need
 * the person's own words; what tells where the phone is, or listens, he can only turn off.
 */
final class CameraActions {
    private CameraActions() { }

    private static final List<String> CAMERAS = Arrays.asList("back", "front", "both"), LENSES = Arrays.asList("ultra_wide", "main", "tele"),
            QUALITIES = Arrays.asList("4K", "1440p", "1080p", "720p", "480p"), SHAPES = Arrays.asList("wide", "classic", "square", "full"),
            WAYS = Arrays.asList("upright", "sideways"), FILES = Arrays.asList("smaller", "plays_anywhere"), BIG = Arrays.asList("back", "front"),
            CORNERS = Arrays.asList("top_left", "top_right", "bottom_left", "bottom_right"), SIZES = Arrays.asList("small", "medium", "large"),
            STAMPS = Arrays.asList("none", "date", "date_and_name", "name"), ZONES = Arrays.asList("off", "number", "name"),
            WHERE = Arrays.asList("off", "address", "numbers"), VOICE = Arrays.asList("status", "start", "go_on", "pause", "stop", "bookmark"),
            LINES = Arrays.asList("column", "one_line");

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("capture_describe", "Read how Capture is set")
                .help("The camera, zoom, film, stamp and teleprompter as they stand. Read this before changing them.")
                .wing("APP", "capture").effect(Effect.READ).where("Capture")
                .build(), (ctx, a) -> ActionResult.unchanged(CaptureHands.describe(ctx.app) + "\n" + PrompterHands.describe(ctx.app)));
        r.add(ActionSpec.of("take_photo", "Take a photo")
                .help("One photo at once, only when the person asked for one in their own words. While filming it is taken out of the film. There is no Undo: it is in the Library.")
                .wing("APP", "capture").effect(Effect.EDIT).where("Capture › the photo button")
                .choice("camera", false, "back or front; without it, the one Capture uses", BIG)
                .build(), CameraActions::photo);
        r.add(ActionSpec.of("set_camera", "Switch the camera, lens, zoom, light and brightness")
                .help("Only what you name changes, in one Undo step. While it records: camera, zoom, brightness, the holds, mirror and light. This never starts a recording.")
                .wing("APP", "capture").effect(Effect.EDIT).where("Capture › the buttons around the picture")
                .choice("camera", false, "back, front, or both at once", CAMERAS)
                .choice("lens", false, "A lens of the back camera", LENSES)
                .number("zoom", false, "1 is the lens as it is, 2 twice as close", 0.1, 100.0)
                .number("brightness", false, "In stops: 0 by itself, 1 brighter, -1 darker", -8.0, 8.0)
                .flag("hold_focus", false, "Keep the focus where it is")
                .flag("hold_brightness", false, "Keep the brightness as it is")
                .flag("mirror", false, "Film the front camera as in a mirror")
                .flag("light", false, "The light beside the camera")
                .flag("picture", false, "Show the camera's picture in Capture; it films without it too")
                .build(), CameraActions::camera);
        r.add(ActionSpec.of("set_camera_film", "Change what the camera films: quality, rate, shape")
                .help("Capture's Camera page, for the next recording. Only what this phone's camera can do; a wrong one answers with what there is. Shape is set before quality.")
                .wing("APP", "capture").effect(Effect.EDIT).where("Capture › the menu › Camera and video")
                .choice("shape", false, "wide 16:9, classic 4:3, square, full the whole screen", SHAPES)
                .choice("quality", false, "How fine", QUALITIES)
                .number("rate", false, "Pictures a second", 24.0, 120.0)
                .number("detail", false, "Mbps; 0 lets the app choose", 0.0, 200.0)
                .choice("way", false, "How the film stands", WAYS)
                .choice("file", false, "The kind of file", FILES)
                .choice("big", false, "Both cameras: which is big", BIG)
                .choice("small_place", false, "Both cameras: where the small picture is", CORNERS)
                .choice("small_size", false, "Both cameras: how large it is", SIZES)
                .flag("two_files", false, "Both cameras: a film of each")
                .flag("place_in_file", false, "Only false: stop keeping the place in the file. Turning it on is the person's tick")
                .build(), CameraActions::film);
        r.add(ActionSpec.of("set_stamp", "Change the stamp written into films")
                .help("Capture's Stamp page: the words, date and more on the picture. where, speed, height, accuracy, map_grid, loudness and weather can only be turned off here;"
                        + " turning them on is the person's own tick, because they tell where the phone is, listen, or ask the internet.")
                .wing("APP", "capture").effect(Effect.EDIT).where("Capture › the menu › Stamp")
                .choice("stamp", false, "What it shows", STAMPS)
                .text("words", false, "The person's own words on it; empty takes them off")
                .choice("time_zone", false, "Beside the time", ZONES)
                .choice("where", false, "off, or how a place that shows already is written", WHERE)
                .number("where_every", false, "Seconds between looking where the phone is", 1.0, 3600.0)
                .flag("compass", false, "Which way it looks")
                .flag("map_grid", false, "false turns it off").flag("speed", false, "false turns it off").flag("height", false, "false turns it off")
                .flag("accuracy", false, "false turns it off").flag("loudness", false, "false turns it off").flag("weather", false, "false turns it off")
                .build(), CameraActions::stamp);
        r.add(ActionSpec.of("voice_recorder", "Record a voice note: start, pause, stop, bookmark")
                .help("Capture's voice recorder. start is a new recording, go_on carries on after a pause or adds to the last one. Both only when the person asked for it in their own words:"
                        + " they turn the microphone on. bookmark marks the moment while it records.")
                .wing("APP", "capture").effect(Effect.EDIT).where("Capture › Audio")
                .choice("step", true, "What to do", VOICE)
                .text("name", false, "bookmark: what to call it")
                .build(), CameraActions::voice);
        r.add(ActionSpec.of("teleprompter", "Set up the teleprompter and roll its words")
                .help("Words to read beside the lens while filming. The script is a document in the Library (.md or .txt). roll starts the words when Capture shows, and opens Capture.")
                .wing("APP", "capture").effect(Effect.EDIT).where("Capture › the teleprompter button")
                .text("script", false, "The document, by name or by key from list_library")
                .flag("open", false, "Show it, or put it away")
                .flag("roll", false, "true: the words roll now")
                .flag("top", false, "true: back to the top")
                .number("faster", false, "Steps faster; below 0 slower", -20.0, 20.0)
                .number("speed", false, "Lines a second; 1 is calm reading", 0.25, 8.0)
                .choice("look", false, "How it looks", DocLooks.IDS)
                .number("size", false, "The letters: 1 as they are, 1.5 larger", 0.6, 2.4)
                .flag("mirror", false, "Mirrored, for a glass in front of the lens")
                .choice("shape", false, "A column, or one line under the lens", LINES)
                .flag("countdown", false, "3-2-1 before the words roll")
                .build(), CameraActions::prompter);
    }

    private static ActionResult done(String said) { return ActionResult.changed(said, new ArrayList<>()); }

    /** What he asked for, kept in the order it must be done in. */
    private static LinkedHashMap<String, Object> want(Args a, String... pairs) throws ActionError {
        LinkedHashMap<String, Object> w = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (!a.has(pairs[i])) continue;
            Boolean b = a.bool(pairs[i]);
            if (b != null) w.put(pairs[i + 1], b);
        }
        return w;
    }

    private static ActionResult change(AppCtx ctx, String all, LinkedHashMap<String, Object> w) throws ActionError {
        if (w.isEmpty()) throw new ActionError("Say what to change; capture_describe says how it is now.");
        String only = w.keySet().iterator().next().replace('_', ' ');
        try {
            return done(CaptureHands.change(ctx.app, w.size() == 1 && !only.equals("words") && !only.equals("where") && !only.equals("every") ? only : all, w));
        } catch (CaptureHands.Cannot e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "Capture couldn't do that."));
        }
    }

    // ── each ──

    private static ActionResult photo(AppCtx ctx, Args a) throws ActionError {
        String cam = a.choice("camera", BIG);
        if (!CaptureRules.askedForPhoto(AIChatState.liveAsk)) {
            throw new ActionError("Only you can take a photo.\nNot done: the person's own words didn't ask for one. Ask them; take it only after they say so in their words.");
        }
        if (!CaptureActions.granted(ctx, Manifest.permission.CAMERA)) {
            throw new ActionError("Joy Creator isn't allowed the camera yet.\nNot done: only the person can allow it; offer to open Capture (open_room record), where Android asks.");
        }
        Intent i = new Intent(ctx.app, com.fadcam.PhotoCaptureActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (cam != null) i.putExtra(com.fadcam.PhotoCaptureActivity.EXTRA_SHORTCUT_PHOTO_CAMERA_MODE, cam);
        ctx.app.startActivity(i);
        return done("Click. The photo is in your Library.");
    }

    private static ActionResult camera(AppCtx ctx, Args a) throws ActionError {
        LinkedHashMap<String, Object> w = new LinkedHashMap<>();
        if (a.has("camera")) w.put("camera", a.choice("camera", CAMERAS));
        if (a.has("lens")) {
            String l = a.choice("lens", LENSES);
            w.put("lens", "tele".equals(l) ? "TELE" : "ultra_wide".equals(l) ? "ULTRA" : "WIDE");
        }
        if (a.has("zoom")) w.put("zoom", a.num("zoom"));
        if (a.has("brightness")) w.put("brightness", a.num("brightness"));
        w.putAll(want(a, "hold_focus", "hold_focus", "hold_brightness", "hold_brightness", "mirror", "mirror", "picture", "picture", "light", "light"));
        return change(ctx, "camera choices", w);
    }

    private static ActionResult film(AppCtx ctx, Args a) throws ActionError {
        LinkedHashMap<String, Object> w = new LinkedHashMap<>();
        if (a.has("way")) w.put("way", a.choice("way", WAYS));
        if (a.has("file")) w.put("file", "smaller".equals(a.choice("file", FILES)) ? "smaller" : "anywhere");
        if (a.has("shape")) w.put("shape", a.choice("shape", SHAPES).toUpperCase(Locale.ROOT));
        if (a.has("quality")) {
            String q = a.choice("quality", QUALITIES);
            w.put("quality", "4K".equals(q) ? 2160 : Integer.parseInt(q.replace("p", "")));
        }
        if (a.has("rate")) w.put("rate", a.num("rate"));
        if (a.has("detail")) w.put("detail", a.num("detail"));
        if (a.has("big")) w.put("big", a.choice("big", BIG).toUpperCase(Locale.ROOT));
        if (a.has("small_place")) w.put("small_place", a.choice("small_place", CORNERS).toUpperCase(Locale.ROOT));
        if (a.has("small_size")) w.put("small_size", a.choice("small_size", SIZES).toUpperCase(Locale.ROOT));
        w.putAll(want(a, "two_files", "two_files", "place_in_file", "place_in_file"));
        return change(ctx, "film choices", w);
    }

    private static ActionResult stamp(AppCtx ctx, Args a) throws ActionError {
        LinkedHashMap<String, Object> w = new LinkedHashMap<>();
        if (a.has("stamp")) {
            String s = a.choice("stamp", STAMPS);
            w.put("stamp", "none".equals(s) ? "no_watermark" : "date".equals(s) ? "timestamp" : "name".equals(s) ? "badge_fadcam" : "timestamp_fadcam");
        }
        if (a.raw().get("words") != null) w.put("words", String.valueOf(a.raw().get("words")));      // empty: taken off
        if (a.has("time_zone")) w.put("zone", a.choice("time_zone", ZONES));
        if (a.has("where")) w.put("where", a.choice("where", WHERE));
        if (a.has("where_every")) w.put("every", a.num("where_every"));
        w.putAll(want(a, "compass", "compass", "map_grid", "utm", "speed", "speed", "height", "height", "accuracy", "accuracy", "loudness", "noise", "weather", "weather"));
        return change(ctx, "stamp", w);
    }

    private static ActionResult voice(AppCtx ctx, Args a) throws ActionError {
        String step = a.choice("step", VOICE);
        if ("start".equals(step) || "go_on".equals(step)) {
            if (!CaptureRules.askedForVoice(step, AIChatState.liveAsk)) {
                throw new ActionError("Only you can start the microphone.\nNot done: the person's own words didn't ask to record. Ask them; start only after they say so in their words.");
            }
            if (!CaptureActions.granted(ctx, Manifest.permission.RECORD_AUDIO)) {
                throw new ActionError("Joy Creator isn't allowed the microphone yet.\nNot done: only the person can allow it; offer to open Capture (open_room record), where Android asks.");
            }
            if (com.fadcam.SharedPreferencesManager.getInstance(ctx.app).isRecordingInProgress()) {
                throw new ActionError("The camera is recording and has the microphone. Stop it first.");
            }
        }
        try {
            String said = CaptureHands.voice(ctx.app, "bookmark".equals(step) ? "mark" : step, a.str("name"));
            return "status".equals(step) ? ActionResult.unchanged(said) : done(said);
        } catch (CaptureHands.Cannot e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "Capture couldn't do that."));
        }
    }

    private static ActionResult prompter(AppCtx ctx, Args a) throws ActionError {
        PrompterHands.Want w = new PrompterHands.Want();
        if (a.has("script")) {
            LibraryItem it = LibraryActions.find(ctx.app, documents(ctx), a.str("script").trim());
            w.script = it.folderPath;
        }
        w.open = a.bool("open");
        w.mirror = a.bool("mirror");
        w.countdown = a.bool("countdown");
        w.look = a.choice("look", DocLooks.IDS);
        if (a.has("shape")) w.line = "one_line".equals(a.choice("shape", LINES));
        if (a.has("speed")) w.speed = a.num("speed").floatValue();
        if (a.has("size")) w.size = a.num("size").floatValue();
        if (a.has("faster")) w.pace = (int) Math.round(a.num("faster"));
        w.top = Boolean.TRUE.equals(a.bool("top"));
        w.roll = Boolean.TRUE.equals(a.bool("roll"));
        if ((w.roll || Boolean.TRUE.equals(w.open)) && w.script == null && !PrompterHands.hasScript(ctx.app)) {
            throw new ActionError("There's no script yet. Give script: a document in the Library, by name.");
        }
        String said = PrompterHands.change(ctx.app, w.script != null ? "teleprompter script" : "teleprompter", w);
        if (said.isEmpty()) throw new ActionError("Say what to change; capture_describe says how it is now.");
        if (w.roll) ctx.route = "record";
        return done(said);
    }

    /** What the teleprompter can read: the documents in the Joy Creator folder. */
    private static List<LibraryItem> documents(AppCtx ctx) throws ActionError {
        List<LibraryItem> l = new ArrayList<>();
        for (LibraryItem it : LibraryActions.readLibrary(ctx.app)) {
            String f = it.folderPath == null ? "" : it.folderPath.toLowerCase(Locale.ROOT);
            if (f.endsWith(".md") || f.endsWith(".txt")) l.add(it);
        }
        if (l.isEmpty()) throw new ActionError("There are no documents in the Library yet. A script is a .md or .txt file there.");
        return l;
    }
}
