package com.fadcam.ui.faditor.ai.actions;

import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.JoybotFiles;
import com.fadcam.ui.faditor.ai.joybot.JoybotPictures;
import com.fadcam.ui.library.LibraryItem;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * W1-P071: Joybot hands the person files and takes theirs in. save_file keeps text the AI wrote (an SVG logo, lyrics,
 * subtitles) as a real file in the Joy Creator folder; read_file reads a text file from the Library (one the person shared
 * into the chat, a script, a subtitle file); share_item opens the phone's share sheet for any Library item (a picture,
 * a sound, an export), so the person sends it where they like. Pictures, sound and video the person shares into the chat
 * arrive through the chat's attach button (ChatPane).
 */
final class FileActions {
    private FileActions() { }

    private static final String FAMILY = "files";
    /** The most an AI may write in one file. */
    private static final int MAX_WRITE = 200_000;

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("save_file", "Keep text you wrote as a file")
                .help("Keeps text you wrote as a real file in the person's Joy Creator folder (the Library), beside the project:"
                        + " an SVG logo, song lyrics, a subtitle file (srt / vtt), a shot list, JSON, a web page. name: a readable"
                        + " name without the ending. ending: one of " + String.join(", ", JoybotFiles.TEXT_ENDINGS) + "."
                        + " Then share_item can send it, and an SVG or subtitle file can be used in the rooms. Pictures go"
                        + " through the picture tools, not this.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Library")
                .text("name", true, "A readable name, without the ending")
                .text("ending", true, "txt, md, svg, json, csv, srt, vtt, html, …")
                .text("text", true, "The file's whole text")
                .build(), FileActions::saveFile);

        r.add(ActionSpec.of("read_file", "Read a text file from the Library")
                .help("Reads a text file from the Library (txt, md, svg, json, csv, srt, vtt, html, …), up to "
                        + JoybotFiles.MAX_TEXT + " characters: a file the person shared into the chat, a script or a"
                        + " subtitle file. item: its name or key from list_library. Pictures are seen, not read: ask the person"
                        + " to attach one.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Library")
                .text("item", true, "The file's name, or its key from list_library")
                .build(), FileActions::readFile);

        r.add(ActionSpec.of("share_item", "Share a Library item")
                .help("Opens the phone's share sheet for one Library item (a picture, a sound, a video, an export, a file you"
                        + " saved with save_file), so the person picks where it goes: a message, email, another app. Nothing is"
                        + " sent until they choose. item: its name or key from list_library.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Library › an item › Share")
                .text("item", true, "The item's name, or its key from list_library")
                .build(), FileActions::share);
    }

    @NonNull
    private static ActionResult saveFile(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String name = a.str("name"), text = a.str("text");
        String ending = a.str("ending") == null ? "" : a.str("ending").trim().toLowerCase(Locale.US).replaceFirst("^\\.", "");
        if (name == null || name.trim().isEmpty()) throw new ActionError("Give the file a name.");
        if (text == null || text.isEmpty()) throw new ActionError("There is no text to keep.");
        if (!JoybotFiles.isTextEnding(ending)) {
            throw new ActionError("I can keep text files ending in " + String.join(", ", JoybotFiles.TEXT_ENDINGS) + "; not “" + ending + "”.");
        }
        if (text.length() > MAX_WRITE) throw new ActionError("That is too long for one file; split it into parts.");
        String base = JoybotFiles.endingOf(name).equals(ending) ? JoybotFiles.baseOf(name.trim()) : name.trim();
        JoybotPictures.Saved saved;
        try {
            saved = JoybotFiles.keep(ctx.app, ctx.projectId, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)),
                    base, ending, "file");
        } catch (JoybotPictures.Problem p) {
            throw new ActionError(p.getMessage());
        }
        return ActionResult.changed("Kept it as " + saved.where() + " (" + text.length() + " characters). share_item can send it.",
                new ArrayList<>());
    }

    @NonNull
    private static LibraryItem find(@NonNull AppCtx ctx, String ref) throws ActionError {
        if (ref == null || ref.trim().isEmpty()) throw new ActionError("Which one? Give its name or its key from list_library.");
        List<LibraryItem> all = LibraryActions.readLibrary(ctx.app);
        LibraryItem it = LibraryActions.find(ctx.app, all, ref.trim());
        if (it.uri == null || it.uri.isEmpty()) throw new ActionError("“" + it.name + "” isn't a file I can open.");
        return it;
    }

    @NonNull
    private static ActionResult readFile(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        LibraryItem it = find(ctx, a.str("item"));
        String ending = JoybotFiles.endingOf(it.fileName != null ? it.fileName : it.name);
        if (!JoybotFiles.isTextEnding(ending)) {
            throw new ActionError("“" + it.name + "” isn't a text file (" + (ending.isEmpty() ? "no ending" : ending)
                    + "). I can read " + String.join(", ", JoybotFiles.TEXT_ENDINGS) + ".");
        }
        JoybotFiles.Text t;
        try {
            t = JoybotFiles.readText(ctx.app, Uri.parse(it.uri));
        } catch (java.io.IOException e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't read “" + it.name + "”", e));
        }
        return ActionResult.unchanged("“" + it.name + "”" + (t.cut ? " (the first " + JoybotFiles.MAX_TEXT + " characters)" : "")
                + ":\n" + t.words);
    }

    @NonNull
    private static ActionResult share(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        LibraryItem it = find(ctx, a.str("item"));
        // The same share as the card's: a recording kept by its path could not be handed over at all, and a file that
        // had gone, or was empty, was offered to every app all the same.
        int[] whyNot = {0};
        Intent send = com.fadcam.ui.library.LibraryVideoActions.toSend(ctx.app, it, whyNot);
        if (send == null) throw new ActionError("“" + it.name + "”: " + ctx.app.getString(whyNot[0]));
        Intent chooser = Intent.createChooser(send, it.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            ctx.app.startActivity(chooser);
        } catch (Exception e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("The share sheet wouldn't open", e));
        }
        return ActionResult.unchanged("Opened the share sheet for “" + it.name + "”; nothing is sent until the person picks where.");
    }
}
