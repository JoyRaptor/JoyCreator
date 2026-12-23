package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;

import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.fadcam.R;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** The fingers on a page of "see it while you set it" (LivePage). */
final class PageTouch {

    private PageTouch() { }

    static void open(int id) {
        View v = byId(id);
        if (main(v::isSelected)) return;
        main(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(400);
        tap(v);
        until(name(id) + " opens", 4000, v::isSelected);
        sleep(500);
    }

    /** The choices now laid out. */
    static List<TextView> chips() {
        return main(() -> {
            List<TextView> out = new ArrayList<>();
            gather((View) byId(R.id.livepage_stage).getParent().getParent(), out);
            return out;
        });
    }

    private static void gather(View v, List<TextView> out) {
        if (!(v instanceof ViewGroup) || !v.isShown()) return;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            if (g instanceof com.google.android.material.chip.ChipGroup) out.add((TextView) g.getChildAt(i));
            else gather(g.getChildAt(i), out);
        }
    }

    static List<String> words() {
        List<String> out = new ArrayList<>();
        for (TextView t : chips()) out.add(t.getText().toString());
        return out;
    }

    static void chip(String word) {
        for (TextView t : chips()) {
            if (!word.contentEquals(t.getText())) continue;
            main(() -> t.requestRectangleOnScreen(new android.graphics.Rect(0, 0, t.getWidth(), t.getHeight()), true));
            sleep(300);
            tap(t);
            sleep(500);
            return;
        }
        throw new AssertionError("no choice " + word + " in " + words());
    }

    static void save(File files, String name, Bitmap b) throws Exception {
        File dir = new File(files, "avatar-emu/hover");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    static String name(int id) {
        return HoverRig.ins().getTargetContext().getResources().getResourceEntryName(id);
    }
}
