package com.fadcam.looks;

import android.app.Activity;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TextLookShelf;
import cc.joycreator.textlab.TitleLook;

/**
 * STATE walk (STU-TITLEDRAFT): changes to a Studio title's look that were not used yet are offered when the title is opened
 * in TitleScreen again; used and saved, or let go, they are not. Android ending the app is stood in for by the room closed
 * without an answer, its changes still unsaved. Only what the code before it has too is named, so it runs there and must fail.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTitleScreenDraftTest {
    private static final String KNOB = "bevel";

    private static void until(String what, long ms, java.util.function.BooleanSupplier is) {
        long end = SystemClock.uptimeMillis() + ms;
        while (!is.getAsBoolean()) {
            if (SystemClock.uptimeMillis() > end) throw new AssertionError("NOT TRIED: " + what);
            Look.sleep(200);
        }
    }

    private static boolean onScreen(Object v) {
        boolean[] is = {false};
        Look.main(() -> is[0] = v != null);
        return is[0];
    }

    private static TextLabActivity room(StateWalkMaskHand h, TextOverlayItem o) {
        Object host = Look.call(h.a, "textLookHost", o);
        Look.main(() -> ((cc.joycreator.textlab.TextLookRow.Host) host).openInTextLab(() -> { }));
        until("the room did not open", 60_000, () -> Look.resumed() instanceof TextLabActivity);
        TextLabActivity a = (TextLabActivity) Look.resumed();
        until("no look in the room", 30_000, () -> onScreen(Look.get(a, "look")));
        Look.sleep(2500);
        return a;
    }

    private static View says(String s) { return Look.first(v -> v.isShown() && Look.says(v, s, false)); }

    private static boolean offered() { return Look.first(v -> v.isShown() && Look.says(v, Look.app().getString(R.string.textlab_draft_bring), true)) != null; }

    private static void answer(int s) {
        View b = Look.first(v -> v.isShown() && Look.says(v, Look.app().getString(s), true));   // whole: the question holds the same words
        if (b == null) throw new AssertionError("no button \"" + Look.app().getString(s) + "\"");
        Look.main(() -> { for (View v = b; v != null; v = (View) v.getParent()) if (v.performClick() || !(v.getParent() instanceof View)) return; });
        Look.sleep(1500);
    }

    private static void turn(TextLabActivity a, double to) {
        Look.main(() -> {
            a.beginChange("TEST slider");
            a.knob(KNOB, to);
            a.settled();
        });
        Look.sleep(6000);   // the room keeps changes a few seconds after the last one
    }

    private static void ended(StateWalkMaskHand h, Activity a) {
        Look.main(a::finish);
        until("Studio did not come back", 60_000, () -> Look.resumed() == h.a);
        Look.sleep(2500);
    }

    private static double inRoom(TextLabActivity a) {
        try {
            return new JSONObject(String.valueOf(Look.get(a, "look"))).getJSONObject("p").optDouble(KNOB, -1);
        } catch (Exception e) {
            return -1;
        }
    }

    private static double inTitle(TextOverlayItem o) {
        TitleLook t = o.getTextLook();
        try {
            return t.knobs.has(KNOB) ? t.knobs.get(KNOB).getAsDouble() : t.look.getAsJsonObject("p").get(KNOB).getAsDouble();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static void near(String what, double is, double want) {
        if (Math.abs(is - want) > 1e-6) throw new AssertionError(what + " is " + is + ", not " + want);
    }

    @Test public void changesNotUsedAreOffered() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-draft")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title draft", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            JSONObject look = null;
            for (TextLookShelf.Item it : TextLookShelf.builtIn(Look.app())) if (it.look.has("p") && look == null) look = it.look;
            TitleLook wears = TitleLook.of("builtin:" + look.optString("id"), look.optString("name"), look.toString());
            Look.main(() -> o.setTextLook(wears));
            Look.call(h.a, "scheduleAutoSave");
            Look.sleep(3000);
            double was = inTitle(o);

            TextLabActivity a = room(h, o);
            h.look.step("1-nothing-to-offer", () -> { if (offered()) throw new AssertionError("something is offered for a title never changed there"); });
            turn(a, 0.37);
            ended(h, a);
            h.look.step("2-title-as-it-was", () -> near("the title", inTitle(o), was));

            TextLabActivity b = room(h, o);
            h.look.shot("3-offered");
            h.look.step("3-offered", () -> { if (!offered()) throw new AssertionError("the changes are gone: nothing is offered"); });
            h.look.step("3-only-offered", () -> near("the room before an answer", inRoom(b), was));
            h.look.step("4-brought-back", () -> {
                answer(R.string.textlab_draft_bring);
                near("the room", inRoom(b), 0.37);
                near("the title before Use", inTitle(o), was);
            });
            h.look.shot("4-brought-back");
            h.look.step("5-used", () -> {
                Look.call(b, "useOnTitle");
                until("Studio did not come back", 60_000, () -> Look.resumed() == h.a);
                near("the title", inTitle(o), 0.37);
            });
            if (Look.resumed() != h.a) ended(h, b);
            Look.sleep(5000);

            TextLabActivity c = room(h, o);
            h.look.step("6-used-and-saved-not-offered", () -> { if (offered()) throw new AssertionError("offered although the title has them"); });
            turn(c, 0.81);
            ended(h, c);
            Look.main(() -> o.setText("Wide river"));
            Look.call(h.a, "scheduleAutoSave");
            Look.sleep(3000);

            TextLabActivity d = room(h, o);
            h.look.shot("7-title-changed-since");
            h.look.step("7-title-changed-since", () -> {
                if (!offered()) throw new AssertionError("the changes are gone: nothing is offered");
                int id = Look.app().getResources().getIdentifier("textlab_draft_title_changed", "string", Look.app().getPackageName());
                if (id == 0 || says(Look.app().getString(id)) == null) throw new AssertionError("it does not say that the title has changed");
            });
            h.look.step("8-let-go", () -> answer(R.string.textlab_draft_let_go));
            ended(h, d);
            TextLabActivity e = room(h, o);
            h.look.step("9-let-go-not-offered", () -> { if (offered()) throw new AssertionError("offered again after Let them go"); });
            ended(h, e);
            h.end();
        }
    }
}
