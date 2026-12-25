package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.HandsException;
import cc.joycreator.joybrush.android.JoybotHands;

/**
 * JoyBrush, the paint and animation room, as actions (app-wide host). They act on the drawing that is open
 * on screen, through {@link JoybotHands} (the same canvas calls the buttons use), so a layer or stroke made
 * here is one the person could have made by hand. Every change a request makes is one Undo press
 * (the request token is the canvas's undo group). Deleting a layer or frame needs the person's own yes.
 */
final class JoyBrushActions {
    private JoyBrushActions() { }

    private static final String FAMILY = "joybrush";

    /** Which of the drawing's steps is surely his ("undo that" asks about any other). */
    static final JoyBrushMine MINE = new JoyBrushMine(new JoyBrushMine.Drawing() {
        @Override public String revision() { return JoybotHands.revision(); }

        @Override public String words() {
            try { return JoybotHands.describe(); } catch (HandsException e) { return null; }
        }
    });

    /** Whether select lines change the drawing, not only what is picked. */
    private static boolean changes(@NonNull List<String> lines) {
        for (String l : lines) {
            if (l.trim().toLowerCase(java.util.Locale.US).matches("(move|scale|rotate|flip|recolou?r|brush|thicker|thinner|duplicate|group|ungroup|lock|unlock|delete|remove)\\b.*")) return true;
        }
        return false;
    }

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("joybrush_drawings", "List the drawings")
                .help("Lists the person's JoyBrush drawings (newest first) and says which is open now.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("JoyBrush › Drawings")
                .build(), JoyBrushActions::drawings);

