package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.roomsend.RoomSend;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A room's work sent into a Studio project by Joybot: the same landing as the room's own button, with its way back. */
final class SentToStudio {
    private SentToStudio() { }

    @NonNull
    static ActionResult go(@NonNull AppCtx ctx, @NonNull String ref, @NonNull String newName, @NonNull String what, @NonNull RoomSend.Land land) throws ActionError {
        ProjectStorage storage = new ProjectStorage(ctx.app);
        String id = project(storage, ref.trim());
        if (id != null && id.equals(ctx.projectId)) throw new ActionError("That is the project we're in now: use add_vislab_look or add_textlab_title here.");
        RoomSend.Sent sent;
        try {
            sent = RoomSend.land(ctx.app, id, newName, land);
        } catch (Exception e) {
            com.fadcam.FLog.w("SentToStudio", "not sent", e);
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "It couldn't be sent to Studio."));
        }
        File file = new File(storage.projectDir(sent.project), "project.json");
        AppUndo.did(what + " in “" + sent.name + "”", () -> file.length() + "@" + file.lastModified(), () -> {
            FaditorProject before = sent.before;
            if (before == null ? !storage.delete(sent.project) : !storage.save(before)) throw new IllegalStateException("The project couldn't be put back.");
            return before == null ? "The project “" + sent.name + "” is gone again." : "“" + sent.name + "” is as it was.";
        });
        return ActionResult.changed("The " + what + " is in " + (sent.before == null ? "a new project, “" : "“") + sent.name + "”.", new ArrayList<>());
    }

    /** Null for a new one. */
    private static String project(ProjectStorage storage, String ref) throws ActionError {
        String want = ref.toLowerCase(Locale.ROOT);
        if (want.matches("(a )?new( one| project)?")) return null;
        List<String> ids = new ArrayList<>(), names = new ArrayList<>();
        for (int pass = 0; pass < 2 && ids.isEmpty(); pass++) {
            for (ProjectStorage.ProjectSummary p : storage.listProjects()) {
                String n = p.name.toLowerCase(Locale.ROOT);
                if (pass == 0 ? !(n.equals(want) || p.id.equals(ref)) : want.isEmpty() || !n.contains(want)) continue;
                ids.add(p.id);
                names.add("“" + p.name + "”");
            }
        }
        if (ids.size() == 1) return ids.get(0);
        throw new ActionError(ids.isEmpty() ? "There's no project called “" + ref + "”. Say \"new\" for a new one (list_library shows what there is)."
                : "Which one? " + String.join(", ", names) + (names.size() > 1 && names.get(0).equalsIgnoreCase(names.get(1)) ? " have the same name: give the id from list_library." : "."));
    }
}
