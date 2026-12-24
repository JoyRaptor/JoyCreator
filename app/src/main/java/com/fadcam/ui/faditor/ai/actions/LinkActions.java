package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.links.LinkNames;
import com.fadcam.ui.faditor.links.StudioLinks;

import java.util.Collections;
import java.util.List;

/**
 * Linking by name (NAME-2): "make the hat follow Bob's left hand". Everything is asked of {@link StudioLinks}, the same call
 * the Studio's own Link list uses; it finds what the words mean and says what it did.
 */
final class LinkActions {
    private LinkActions() { }

    /** The argument that names the one followed. */
    static final String LEADER = "follows";
    private static final String FAMILY = "organise";
    private static final String WHERE = "Studio › pick a layer › Link";
    private static final String WHICH = ": its id, or what it is called (\"hat\", \"Bob's left hand\")";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("list_links", "See what can follow what, by name")
                .help("Every picture, title, sprite and visualizer with its name and id, the pins on it (a puppet's hand, a bend's"
                        + " points) with theirs, and what each one follows now.")
                .wing("STUDIO", FAMILY).effect(Effect.READ).where(WHERE)
                .build(), LinkActions::list);
        r.add(ActionSpec.of("link_things", "Make one thing follow another")
                .help("From now on this one moves with the other: an object, or one pin of it. Nothing jumps:"
                        + " it stays where it is until the other moves. If a name fits several things the error lists them;"
                        + " ask the person which, never guess.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where(WHERE)
                .text("thing", true, "What should follow" + WHICH)
                .text(LEADER, true, "What it should follow" + WHICH)
                .build(), LinkActions::link);
        r.add(ActionSpec.of("unlink_thing", "Stop something following")
                .help("It lets go of what it follows and stays where it is.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where(WHERE)
                .text("thing", true, "What should let go" + WHICH)
                .build(), LinkActions::unlink);
        r.add(ActionSpec.of("name_pin", "Name a pin")
                .help("Give one pin of a puppet or a bend a name (\"left hand\"), so it can be found and linked by it.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › pick a picture › Puppet › the pin's name")
                .text("pin", true, "Which pin: its id, or what it is called (\"Bob's pin 2\")")
                .text("name", true, "Its new name")
                .build(), LinkActions::namePin);
    }

    @NonNull
    private static ActionResult list(@NonNull StudioCtx ctx, @NonNull Args a) {
        StudioLinks links = StudioLinks.of(ctx.app, ctx.project);
        StringBuilder b = new StringBuilder();
        for (LinkNames.Entry e : links.list()) {
            b.append(b.length() == 0 ? "" : "\n").append(e.label).append(" (").append(e.kind).append(", ").append(e.id).append(')');
            LinkNames.Entry f = links.byId(e.follows);
            if (f != null) b.append(" follows ").append(f.label);
            for (LinkNames.Entry p : e.pins) b.append("\n  ").append(p.label).append(" (pin, ").append(p.id).append(')');
        }
        return ActionResult.unchanged(b.length() == 0 ? "There is nothing that can follow anything yet: no pictures, titles or sprites." : b.toString());
    }

    @NonNull
    private static ActionResult link(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        StudioLinks links = StudioLinks.of(ctx.app, ctx.project);
        LinkNames.Entry child = one(links, a.str("thing")), parent = one(links, a.str(LEADER));
        if (child.owner != null) throw new ActionError("A pin can't follow something: it moves with " + child.owner.label + ". Link " + child.owner.label + " instead.");
        unlocked(ctx, child);
        return done(links.link(child.id, parent.id), "link", null, child.id);
    }

    @NonNull
    private static ActionResult unlink(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        StudioLinks links = StudioLinks.of(ctx.app, ctx.project);
        LinkNames.Entry child = one(links, a.str("thing"));
        unlocked(ctx, child);
        return done(links.unlink(child.id), "unlink", null, child.id);
    }

    @NonNull
    private static ActionResult namePin(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        StudioLinks links = StudioLinks.of(ctx.app, ctx.project);
        LinkNames.Entry pin = one(links, a.str("pin"));
        if (pin.owner == null) throw new ActionError(pin.label + " is not a pin. Use rename_item for a whole object.");
        unlocked(ctx, pin.owner);
        return done(links.namePin(pin.id, a.str("name")), "new name", pin.label, pin.owner.id);
    }

    private static ActionResult done(StudioLinks.Done d, String noun, String name, String id) throws ActionError {
        if (!d.ok) throw new ActionError(d.said.endsWith(".") ? d.said : d.said + ".");
        HisLog.words(noun, name != null ? name : d.undo == null ? "" : d.undo, id);
        return ActionResult.changed(d.said + ".", Collections.singletonList(id));
    }

    private static void unlocked(StudioCtx ctx, LinkNames.Entry e) throws ActionError {
        String locked = ItemLocks.lockedName(ctx.project.getTimeline(), e.id);
        if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
    }

    /** The one thing these words mean; anything else is said in words a person can answer. */
    @NonNull
    private static LinkNames.Entry one(@NonNull StudioLinks links, String said) throws ActionError {
        List<LinkNames.Entry> found = links.find(said);
        if (found.size() == 1) return found.get(0);
        if (found.isEmpty()) throw new ActionError("Nothing here is called “" + said + "”. There is: " + names(links.list()) + ".");
        throw new ActionError("“" + said + "” could be " + names(found) + ". Which one?");
    }

    private static String names(List<LinkNames.Entry> l) {
        StringBuilder b = new StringBuilder();
        int n = Math.min(12, l.size());
        for (int i = 0; i < n; i++) b.append(i == 0 ? "" : i == n - 1 ? " or " : ", ").append(l.get(i).label);
        return n == 0 ? "nothing yet" : b.toString();
    }
}