        r.add(ActionSpec.of("joybrush_describe", "Read the open drawing")
                .help("Reads the open JoyBrush drawing in words: size, its layers (number, name, shown or hidden, opacity,"
                        + " which one is being painted on), its animation boards and frames, and the brush, size and colour"
                        + " in hand. Call it before changing anything.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("JoyBrush › Layers")
                .build(), JoyBrushActions::describe);

        r.add(ActionSpec.of("joybrush_layers", "Change layers")
                .help("Changes the open drawing's layers. lines, one command each (one Undo; hide, show and select are not Undo steps):"
                        + " \"add <name>\", \"rename <layer> to <name>\", \"hide <layer>\", \"show <layer>\", \"lock <layer>\","
                        + " \"unlock <layer>\", \"select <layer>\" (paint on it), \"opacity <layer> <0-100>\","
                        + " \"move <layer> to <number|top|bottom>\", \"duplicate <layer>\", \"delete <layer>\","
                        + " \"blend <layer> to <way>\" (normal, multiply, screen, overlay, soft light, add, colour …), \"merge <layer>\" (into the"
                        + " one below), \"clip <layer>\" / \"unclip <layer>\" (shows only on the paint below it), \"mask <layer>\" /"
                        + " \"unmask <layer>\", \"clear <layer>\" or \"clear all\" (empties the paint), \"flatten\" (what shows becomes one"
                        + " layer) or \"flatten <layer> and below\". A merge or flatten that would change how the picture looks is"
                        + " refused with the reason; say it again ending in \"anyway\" only when the person wants it."
                        + " <layer> is a number (1 = bottom), a name, or top / bottom / active. Deleting and clearing need the person's yes:"
                        + " ASK FIRST (name the layer) and wait; call again with confirmed=true only after they say yes.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Layers")
                .param("lines", Type.STRING_LIST, true, "Lines like \"add Sketch\" or \"opacity 2 40\"")
                .flag("confirmed", false, "true once the person said yes to a delete or clear")
                .build(), JoyBrushActions::layers);

        r.add(ActionSpec.of("joybrush_frames", "Change animation frames")
                .help("Animation frames of the drawing's animation board. lines, one command each: \"add blank\" (an empty frame"
                        + " after the current one), \"add copy\" (a duplicate of it), \"add link\", \"select <n>\" (go to frame n),"
                        + " \"delete [n]\" (default: the current frame), \"new board <name>\" (make an animation board when the"
                        + " drawing has none), \"speed <frames a second>\", \"hold [n] <ticks>\" (how long frame n stays), \"move <n> to <m>\","
                        + " \"tween [n] on|off\" (it slides into the next frame), \"end loop|pingpong|hold|blank\" (what happens after the last"
                        + " frame), \"play\", \"stop\", \"onion on|off\" (the frames beside this one show through), \"touch to play on|off\"."
                        + " Deleting needs the person's yes: ASK FIRST and wait; call again with"
                        + " confirmed=true only after they say yes.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › the animation board's frame strip")
                .param("lines", Type.STRING_LIST, true, "Lines like \"add copy\" or \"select 3\"")
                .flag("confirmed", false, "true once the person said yes to a delete")
                .build(), JoyBrushActions::frames);

        r.add(ActionSpec.of("joybrush_brush", "Set brush, colour, size")
                .help("Picks what the person paints with: brush (name or id; unknown name lists the brushes), colour (#RRGGBB),"
                        + " size in pixels, opacity 1-100. Give any of them.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › the tool strip")
                .text("brush", false, "A brush's name or id")
                .color("color", false, "Paint colour, #RRGGBB")
                .number("size", false, "Brush size in pixels", 0.5, 2000.0)
                .number("opacity", false, "Opacity 1-100 (percent)", 1.0, 100.0)
                .build(), JoyBrushActions::brush);

        // P064 (12-10): Joybot the brush maker. Tunes and makes brushes through the advanced-settings sliders, and tries
        // every one with an offscreen trial stroke before handing it over.
        r.add(ActionSpec.of("joybrush_brush_knobs", "Read a brush's settings")
                .help("Lists a brush's advanced settings (the sliders its settings sheet shows when the brush is held), each as"
                        + " key: label = position 0-100%. brush: name or id (default: the one in hand). Read this before"
                        + " joybrush_tune_brush or joybrush_make_brush. Changes nothing.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("JoyBrush › hold a brush › its settings")
                .text("brush", false, "A brush's name or id (default: the one in hand)")
                .build(), JoyBrushActions::brushKnobs);

        r.add(ActionSpec.of("joybrush_tune_brush", "Tune a brush like a pro")
                .help("Moves a brush's advanced-settings sliders, as the person would on its settings sheet: settings, one per"
                        + " line, \"<label or key> <0-100>\" (\"Hardness 80\", \"stamp.spacing 25\"), \"+10\"/\"-10\" to nudge,"
                        + " or on/off for a tick box. Joybot tries it with a trial stroke first and refuses a tuning that"
                        + " draws nothing or breaks the stroke apart; the trial picture is kept in the Library. The chat gets a"
                        + " button that takes the tuning back. brush: name or id (default: the one in hand).")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › hold a brush › its settings")
                .text("brush", false, "A brush's name or id (default: the one in hand)")
                .param("settings", Type.STRING_LIST, true, "Lines like \"Hardness 80\" or \"Grain off\"")
                .build(), JoyBrushActions::tuneBrush);

        r.add(ActionSpec.of("joybrush_make_brush", "Make a new brush")
                .help("Makes a NEW brush of the person's own from a base brush (name or id; default the one in hand) with"
                        + " settings lines like joybrush_tune_brush (none = a straight copy), named name. Joybot tries it with"
                        + " a trial stroke first and refuses a brush that draws nothing or breaks apart; the trial picture is"
                        + " kept in the Library. It is saved with the person's brushes (Supplies/Brushes in their Joy Creator"
                        + " folder), shows in the brush drawer, and is put in hand. The base brush is not changed.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › the brush drawer")
                .text("name", true, "The new brush's name")
                .text("base", false, "The brush to start from (default: the one in hand)")
                .param("settings", Type.STRING_LIST, false, "Lines like \"Hardness 80\" or \"Grain off\"")
                .build(), JoyBrushActions::makeBrush);

        r.add(ActionSpec.of("joybrush_draw", "Draw shapes")
                .help("Draws strokes with the brush and colour in hand, on the layer being painted on (or layer). shapes, one stroke"
                        + " each, coordinates are PERCENT of the page (0,0 top-left; 100,100 bottom-right):"
                        + " \"line x1,y1 x2,y2\", \"rect x,y width,height\", \"ellipse cx,cy rx,ry\" (\"circle cx,cy r\"),"
                        + " \"polyline x,y x,y …\", \"polygon x,y x,y …\" (closed). They are real strokes, so Undo removes them."
                        + " Exact vector shapes for logos and geometric art: \"star cx,cy r points [inner 0-1, default 0.45]\","
                        + " \"ngon cx,cy r sides\" (regular polygon, a corner on top), \"arc cx,cy r start end\" (degrees clockwise"
                        + " from 3 o'clock); star/ngon/arc stay round on any page (r is percent of the page width). \"svg <path data>\""
                        + " takes SVG path commands M L H V C S Q T A Z (upper absolute, lower relative) in a 0-100 box over the"
                        + " page; each M part becomes its own stroke. For a logo or anything to keep reshaping, pass lines=true:"
                        + " the strokes are kept as editable lines (a line brush must be in hand; it says so if not), then"
                        + " joybrush_select can recolour, scale or group them. Set the colour first with joybrush_brush.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › the canvas")
                .param("shapes", Type.STRING_LIST, true, "Lines like \"circle 50,50 20\" or \"line 10,10 90,10\"")
                .text("layer", false, "Layer to paint on (number or name) instead of the current one")
                .flag("lines", false, "Keep the strokes as editable lines (logos, shapes to reshape later)")
                .build(), JoyBrushActions::draw);

        // BOT4-b (12-09): the rest of the top bar, by voice or by the connected AI.
        r.add(ActionSpec.of("joybrush_undo", "Undo or redo")
                .help("Presses JoyBrush's own Undo (or Redo, with redo=true) steps times, 1-20 (default 1), as the top bar's"
                        + " buttons do: guide changes count as steps too. What one request painted or changed in the layers is one step;"
                        + " brush, colour, size and what is shown or selected are not steps."
                        + " When the last step isn't surely Joybot's it asks the person first: pass its question on, and call it again only"
                        + " once they say yes. Says when there was nothing more to undo. Use it for \"undo that\", \"take back the last three\".")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › the top bar's Undo / Redo")
                .number("steps", false, "How many presses, 1-20 (default 1)", 1.0, 20.0)
                .flag("redo", false, "true to press Redo instead of Undo")
                .build(), JoyBrushActions::undo);

        r.add(ActionSpec.of("joybrush_guides", "Symmetry and guides")
                .help("Turns drawing guides on or off, like the Guides menu (one Undo step). lines, one each: \"symmetry\" (mirror"
                        + " down the middle), \"symmetry horizontal\", \"radial <copies>\" (e.g. radial 8, a mandala),"
                        + " \"kaleidoscope <copies>\" (radial that mirrors too), \"grid [px]\", \"isometric\", \"perspective <1-3>\","
                        + " \"ruler\", \"snap on|off\", \"off <symmetry|grid|isometric|perspective|ruler|all>\", \"clear\"."
                        + " Symmetry and radial copy every stroke the person (or joybrush_draw) makes; they never snap.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Guides")
                .param("lines", Type.STRING_LIST, true, "Lines like \"radial 8\" or \"off symmetry\"")
                .build(), JoyBrushActions::guides);

        r.add(ActionSpec.of("joybrush_paper", "Change the paper")
                .help("Reads or changes the drawing's paper, like the Paper sheet (one Undo step). With no lines it lists the paper"
                        + " now and every look and surface by name. lines, one each: \"look <name>\", \"colour #RRGGBB\" (a flat"
                        + " paper), \"tint #RRGGBB|none\", \"surface <name>|smooth\", \"show <0-100>\" (how visible the look is),"
                        + " \"bite <0-100>\" (how much brushes feel the grain), \"scale <0.25-4>\", \"transparent on|off\","
                        + " \"light on|off|auto\". Names that are not in the list are refused with the list.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Paper")
                .param("lines", Type.STRING_LIST, false, "Lines like \"look Cold press\" or \"colour #F4EBD9\"; none = list")
                .build(), JoyBrushActions::paper);

        r.add(ActionSpec.of("joybrush_select", "Select and change lines")
                .help("Selects editable LINES on the layer being painted on and changes them with the Select tool's own steps"
                        + " (the whole request is one Undo). lines, one each, in order: pick with \"all\", \"last <n>\" (the newest"
                        + " n lines, e.g. ones you just drew), \"inside x,y w,h\" (whole lines in a box, percent of the page),"
                        + " \"same colour\" / \"same brush\" (add lines like the picked ones), \"invert\", \"none\"; then change"
                        + " with \"move dx,dy\" (percent of the page), \"scale f\" or \"scale fx,fy\", \"rotate deg\" (clockwise),"
                        + " \"flip\" / \"flip vertical\", \"recolour #RRGGBB\", \"brush <line brush>\", \"thicker [f]\","
                        + " \"thinner [f]\", \"duplicate\", \"group\", \"ungroup\", \"lock\", \"unlock\", \"delete\". For paint"
                        + " (pixels) use joybrush_paint. Deleting needs the person's yes: ASK FIRST and wait; call again with"
                        + " confirmed=true only after they say yes.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Select")
                .param("lines", Type.STRING_LIST, true, "Lines like \"all\", \"rotate 45\", \"recolour #FF0000\"")
                .flag("confirmed", false, "true once the person said yes to a delete")
                .build(), JoyBrushActions::select);

        r.add(ActionSpec.of("joybrush_trace", "Trace paint into editable lines")
                .help("Traces the PAINT on the layer being painted on into editable lines, as Select › Make editable lines does:"
                        + " a picture or a rough sketch becomes clean lines you can move, recolour and reshape with joybrush_select."
                        + " region: \"x,y w,h\" in percent of the page, or \"all\" (default). The lines replace the paint (one Undo"
                        + " brings it back) unless keep_paint=true. Needs a brush that makes lines in hand (joybrush_brush first)."
                        + " Use it to turn a generated or imported picture into artwork our tools can edit.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Select › Make editable lines")
                .text("region", false, "\"x,y w,h\" percent of the page, or \"all\"")
                .flag("keep_paint", false, "true to keep the paint under the new lines")
                .build(), JoyBrushActions::trace);

        // BOT4-c (12-09): a piece of the drawing becomes a picture other rooms (and cut_out_picture) can use.
        r.add(ActionSpec.of("joybrush_picture", "Save part of the drawing as a picture")
                .help("Saves the open drawing, or a region of it, as a PNG picture in the Joy Creator folder (the Library), drawn as"
                        + " the Export menu draws it: see-through around the paint unless paper=true. region: \"x,y w,h\" in percent"
                        + " of the page, or \"all\" (default: just the painted part). Nothing in the drawing changes. Then the picture"
                        + " can be cut out (cut_out_picture), added to a Studio project, or used anywhere a Library picture can.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Export › Flat picture")
                .text("region", false, "\"x,y w,h\" percent of the page, or \"all\"")
                .flag("paper", false, "true to keep the paper behind the paint")
                .text("name", false, "A name for the picture (default: the drawing's name)")
                .build(), JoyBrushActions::picture);

        r.add(ActionSpec.of("joybrush_place_picture", "Put a Library picture into the drawing")
                .help("Puts a picture from the Library (a cut-out, a generated picture, a photo) into the open drawing as paint on a"
                        + " NEW layer named after it, fitted inside place (\"x,y w,h\" percent of the page; default the whole page)"
                        + " without stretching, never enlarged, through Select's own Paste, and settles there. One Undo takes"
                        + " it away; to move it, Undo and place it again. To turn it into editable lines"
                        + " afterwards, use joybrush_trace. item: its name or key from list_library.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Select › Paste paint")
                .text("item", true, "The picture's name, or its key from list_library")
                .text("place", false, "\"x,y w,h\" percent of the page, or \"all\"")
                .text("layer_name", false, "Name for the new layer (default: the picture's name)")
                .build(), JoyBrushActions::placePicture);

        r.add(ActionSpec.of("joybrush_send_board", "Send an animation or board to Studio or Sprite Lab")
                .help("Sends one board of the open drawing, as the board export sheet's \"Send to Studio\" / \"Open in SpriteLab\""
                        + " does. An animation goes as a sprite sheet with all its frames and its speed: in Studio it lands as a"
                        + " playing sprite on the video (then place_sprite / set_sprite_playback / set_layer_transform adjust"
                        + " it); in Sprite Lab it opens for cells, pivots and named animations. An image board goes as a picture."
                        + " board: its name (default: the board open now, or the only animation). to: studio (default) or"
                        + " spritelab. The other room opens, so do this last in a JoyBrush request.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › a board › Export › Send to Studio / Open in Sprite Lab")
                .text("board", false, "The board's name (see joybrush_describe)")
                .text("to", false, "studio (default) or spritelab")
                .build(), JoyBrushActions::sendBoard);

        r.add(ActionSpec.of("joybrush_send_to_studio", "Send the drawing to Studio")
                .help("Sends the whole open drawing to Studio as one picture, as Export › Send to Studio does (a drawing that came"
                        + " from a Studio frame goes back into that project as a new layer). Studio opens and the person picks"
                        + " where it goes. Uses the Export menu's \"Include the paper\" choice.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Export › Send to Studio")
                .build(), JoyBrushActions::sendToStudio);

        r.add(ActionSpec.of("joybrush_fingers", "Fingers and pen")
                .help("Changes what fingers and the pen do in the open drawing, or lists it. Modes: Draw, Present (the page stays"
                        + " put), Kids (every finger paints), and the person's own. Say one thing at a time in plain words:"
                        + " \"switch to present\", \"lock turning\", \"unlock zooming\", \"four fingers sideways do undo\","
                        + " \"one finger moves the page\". Without say: the modes, and everything that can be said. The chat adds an Undo.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("JoyBrush › Joybot › Fingers and pen")
                .text("say", false, "The one change, in plain words")
                .build(), JoyBrushActions::fingers);

        JoyBrushMoreActions.register(r);
    }

    // ------------------------------------------------------------------ handlers

    @NonNull
    private static ActionResult drawings(@NonNull AppCtx ctx, @NonNull Args a) {
        return ActionResult.unchanged(JoybotHands.drawings(ctx.app));
    }

    @NonNull
    private static ActionResult fingers(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String now = JoybotHands.fingerMode();
        if (now == null) throw new ActionError("Open a drawing in JoyBrush first.");
        if (!a.has("say")) {
            return ActionResult.unchanged("Modes: " + JoybotHands.fingerModes() + ", in use: " + now + ".\nYou can say:\n"
                    + JoybotHands.fingerPhrases());
        }
        cc.joycreator.joybrush.android.fingers.FingerAnswer said = JoybotHands.fingers(a.str("say"));
        if (said == null) throw new ActionError("I couldn't turn that into a finger setting, so nothing was changed.");
        if (!said.changed) return ActionResult.unchanged(said.said);
        com.fadcam.ui.faditor.ai.joybot.FingerTalk.changed(said.undoId);
        return ActionResult.changed(said.said, java.util.Collections.<String>emptyList());
    }

    @NonNull
    private static ActionResult describe(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        try {
            return ActionResult.unchanged(JoybotHands.describe());
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    /** "remove Sketch" deletes on the screen, so it needs the person's yes exactly as "delete Sketch" does. */
    @NonNull
    static List<String> plainDeletes(@NonNull List<String> lines) {
        List<String> out = new java.util.ArrayList<>();
        for (String l : lines) out.add(l.trim().replaceFirst("(?i)^remove\\b", "delete"));
        return out;
    }

    @NonNull
    private static ActionResult layers(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> lines = plainDeletes(a.list("lines"));
        if (lines.isEmpty()) throw new ActionError("Give lines like \"add Sketch\".");
        List<String> deletes = JoybotHands.deletes(lines);
        if (!deletes.isEmpty()) {
            String names = JoybotHands.deleteNames(lines);
            VisLabLookFiles.askedFirst(a, "jb-layers:" + String.join("|", deletes), names, "Delete " + names
                    + "? Undo brings it back.");
        }
        for (String l : lines) {
            if (l.matches("(?i)(clear|empty)\\b.*")) {
                String which = l.replaceFirst("(?i)^\\w+\\s*", "");
                String name = which.isEmpty() ? "this layer" : which.matches("(?i)all|everything|(the )?drawing|every layer") ? "every layer" : "layer " + which;
                VisLabLookFiles.askedFirst(a, "jb-clear:" + l, name, "Empty " + name + "? Undo brings the paint back.");
            }
        }
        return run(() -> MINE.layers(() -> stacked(lines)));
    }

    /** A merge or flatten gives the drawing a new stack of layers, so the lines after it wait until it is there. All one Undo. */
    @NonNull
    private static String stacked(@NonNull List<String> lines) throws HandsException {
        StringBuilder said = new StringBuilder();
        List<String> now = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            now.add(lines.get(i));
            if (i < lines.size() - 1 && !lines.get(i).matches("(?i)(merge|flatten)\\b.*")) continue;
            try {
                said.append(said.length() == 0 ? "" : "\n").append(JoybotHands.layers(now, token()));
            } catch (HandsException e) {
                throw said.length() == 0 ? e : new HandsException(e.getMessage() + " (Done before that: " + said + ")");
            }
            now.clear();
        }
        return said.toString();
    }

    @NonNull
    private static ActionResult frames(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> lines = plainDeletes(a.list("lines"));
        if (lines.isEmpty()) throw new ActionError("Give lines like \"add copy\".");
        List<String> deletes = JoybotHands.deletes(lines);
        if (!deletes.isEmpty()) {
            String what = JoybotHands.deleteFrameName(lines);
            VisLabLookFiles.askedFirst(a, "jb-frames:" + String.join("|", deletes), what, "Delete " + what
                    + "? Undo brings it back.");
        }
        return run(() -> MINE.layers(() -> JoybotHands.frames(lines, token())));
    }

    @NonNull
    private static ActionResult brush(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        Integer color = a.color("color");
        return run(() -> JoybotHands.brush(a.str("brush"), color, a.num("size"), a.num("opacity"), token()));
    }

    @NonNull
    private static ActionResult brushKnobs(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        try {
            return ActionResult.unchanged(JoybotHands.brushKnobs(a.str("brush")));
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult tuneBrush(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> settings = a.list("settings");
        if (settings.isEmpty()) throw new ActionError("Give settings like \"Hardness 80\"; joybrush_brush_knobs lists them.");
        cc.joycreator.joybrush.android.JoybotCare.Done was = cc.joycreator.joybrush.android.JoybotCare.tuningNow(a.str("brush"));
        try {
            ActionResult r = brushMade(ctx, JoybotHands.tuneBrush(a.str("brush"), settings), "Brush trial");
            if (was != null) com.fadcam.ui.faditor.ai.joybot.his.AppUndo.did(was.noun, was::now, was::back);
            return r;
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult makeBrush(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String name = a.str("name");
        if (name == null || name.trim().isEmpty()) throw new ActionError("Give the new brush a name.");
        try {
            return brushMade(ctx, JoybotHands.makeBrush(a.str("base"), a.list("settings"), name.trim()), name.trim() + " trial");
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    /** The brush maker's answer, with its trial stroke kept in the Library so the person can see what Joybot saw. */
    @NonNull
    private static ActionResult brushMade(@NonNull AppCtx ctx, @NonNull JoybotHands.BrushMade made, @NonNull String pictureName) {
        String said = made.getSaid();
        byte[] png = made.getTrialPng();
        if (png != null) {
            try {
                com.fadcam.ui.faditor.ai.joybot.JoybotPictures.Saved saved = com.fadcam.ui.faditor.ai.joybot.JoybotPictures.saveBytes(
                        ctx.app, ctx.projectId, png, "image/png", pictureName);
                said += " The trial stroke is kept as " + saved.where() + ".";
            } catch (com.fadcam.ui.faditor.ai.joybot.JoybotPictures.Problem p) {
                said += " (The trial picture wasn't kept: " + p.getMessage() + ")";
            }
        }
        return ActionResult.changed(said, new ArrayList<>());
    }

    @NonNull
    private static ActionResult draw(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> shapes = a.list("shapes");
        if (shapes.isEmpty()) throw new ActionError("Give shapes like \"circle 50,50 20\".");
        boolean lines = Boolean.TRUE.equals(a.bool("lines"));
        return run(() -> MINE.paint(() -> JoybotHands.draw(shapes, a.str("layer"), lines, token())));
    }

    @NonNull
    private static ActionResult undo(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        Double steps = a.num("steps");
        boolean redo = Boolean.TRUE.equals(a.bool("redo"));
        int n = steps == null ? 1 : Math.max(1, (int) Math.round(steps));
        // Several presses go one by one into what is not looked at first, so they are asked about without a name.
        if (n == 1 || !redo && MINE.any()) {
            return VisLabActions.undone(redo, gate -> {
                try {
                    JoybotHands.NextStep next = JoybotHands.nextStep(redo);
                    if (next == null) return null;
                    String what = n > 1 ? null : next.words;
                    if (!gate.may(MINE.now(), n > 1 ? null : MINE.whose(redo, next.joybots), what)) return null;
                    return JoybotHands.history(!redo, n).startsWith("Nothing") ? null : what == null ? "" : what;
                } catch (HandsException e) {
                    throw new ActionError(e.getMessage());
                }
            });
        }
        try {
            String said = JoybotHands.history(!redo, n);
            return said.startsWith("Nothing") ? ActionResult.unchanged(said) : ActionResult.changed(said, new ArrayList<>());
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult guides(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> lines = a.list("lines");
        if (lines.isEmpty()) throw new ActionError("Give lines like \"symmetry\" or \"radial 8\".");
        return run(() -> MINE.unmarked(MINE.setup(() -> JoybotHands.guides(lines))));
    }

    @NonNull
    private static ActionResult paper(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> lines = a.list("lines");
        if (lines.isEmpty()) {
            try {
                return ActionResult.unchanged(JoybotHands.paperChoices());
            } catch (HandsException e) {
                throw new ActionError(e.getMessage());
            }
        }
        return run(() -> MINE.setup(() -> JoybotHands.paper(lines, token())));
    }

    @NonNull
    private static ActionResult select(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        List<String> lines = a.list("lines");
        if (lines.isEmpty()) throw new ActionError("Give lines like \"all\" then \"rotate 45\".");
        boolean deletes = !JoybotHands.deletes(lines).isEmpty();
        for (String l : lines) if (l.trim().toLowerCase(java.util.Locale.US).startsWith("remove")) deletes = true;
        if (deletes) {
            VisLabLookFiles.askedFirst(a, "jb-select-delete:" + String.join("|", lines), "the selected lines",
                    "Delete the selected lines? Undo brings them back.");
        }
        return run(() -> changes(lines) ? MINE.paint(() -> JoybotHands.select(lines, token())) : JoybotHands.select(lines, token()));
    }

    @NonNull
    private static ActionResult trace(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        boolean keep = Boolean.TRUE.equals(a.bool("keep_paint"));
        return run(() -> MINE.unmarked(MINE.paint(() -> JoybotHands.trace(a.str("region"), keep))));
    }

    @NonNull
    private static ActionResult picture(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        boolean paper = Boolean.TRUE.equals(a.bool("paper"));
        String region = a.str("region");
        JoybotHands.Picture pic;
        try {
            pic = JoybotHands.picture(region, paper);
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
        String asked = a.str("name");
        boolean part = region != null && !region.trim().isEmpty() && !region.trim().equalsIgnoreCase("all");
        String name = asked != null && !asked.trim().isEmpty() ? asked.trim() : pic.getName() + (part ? " part" : "");
        com.fadcam.ui.faditor.ai.joybot.JoybotPictures.Saved saved;
        try {
            saved = com.fadcam.ui.faditor.ai.joybot.JoybotPictures.saveBytes(ctx.app, ctx.projectId, pic.getPng(), "image/png", name);
        } catch (com.fadcam.ui.faditor.ai.joybot.JoybotPictures.Problem p) {
            throw new ActionError(p.getMessage());
        }
        String size = pic.getWidthPx() > 0 ? " " + pic.getWidthPx() + "×" + pic.getHeightPx() + " px." : "";
        return ActionResult.changed("Kept " + (part ? "that part of the drawing" : "the drawing") + " as " + saved.where()
                + (paper ? " (with its paper)." : " (see-through around the paint).") + size
                + " The drawing itself is unchanged.", new ArrayList<>());
    }

    @NonNull
    private static ActionResult placePicture(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        PictureActions.Found found = PictureActions.libraryPicture(ctx, a.str("item"), "Placing");
        String asked = a.str("layer_name");
        String name = asked != null && !asked.trim().isEmpty() ? asked.trim() : found.base();
        try {
            return ActionResult.changed(MINE.paint(() -> JoybotHands.placePicture(found.bitmap, name, a.str("place"), token())), new ArrayList<>());
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        } finally {
            found.bitmap.recycle();
        }
    }

    @NonNull
    private static ActionResult sendBoard(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String to = a.str("to");
        String where = to == null ? "studio" : to.trim().toLowerCase(java.util.Locale.US).replace(" ", "");
        if (!where.equals("studio") && !where.equals("spritelab")) {
            throw new ActionError("Send it to studio or spritelab.");
        }
        String board = a.str("board");
        return run(() -> JoybotHands.sendBoard(board, where.equals("spritelab")));
    }

    @NonNull
    private static ActionResult sendToStudio(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        return run(JoybotHands::sendToStudio);
    }

    // ------------------------------------------------------------------ helpers

    interface Hands { String go() throws HandsException; }

    @NonNull
    static ActionResult run(@NonNull Hands h) throws ActionError {
        try {
            return ActionResult.changed(h.go(), new ArrayList<>());
        } catch (HandsException e) {
            throw new ActionError(e.getMessage());
        }
    }

    /** The request this change belongs to: changes in one request merge into one Undo press. */
    @Nullable
    static String token() {
        String g = AIChatState.liveWriteRequest;
        return g == null || g.isEmpty() ? null : "joybot:" + g;
    }
}
