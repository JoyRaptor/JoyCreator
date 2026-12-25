package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.library.LibraryFilter;
import com.fadcam.ui.library.LibraryHands;
import com.fadcam.ui.library.LibraryItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The Library's things by name (R-LI1, R-LI2): rename, move, Trash, pin, gallery, tags, order, earlier copies, as the sheet
 * that opens when one is held ({@link LibraryHands}). Each has its Undo in the chat ({@link AppUndo}).
 */
final class LibraryThingActions {
    private LibraryThingActions() { }

    private static final String FAMILY = "library_things";
    private static final String ITEMS = "The things, by name or by key from list_library; one or several";
    private static final List<String> SORTS = Arrays.asList("NEWEST", "OLDEST", "NAME", "SIZE");

    /** What he asked to move to Trash, and in which request: the yes must come in a later one. */
    private static String asked = "", askedIn = "";

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("rename_library_item", "Rename something in the Library")
                .help("A project, a drawing, a TitleScreen look, a recording, an export, a picture, a sound or a document. Everything that uses a file follows.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Library › hold it › Rename")
                .text("item", true, "The thing, by name or by key from list_library")
                .text("name", true, "Its new name, without an ending like .mp4")
                .build(), LibraryThingActions::rename);
        r.add(ActionSpec.of("move_library_items", "Move files to another folder")
                .help("Files only: recordings, exports, pictures, sounds, documents. To a folder that is there already; a wrong name answers with the folders there are.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Library › hold it › Move to…")
                .param("items", Type.STRING_LIST, true, ITEMS)
                .text("folder", true, "The folder: Recordings, Exports/Shorts, or TOP for the Joy Creator folder itself")
                .build(), LibraryThingActions::move);
        r.add(ActionSpec.of("trash_library_items", "Move things to Trash")
                .help("Never the first time it comes up: say what would go and ask \"Move … to Trash?\", then stop. After their yes, call again with sure=true. They can be put back from Recently deleted, or with your Undo.")
                .wing("APP", FAMILY).effect(Effect.DESTRUCTIVE).where("Library › hold it › Move to Trash")
                .param("items", Type.STRING_LIST, true, ITEMS)
                .flag("sure", false, "true only when the person said yes to this very question")
                .build(), LibraryThingActions::trash);
        r.add(ActionSpec.of("pin_library_items", "Pin things to the Story Board, or take them off")
                .help("On the board they had open last. Files, projects, drawings, characters; not supplies such as fonts.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Library › hold it › Pin to the Story Board")
                .param("items", Type.STRING_LIST, true, ITEMS)
                .flag("on", false, "false takes them off the board (default true)")
                .build(), (ctx, a) -> {
                    boolean on = !Boolean.FALSE.equals(a.bool("on"));
                    List<LibraryItem> its = things(ctx, a);
                    return did(count(its, on ? "pin" : "unpinning"), () -> LibraryHands.pin(ctx.app, its, on));
                });
        r.add(ActionSpec.of("save_to_gallery", "Save videos to the phone's gallery")
                .help("Copies recordings and other videos into the phone's Downloads, where the gallery finds them. The originals stay. There is no Undo: the copies are deleted in the gallery.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Library › hold it › Save to gallery")
                .param("items", Type.STRING_LIST, true, ITEMS)
                .build(), (ctx, a) -> {
                    List<LibraryItem> its = things(ctx, a);
                    return words(() -> ActionResult.unchanged(LibraryHands.toGallery(ctx.app, its)));
                });
        r.add(ActionSpec.of("tag_project", "Tag a project, or take a tag off")
                .help("Their own tags, for finding projects in the Library. Only projects have them.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Library › hold a project › Tags")
                .text("item", true, "The project, by name or key")
                .param("add", Type.STRING_LIST, false, "Tags to put on")
                .param("remove", Type.STRING_LIST, false, "Tags to take off")
                .build(), (ctx, a) -> {
                    LibraryItem it = thing(ctx, a);
                    if (!a.has("add") && !a.has("remove")) throw new ActionError("Which tag? Give add or remove.");
                    return did("tag change on “" + it.name + "”", () -> LibraryHands.tag(ctx.app, it, a.list("add"), a.list("remove")));
                });
        r.add(ActionSpec.of("sort_library", "Change the Library's order")
                .help("The order the Library lists things in, from now on.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Library › the order button at the top")
                .choice("by", true, "The order", SORTS)
                .build(), (ctx, a) -> did("Library order", () -> LibraryHands.sort(ctx.app, LibraryFilter.Sort.valueOf(a.choice("by", SORTS)))));
        r.add(ActionSpec.of("earlier_copies", "List a thing's earlier copies, or bring one back")
                .help("Without copy: lists the copies that were kept, newest first, numbered. With copy: brings that one back. A project becomes that copy (what it was is kept); anything else gets it as a new thing beside it.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Library › hold it › Earlier versions")
                .text("item", true, "The thing, by name or key")
                .number("copy", false, "The number of the copy to bring back", 1.0, 200.0)
                .build(), LibraryThingActions::copies);
    }

    // ── the things ──

    private static LibraryItem thing(AppCtx ctx, Args a) throws ActionError {
        return notOpen(ctx, LibraryActions.find(ctx.app, LibraryActions.readLibrary(ctx.app), a.str("item").trim()));
    }

    private static List<LibraryItem> things(AppCtx ctx, Args a) throws ActionError {
        List<LibraryItem> all = LibraryActions.readLibrary(ctx.app), its = new ArrayList<>();
        for (String ref : a.list("items")) {
            LibraryItem it = notOpen(ctx, LibraryActions.find(ctx.app, all, ref.trim()));
            if (!its.contains(it)) its.add(it);
        }
        if (its.isEmpty()) throw new ActionError("Which things? Give their names, or their keys from list_library.");
        return its;
    }

    /** The project that is open would be written over by the open editor. */
    private static LibraryItem notOpen(AppCtx ctx, LibraryItem it) throws ActionError {
        if (it.projectId != null && it.projectId.equals(ctx.projectId)) {
            throw new ActionError("“" + it.name + "” is the project we're in now. Close it first (its name changes here with set_project_options).");
        }
        return it;
    }

    /** "move of “Beach”", "move of 3 things". */
    private static String count(List<LibraryItem> its, String what) {
        return what + " of " + (its.size() == 1 ? "“" + its.get(0).name + "”" : its.size() + " things");
    }

    private interface Doing { LibraryHands.Did go() throws Exception; }

    private interface Saying { ActionResult go() throws Exception; }

    private static ActionResult did(String noun, Doing d) throws ActionError {
        return words(() -> {
            LibraryHands.Did r = d.go();
            if (r.back != null) AppUndo.did(noun, r.now, r.back);
            return ActionResult.changed(r.said, new ArrayList<>());
        });
    }

    private static ActionResult words(Saying s) throws ActionError {
        try {
            return s.go();
        } catch (ActionError e) {
            throw e;
        } catch (LibraryHands.Cannot e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "The Library couldn't do that."));
        } catch (Exception e) {
            com.fadcam.FLog.w("LibraryThings", "not done", e);
            throw new ActionError("The Library couldn't do that.");
        }
    }

    // ── each ──

    private static ActionResult rename(AppCtx ctx, Args a) throws ActionError {
        LibraryItem it = thing(ctx, a);
        String name = a.str("name").trim();
        if (name.isEmpty()) throw new ActionError("What should it be called?");
        if (name.equals(it.name)) throw new ActionError("It is called “" + name + "” already.");
        return did("new name for “" + it.name + "”", () -> LibraryHands.rename(ctx.app, it, name));
    }

    private static ActionResult move(AppCtx ctx, Args a) throws ActionError {
        List<LibraryItem> its = things(ctx, a);
        return words(() -> {
            String dir = folder(ctx, LibraryHands.folders(ctx.app, its.get(0)), a.str("folder").trim());
            return did(count(its, "move"), () -> LibraryHands.move(ctx.app, its, dir));
        });
    }

    /** The whole path, else the folder's own name when only one is called that. */
    static String folder(AppCtx ctx, List<String> dirs, String ref) throws ActionError {
        String want = ref.replace(" › ", "/").replace('\\', '/').replaceAll("^/+|/+$", "").toLowerCase(Locale.ROOT);
        if (want.isEmpty() || want.equals("top") || want.equalsIgnoreCase(LibraryHands.readable(ctx.app, ""))) return "";
        List<String> same = new ArrayList<>();
        for (String d : dirs) {
            String l = d.toLowerCase(Locale.ROOT);
            if (l.equals(want)) return d;
            if (l.endsWith("/" + want)) same.add(d);
        }
        if (same.size() == 1) return same.get(0);
        StringBuilder b = new StringBuilder();
        for (String d : same.isEmpty() ? dirs : same) if (b.length() < 900) b.append(b.length() == 0 ? "" : ", ").append(LibraryHands.readable(ctx.app, d));
        throw new ActionError((same.isEmpty() ? "There's no folder “" + ref + "”. There are: " : "Which one? ") + b + ".");
    }

    /** Goes on only with the person's yes to this very question, in a later message; else he is told to ask it. */
    static synchronized void sure(Args a, String what, String question) throws ActionError {
        String now = AIChatState.liveWriteRequest == null ? "" : AIChatState.liveWriteRequest;
        boolean yes = Boolean.TRUE.equals(a.bool("sure")) && (asked.equals(what) && !askedIn.equals(now) || PersonSaid.yesTo("trash"));
        if (!yes) {
            asked = what;
            askedIn = now;
            throw new ActionError("Waiting for your yes.\nNot done: ask them exactly this and stop: \"" + question + "\""
                    + " Call again with sure=true only if they say yes.");
        }
        asked = "";
    }

    private static ActionResult trash(AppCtx ctx, Args a) throws ActionError {
        List<LibraryItem> its = things(ctx, a);
        StringBuilder keys = new StringBuilder(), names = new StringBuilder();
        for (int i = 0; i < its.size(); i++) {
            keys.append(its.get(i).key).append('\n');
            if (i < 8) names.append(i == 0 ? "" : ", ").append("“").append(its.get(i).name).append("”");
        }
        if (its.size() > 8) names.append(" and ").append(its.size() - 8).append(" more");
        sure(a, keys.toString(), "Move " + names + " to Trash?");
        return did(count(its, "move to Trash"), () -> LibraryHands.trash(ctx.app, its));
    }

    private static ActionResult copies(AppCtx ctx, Args a) throws ActionError {
        LibraryItem it = thing(ctx, a);
        return words(() -> {
            List<LibraryHands.Copy> l = LibraryHands.copies(ctx.app, it);
            if (l.isEmpty()) return ActionResult.unchanged("No earlier copies of “" + it.name + "” were kept.");
            Long n = a.whole("copy");
            if (n == null) {
                StringBuilder b = new StringBuilder("Earlier copies of “" + it.name + "”, newest first:");
                for (int i = 0; i < l.size(); i++) b.append('\n').append(i + 1).append(". ").append(l.get(i).when());
                return ActionResult.unchanged(b.toString());
            }
            if (n < 1 || n > l.size()) throw new ActionError("There are " + l.size() + " copies of “" + it.name + "”.");
            return did("earlier copy of “" + it.name + "”", () -> LibraryHands.bringBack(ctx.app, it, l.get((int) (n - 1))));
        });
    }
}
