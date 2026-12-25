package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cc.joycreator.joybrush.android.HandsException;
import cc.joycreator.joybrush.android.JoybotBoards;
import cc.joycreator.joybrush.android.JoybotCare;
import cc.joycreator.joybrush.android.JoybotExport;
import cc.joycreator.joybrush.android.JoybotPaint;
import cc.joycreator.joybrush.android.JoybotWords;
import cc.joycreator.joybrush.android.library.DrawingLibrary;
import cc.joycreator.joybrush.android.picture.SizedDrawing;

/**
 * JoyBrush, the rest of the room (reach list R-JB2 to R-JB8): paint filled, picked up and adjusted, boards, words, exports, how brushes
 * behave, colour sets and a new drawing. What changes the drawing is a step of its own Undo; everything else gets an "Undo Joybot's …" button.
 */
final class JoyBrushMoreActions {
    private JoyBrushMoreActions() { }

    private static final String FAMILY = "joybrush";
    /** A page's longest side, as the New drawing sheet allows. */
    private static final int LONGEST = 4096;

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("joybrush_paint", "Fill, pick up and adjust paint")
                .help("Works on PAINT (pixels) of the open drawing; joybrush_select is for editable lines. lines, one command each, in order"
                        + " (the whole request is one Undo), coordinates percent of the page:"
                        + " \"layer <layer>\" (go to it first), \"fill x,y #RRGGBB\" (the bucket: fills the shape there), \"fill page #RRGGBB\","
                        + " \"gradient page #A #B\" (2 to 5 colours; also at x,y or selection; add radial, or from x,y to x,y)."
                        + " Pick paint up with \"all\" (everything on the layer) or \"box x,y w,h\", then: \"move dx,dy\", \"scale f\","
                        + " \"rotate deg\", \"flip\" / \"flip vertical\", \"duplicate\", \"delete\", \"fill selection #RRGGBB\","
                        + " \"adjust brightness 20 contrast -10\" (also hue, saturation, shadows, midtones, highlights, warmth, tint, blur,"
                        + " sharpen, soft edge)."
                        + " Deleting needs the person's yes: ASK FIRST and wait; call again with confirmed=true only after they say yes.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › the bucket, and Select on paint")
                .param("lines", Type.STRING_LIST, true, "Lines like \"fill 50,50 #FFCC00\", or \"all\" then \"rotate 15\"")
                .flag("confirmed", false, "true once the person said yes to a delete")
                .build(), JoyBrushMoreActions::paint);

        r.add(ActionSpec.of("joybrush_boards", "Change boards")
                .help("The open drawing's boards. lines, one command each (one Undo):"
                        + " \"new image|animation|sprite|tile|document <name>\" (then, if wanted, 640x480 pixels, at x,y percent of the page,"
                        + " grid 4x2 for a sprite board; a document board shows a .md or .txt of the Joy Creator folder by its name),"
                        + " \"select <board>\", \"rename <board> to <name>\", \"size <board> to 640x480\", \"place <board> at x,y\","
                        + " \"grid <board> 4x2\", \"tile <board> on|off\" (strokes wrap round), \"lock <board>\", \"unlock <board>\", \"copy <board>\","
                        + " \"join <animation> with <animation>\", \"delete <board>\". joybrush_describe lists the boards. For frames use"
                        + " joybrush_frames. Deleting needs the person's yes: ASK FIRST and wait; call again with confirmed=true.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Boards")
                .param("lines", Type.STRING_LIST, true, "Lines like \"new animation Walk 512x512\"")
                .flag("confirmed", false, "true once the person said yes to a delete")
                .build(), JoyBrushMoreActions::boards);

        r.add(ActionSpec.of("joybrush_words", "Put words in the drawing")
                .help("Words on a layer of their own in the open drawing, as the Text button makes them. do: add (default), change (other"
                        + " words, letters, colour or size for a text layer, where it stands) or flatten (its words become plain paint)."
                        + " font: Sans, Serif, Narrow, Mono, Hand or Script. look: a TitleScreen look by name instead of plain letters"
                        + " (like Neon Sign or Dark Steel). size: the letters' height, percent of the page's height (default 8)."
                        + " x, y: the middle of the words, percent of the page (default the middle). One Undo each.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Text")
                .text("do", false, "add, change or flatten")
                .text("words", false, "The words")
                .text("layer", false, "For change and flatten: the text layer (number or name; default the one painted on)")
                .text("font", false, "Sans, Serif, Narrow, Mono, Hand or Script")
                .text("look", false, "A TitleScreen look's name")
                .color("color", false, "The letters' colour, #RRGGBB (default the paint colour)")
                .number("size", false, "Letter height, percent of the page's height", 0.5, 100.0)
                .number("x", false, "Middle of the words, percent of the page", 0.0, 100.0)
                .number("y", false, "Middle of the words, percent of the page", 0.0, 100.0)
                .build(), JoyBrushMoreActions::words);

        r.add(ActionSpec.of("joybrush_export", "Export the drawing to a file")
                .help("Exports the open drawing as the Export menu does. format: png, jpeg, webp (flat pictures), svg (its lines), psd or ora"
                        + " (with layers, for other paint apps); gif, frames (PNG pictures) or sheet (sprite sheet) for an animation board."
                        + " whole=true for the whole drawing, else one board (board: its name; default the open one). The file goes into the Joy"
                        + " Creator folder when the person exports there; otherwise Android's save screen opens and THEY pick the place."
                        + " To send it to another room use joybrush_send_board or joybrush_send_to_studio.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Export")
                .text("format", true, "png, jpeg, webp, svg, psd, ora, gif, frames or sheet")
                .text("board", false, "The board's name")
                .flag("whole", false, "true for the whole drawing")
                .flag("paper", false, "Include the paper (default: the Export menu's own choice)")
                .build(), JoyBrushMoreActions::export);

        r.add(ActionSpec.of("joybrush_brush_care", "How brushes behave")
                .help("Settings around the brushes, one at a time (each with an Undo button). say: \"reset [brush]\" (all its settings as it"
                        + " came), \"star [brush]\" / \"unstar [brush]\" (stays at the top of the brush drawer), \"smoothing 0-100\" (steadier"
                        + " strokes) or \"smoothing own\" (each brush's own), \"editable lines on|off\" (strokes stay lines to reshape, or are"
                        + " painted), \"water 0-100\" or \"water refill\" (watercolour brushes). No brush named = the one in hand.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › hold a brush › its settings")
                .text("say", true, "One line like \"smoothing 60\"")
                .build(), JoyBrushMoreActions::care);

        r.add(ActionSpec.of("joybrush_colour_sets", "Colour sets")
                .help("The person's own colour sets in the colour wheel. Without say: lists them with their colours. say, one change (with an"
                        + " Undo button): \"new Autumn #B5442A #E0A040\", \"add Autumn #5A3A22\", \"remove Autumn #5A3A22\","
                        + " \"rename Autumn to Harvest\", \"delete Autumn\" (asks first; it goes to the Trash).")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › the colour wheel")
                .text("say", false, "One line like \"new Autumn #B5442A #E0A040\"")
                .flag("confirmed", false, "true once the person said yes to a delete")
                .build(), JoyBrushMoreActions::colourSets);

        r.add(ActionSpec.of("joybrush_new_drawing", "Start a new drawing")
                .help("Makes a new, empty drawing of a chosen size in the Library and opens it in JoyBrush (the drawing that is open now is"
                        + " kept). width and height in pixels, 16 to 4096 (default 2048 x 2048). It opens after this answer, so draw in it with"
                        + " the NEXT request or step, not in the same one.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Drawings › New")
                .text("name", false, "Its name (default: the Library's next, like Drawing 4)")
                .number("width", false, "Width in pixels", 16.0, (double) LONGEST)
                .number("height", false, "Height in pixels", 16.0, (double) LONGEST)
                .build(), JoyBrushMoreActions::newDrawing);
    }

    // ------------------------------------------------------------------ handlers

    @NonNull
    private static ActionResult paint(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> lines = some(a, "Give lines like \"fill 50,50 #FFCC00\".");
        if (JoybotPaint.deletes(lines)) {
            VisLabLookFiles.askedFirst(a, "jb-paint-delete:" + String.join("|", lines), "the picked paint",
                    "Delete the picked paint? Undo brings it back.");
        }
        return JoyBrushActions.run(() -> JoyBrushActions.MINE.paint(() -> JoybotPaint.run(lines, JoyBrushActions.token())));
    }

    @NonNull
    private static ActionResult boards(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> lines = some(a, "Give lines like \"new animation Walk\".");
        List<String> deletes = JoybotBoards.deletes(lines);
        if (!deletes.isEmpty()) {
            String names = JoybotBoards.deleteNames(lines);
            VisLabLookFiles.askedFirst(a, "jb-boards:" + String.join("|", deletes), names, "Delete " + names + "? Undo brings it back.");
        }
        return JoyBrushActions.run(() -> JoyBrushActions.MINE.layers(() -> JoybotBoards.run(ctx.app, lines, JoyBrushActions.token())));
    }

    @NonNull
    private static ActionResult words(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String how = a.str("do") == null ? "add" : a.str("do").trim().toLowerCase(Locale.US);
        String words = a.str("words"), layer = a.str("layer"), font = a.str("font"), named = blank(a.str("look"));
        String look = named == null ? null : TextLabMoreActions.shelfLook(ctx.app, named).key;
        Integer color = a.color("color");
        Double size = a.num("size");
        if (look != null && (font != null || color != null)) {
            throw new ActionError("A look brings its own letters and colours: give look, or font and color, not both.");
        }
        switch (how) {
            case "add":
                if (blank(words) == null) throw new ActionError("Which words?");
                return JoyBrushActions.run(() -> JoyBrushActions.MINE.unmarked(JoyBrushActions.MINE.paint(
                        () -> JoybotWords.add(ctx.app, words, font, look, color, size, a.num("x"), a.num("y")))));
            case "change":
                if (words == null && font == null && look == null && color == null && size == null) {
                    throw new ActionError("What should change: words, font, look, color or size?");
                }
                return JoyBrushActions.run(() -> JoyBrushActions.MINE.unmarked(JoyBrushActions.MINE.paint(
                        () -> JoybotWords.change(ctx.app, layer, words, font, look, color, size))));
            case "flatten":
                return JoyBrushActions.run(() -> JoyBrushActions.MINE.unmarked(JoyBrushActions.MINE.paint(() -> JoybotWords.flatten(layer))));
            default:
                throw new ActionError("do is add, change or flatten.");
        }
    }

    @NonNull
    private static ActionResult export(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String format = String.valueOf(a.str("format")).trim().toLowerCase(Locale.US);
        return JoyBrushActions.run(() -> JoybotExport.start(format, Boolean.TRUE.equals(a.bool("whole")), a.str("board"), a.bool("paper")));
    }

    @NonNull
    private static ActionResult care(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        try {
            return done(JoybotCare.brush(ctx.app, String.valueOf(a.str("say"))));
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult colourSets(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String say = blank(a.str("say"));
        try {
            if (say == null) return ActionResult.unchanged(JoybotCare.colourSets(ctx.app));
            if (say.toLowerCase(Locale.US).startsWith("delete")) {
                String name = say.substring(6).replaceAll("[\"“”]", "").trim();
                VisLabLookFiles.askedFirst(a, "jb-colours:" + name, name, "Move the colour set “" + name + "” to the Trash?");
            }
            return done(JoybotCare.colourSet(ctx.app, say));
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult newDrawing(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String name = blank(a.str("name"));
        Double w = a.num("width"), h = a.num("height");
        int wide = (int) Math.round(w != null ? w : h != null ? h : 2048), high = (int) Math.round(h != null ? h : wide);
        android.content.Intent open = SizedDrawing.INSTANCE.empty(ctx.app, wide, high, name);
        if (open == null) throw new ActionError("A new drawing couldn't be made (is the phone full?).");
        DrawingLibrary.Drawing made = DrawingLibrary.list(ctx.app).isEmpty() ? null : newest(ctx, open);
        String called = made == null ? name == null ? "the new drawing" : name : made.name;
        if (made != null) {
            final String file = made.file;
            AppUndo.did("drawing “" + called + "”", null, () -> {
                String not = DrawingLibrary.delete(ctx.app, file);
                if (not != null) throw new IllegalStateException(not);
                return "The drawing “" + called + "” is in the Trash.";
            });
        }
        open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> ctx.app.startActivity(open));
        return ActionResult.changed("Made the drawing “" + called + "”, " + wide + "×" + high + " pixels, and I'm opening it.", new ArrayList<>());
    }

    @Nullable
    private static DrawingLibrary.Drawing newest(@NonNull AppCtx ctx, @NonNull android.content.Intent open) {
        java.io.File f = DrawingLibrary.fileToOpen(ctx.app, open);
        if (f != null) for (DrawingLibrary.Drawing d : DrawingLibrary.list(ctx.app)) if (d.file.equals(f.getName())) return d;
        return null;
    }

    // ------------------------------------------------------------------ helpers

    /** The answer, and the button that takes it back. */
    @NonNull
    static ActionResult done(@NonNull JoybotCare.Done d) {
        if (d.noun == null) return ActionResult.unchanged(d.said);
        AppUndo.did(d.noun, d::now, d::back);
        return ActionResult.changed(d.said, new ArrayList<>());
    }

    @NonNull
    private static List<String> some(@NonNull Args a, @NonNull String none) throws ActionError {
        List<String> out = new ArrayList<>();
        for (String l : a.list("lines")) if (!l.trim().isEmpty()) out.add(l.trim());
        if (out.isEmpty()) throw new ActionError(none);
        return out;
    }

    @Nullable
    private static String blank(@Nullable String s) { return s == null || s.trim().isEmpty() ? null : s.trim(); }
}
