package com.fadcam.ui.faditor.ai.actions;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.PlainTrouble;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.roomsend.RoomSend;
import com.fadcam.ui.library.LibraryHands;
import com.fadcam.ui.library.LibraryItem;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import cc.joycreator.textlab.LookExport;
import cc.joycreator.textlab.TextLabHands;
import cc.joycreator.textlab.TextLookShelf;
import cc.joycreator.textlab.TitleLook;
import cc.joycreator.textlab.TlLookFiles;

/** The rest of TitleScreen for Joybot (R-TS1, R-TS2): a look's name and file, the light, the arrival, films and pictures, Studio. */
final class TextLabMoreActions {
    private TextLabMoreActions() { }

    private static final List<String> SHAPES = Arrays.asList("wide", "square", "tall"), SIZES = Arrays.asList("small", "medium", "large");

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("textlab_rename", "Rename a TitleScreen look")
                .help("Gives the person's own look on screen another name; its unsaved changes stay on screen.")
                .wing("APP", "textlab").effect(Effect.EDIT).where("TitleScreen › ⋮ › Rename")
                .text("name", true, "The new name")
                .build(), (c, a) -> said(() -> {
                    String name = a.str("name").trim();
                    if (name.isEmpty()) throw new ActionError("What should it be called?");
                    return ActionResult.changed(TextLabHands.rename(c.app, name), new ArrayList<>());
                }));

        r.add(ActionSpec.of("textlab_delete", "Delete a TitleScreen look")
                .help("Moves the person's own look on screen to Trash; for their copy of a built-in look that is \"Back to the original\"."
                        + " It asks them first: pass the question on, and call again with sure=true only once they say yes.")
                .wing("APP", "textlab").effect(Effect.DESTRUCTIVE).where("TitleScreen › ⋮ › Delete, or Back to the original")
                .flag("sure", false, "true only after they said yes")
                .build(), TextLabMoreActions::delete);

        r.add(ActionSpec.of("textlab_light", "Set the light in TitleScreen")
                .help("live: the light follows the phone as it is tilted; still: it stands where x and y say; sway: it moves by itself."
                        + " This is the room's light, for looking; a title in Studio has its own.")
                .wing("APP", "textlab").effect(Effect.EDIT).where("TitleScreen › Light: Live, Still, Sway")
                .choice("light", true, "Which", Arrays.asList("live", "still", "sway"))
                .number("x", false, "still: from the left (-1) to the right (1)", -1.0, 1.0)
                .number("y", false, "still: from below (-1) to above (1)", -1.0, 1.0)
                .build(), (c, a) -> said(() -> ActionResult.changed(TextLabHands.light(a.str("light"), a.has("x") ? a.num("x") : null, a.has("y") ? a.num("y") : null), new ArrayList<>())));

        r.add(ActionSpec.of("textlab_play", "Play how a TitleScreen look arrives")
                .help("For a look that burns, grows, blows away or breaks: plays it from the start, or holds it at a moment (at, 0 to 1)."
                        + " Only shown: the look stays as it is.")
                .wing("APP", "textlab").effect(Effect.READ).where("TitleScreen › the play button under the picture")
                .number("at", false, "Hold it here: 0 (not begun) to 1 (done)", 0.0, 1.0)
                .build(), (c, a) -> said(() -> {
                    String s = TextLabHands.arrival(a.has("at") ? a.num("at") : null);
                    c.route = "room";
                    return ActionResult.unchanged(s);
                }));

        r.add(ActionSpec.of("textlab_export", "Save a TitleScreen title as a picture or video")
                .help("Makes a picture, a video or a moving sheet of the words in the look, into the Joy Creator folder's exports. Uses what"
                        + " is on the screen; or give look and words to make one with the room closed.")
                .wing("APP", "textlab").effect(Effect.EDIT).where("TitleScreen › Share")
                .choice("as", true, "picture (PNG), video (MP4) or sheet (a moving sprite sheet)", Arrays.asList("picture", "video", "sheet"))
                .choice("shape", false, "wide (default), square or tall", SHAPES)
                .choice("size", false, "small (720), medium (1080, default) or large (4K)", SIZES)
                .flag("clear", false, "true: see-through behind the words (a picture or a sheet)")
                .number("seconds", false, "A video's length (default 5; longer when the look takes longer to write the words)", 1.0, 30.0)
                .text("look", false, "A look by name (default: the one on screen)")
                .text("words", false, "The words (default: those on screen)")
                .build(), TextLabMoreActions::export);

        r.add(ActionSpec.of("textlab_to_studio", "Send a TitleScreen title to a Studio project")
                .help("Puts the words in their look into a project as a title on top. Ask which project when they didn't say. Inside an open"
                        + " project use add_textlab_title instead.")
                .wing("APP", "textlab").effect(Effect.EDIT).where("TitleScreen › Use in Studio")
                .text("project", true, "The project's name, or \"new\" for a new one")
                .text("look", false, "A look by name (default: the one on screen)")
                .text("words", false, "The words (default: those on screen)")
                .build(), (c, a) -> said(() -> {
                    Title t = title(c, a);
                    TitleLook look = TitleLook.of(t.key, t.name, t.look.toString());
                    String w = RoomSend.words(look, t.words);
                    return SentToStudio.go(c, a.str("project"), RoomSend.projectName(w), "title “" + (w.length() > 24 ? w.substring(0, 23) + "…" : w).replace('\n', ' ') + "”", RoomSend.title(look, w));
                }));
    }

    private interface Saying { ActionResult go() throws Exception; }

    private static ActionResult said(Saying s) throws ActionError {
        try {
            return s.go();
        } catch (ActionError e) {
            throw e;
        } catch (cc.joycreator.textlab.TextLabRoom.Refused e) {
            throw new ActionError(e.getMessage());
        } catch (Exception e) {
            com.fadcam.FLog.w("TextLabMore", "not done", e);
            throw new ActionError(PlainTrouble.why(e, "TitleScreen couldn't do that."));
        }
    }

    private static ActionResult delete(AppCtx c, Args a) throws ActionError {
        return said(() -> {
            TextLookShelf.Item it = TextLabHands.mine(true);
            boolean original = TlLookFiles.isCopyOfBuiltIn(it);
            LibraryThingActions.sure(a, "look " + it.path, original ? "Put “" + it.name + "” back to the original? Your version goes to Trash." : "Move the look “" + it.name + "” to Trash?");
            LibraryItem file = null;
            for (LibraryItem x : LibraryActions.readLibrary(c.app)) if (it.path.equals(x.folderPath)) file = x;
            if (file == null) throw new ActionError("Its file isn't in the Joy Creator folder any more.");
            LibraryHands.Did d = LibraryHands.trash(c.app, Collections.singletonList(file));
            TextLabHands.gone(it);
            if (d.back != null) AppUndo.did(original ? "original “" + it.name + "”" : "delete of “" + it.name + "”", d.now, () -> {
                String said = d.back.run();
                TextLabHands.back(it);
                return said;
            });
            return ActionResult.changed(original ? "“" + it.name + "” is the original again; your version is in the Trash." : "“" + it.name + "” is in the Trash.", new ArrayList<>());
        });
    }

    private static final class Title {
        JSONObject look;
        String words, name, key;
    }

    /** What to make or send: the look and words given, else those on screen. */
    private static Title title(AppCtx c, Args a) throws Exception {
        Object[] on = TextLabHands.onScreen();
        Title t = new Title();
        if (a.has("look")) {
            TextLookShelf.Item it = shelfLook(c.app, a.str("look"));
            t.look = new JSONObject(it.look.toString());
            t.name = it.name;
            t.key = it.key;
        } else if (on != null) {
            t.look = (JSONObject) on[0];
            t.name = (String) on[2];
            t.key = (String) on[3];
        } else {
            throw new ActionError("TitleScreen isn't open: say which look and which words.");
        }
        t.words = a.has("words") ? a.str("words").trim().replace("\\n", "\n") : on != null ? (String) on[1] : "";
        if (t.words.trim().isEmpty()) t.words = t.look.optString("sample", "TEXT");
        return t;
    }

    @NonNull
    static TextLookShelf.Item shelfLook(@NonNull Context app, @NonNull String name) throws ActionError {
        return TextLookActions.shelfLook(TlLookFiles.merged(TextLookShelf.builtIn(app), TextLookShelf.inFolder(app)), name.trim());
    }

    private static int at(List<String> of, @Nullable String s, int otherwise) { return s == null || s.isEmpty() ? otherwise : of.indexOf(s); }

    private static ActionResult export(AppCtx c, Args a) throws ActionError {
        return said(() -> {
            Title t = title(c, a);
            LookExport.Kind kind = LookExport.Kind.valueOf(a.str("as").toUpperCase(java.util.Locale.ROOT));
            boolean clear = Boolean.TRUE.equals(a.bool("clear"));
            if (clear && kind == LookExport.Kind.VIDEO) throw new ActionError("A video can't be see-through: a picture or a moving sheet can.");
            String where = TextLabHands.make(c.app, t.look, t.words, kind, at(SHAPES, a.str("shape"), 0), at(SIZES, a.str("size"), 1), clear, a.has("seconds") ? a.num("seconds") : 5);
            if (LibraryHands.isThere(c.app, where)) AppUndo.did(kind == LookExport.Kind.VIDEO ? "video" : kind == LookExport.Kind.SHEET ? "moving sheet" : "picture", () -> LibraryHands.isThere(c.app, where) ? "there" : "gone", () -> {
                com.fadcam.ui.library.VideoKeepRun.takeBack(c.app, where);
                return "It is in the Trash.";
            });
            return ActionResult.changed("Saved: " + where + ".", new ArrayList<>());
        });
    }
}
