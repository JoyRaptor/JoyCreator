package com.fadcam.ui.faditor.ai.actions;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.AroundPerson;
import com.fadcam.ui.faditor.ai.joybot.JoybotPictures;
import com.fadcam.ui.faditor.ai.joybot.PeopleFinder;
import com.fadcam.ui.faditor.ai.joybot.PersonCut;
import com.fadcam.ui.faditor.ai.joybot.SvgPicture;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * P110 (owner: "Here's my family, here's my mom: find her, cut her out and draw hearts and stars around her"). Finds the people
 * in a photo on the phone, cuts one out and draws round them. Everything it makes is a NEW picture the photo's own size, so the
 * photo, the person and the hearts lie exactly on each other as layers; the photo is never touched.
 */
final class PersonActions {
    private PersonActions() { }

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("cut_out_person", "Cut a person out of a photo")
                .help("Finds the people in a Library photo (on the phone, nothing is sent), cuts one out of any background and keeps"
                        + " them as a NEW see-through PNG; the photo stays. who: a place, not a name: \"left\", \"middle\","
                        + " \"right\", \"2\" (counted from the left), \"tallest\", \"biggest\" or \"everyone\". With several people"
                        + " and no who it changes nothing and tells who stands where: if the person said a name or \"my mom\" and"
                        + " you can't see which one that is, ASK which one. around: \"hearts\", \"stars\" or \"hearts and stars\""
                        + " also draws those round them as a second see-through picture. All pictures have the photo's size, so to"
                        + " put it together in a drawing: joybrush_place_picture the photo, then the cut-out, then the hearts, each"
                        + " with place=all; each is its own layer.")
                .wing("APP", "pictures").effect(Effect.EDIT)
                .where("Library › a picture")
                .text("item", true, "The photo's name, or its key from list_library")
                .text("who", false, "left, middle, right, a number from the left, tallest, biggest or everyone")
                .text("around", false, "hearts, stars, or hearts and stars")
                .color("color", false, "#RRGGBB for the hearts and stars (default: pinks and golds)")
                .build(), PersonActions::cutOut);
    }

    @NonNull
    private static ActionResult cutOut(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String around = a.str("around") == null ? "" : a.str("around").toLowerCase(Locale.ROOT).trim();
        boolean hearts = around.contains("heart"), stars = around.contains("star");
        if (!around.isEmpty() && !hearts && !stars) {
            throw new ActionError("Around someone I can draw hearts, stars, or hearts and stars.");
        }
        PictureActions.Found found = PictureActions.libraryPicture(ctx, a.str("item"), "People are cut out of pictures: these");
        Bitmap photo = found.bitmap;
        int w = photo.getWidth(), h = photo.getHeight();
        List<PersonCut.Person> people;
        try {
            people = PeopleFinder.find(ctx.app, photo);
        } catch (PeopleFinder.Problem p) {
            throw new ActionError("Finding people doesn't work on this phone.");
        }
        if (people.isEmpty()) {
            throw new ActionError("I can't find anyone in “" + found.item.name + "”. It works best when most of the body shows."
                    + " On a plain background, cut_out_picture takes the background away instead.");
        }
        int pick = PersonCut.pick(a.str("who"), people);
        if (pick == PersonCut.UNCLEAR) {
            return ActionResult.unchanged("There " + (people.size() == 1 ? "is 1 person" : "are " + people.size() + " people") + " in “"
                    + found.item.name + "”, counted from the left: " + PersonCut.describe(people)
                    + ". Nothing is cut yet: say which one (who), or everyone.");
        }
        boolean one = people.size() == 1, everyone = pick == PersonCut.EVERYONE;
        PersonCut.Person who = everyone ? PersonCut.together(people) : people.get(pick);
        int[] px = new int[w * h];
        photo.getPixels(px, 0, w, 0, 0, w, h);
        photo.recycle();
        int[] cut = PersonCut.cut(px, w, h, who, everyone ? Collections.emptyList() : people);
        String name = one ? "person" : everyone ? "people" : "person " + (pick + 1);
        JoybotPictures.Saved saved = keep(ctx, Bitmap.createBitmap(cut, w, h, Bitmap.Config.ARGB_8888),
                found.base() + " " + name + " cut out");
        String said = "Cut out " + (one ? "the person" : everyone ? "all " + people.size() + " people"
                : "person " + (pick + 1) + " from the left, of " + people.size()) + ". Kept as " + saved.where()
                + "; the photo is unchanged.";
        if (hearts || stars) said += " " + round(ctx, found, who, everyone ? Collections.emptyList() : people, w, h,
                hearts, stars, a.color("color"), name);
        return ActionResult.changed(said + " " + w + "×" + h + " px, the photo's own shape.", new ArrayList<>());
    }

    @NonNull
    private static String round(@NonNull AppCtx ctx, @NonNull PictureActions.Found found, @NonNull PersonCut.Person who,
                                @NonNull List<PersonCut.Person> people, int w, int h,
                                boolean hearts, boolean stars, @Nullable Integer colour, @NonNull String name) throws ActionError {
        List<AroundPerson.Mark> marks = AroundPerson.place(who, people, w, h, hearts, stars, colour);
        if (marks.isEmpty()) return "There is no room round them for anything else: they fill the photo.";
        Bitmap drawn;
        try {
            drawn = SvgPicture.render(AroundPerson.svg(marks, w, h), Math.max(w, h)).bitmap;
        } catch (SvgPicture.Problem p) {
            throw new ActionError(p.getMessage());
        }
        String what = hearts && stars ? "hearts and stars" : hearts ? "hearts" : "stars";
        return "The " + marks.size() + " " + what + " round them are their own see-through picture, "
                + keep(ctx, drawn, found.base() + " " + name + " " + what).where() + ".";
    }

    @NonNull
    private static JoybotPictures.Saved keep(@NonNull AppCtx ctx, @NonNull Bitmap b, @NonNull String name) throws ActionError {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        b.recycle();
        try {
            return JoybotPictures.saveBytes(ctx.app, ctx.projectId, bytes.toByteArray(), "image/png", name);
        } catch (JoybotPictures.Problem p) {
            throw new ActionError(p.getMessage());
        }
    }
}
