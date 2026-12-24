package com.fadcam.vislab.room;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.motion.Motion;
import com.fadcam.vislab.model.VisScene;

import java.util.List;
import java.util.function.Consumer;

/**
 * Every VisLab look as a tappable row, for pickers outside the room (W1-P042: the screen
 * recorder's visualiser). Each row is the look's name, its family and its five colours: the same
 * preview as the room's look strip, so a look reads the same wherever it is picked. The chosen
 * row wears the house ON state, solid cyan with its words punched out.
 *
 * <p>The person's own looks are read in the background; rows are added once they are in.</p>
 */
public final class LookTiles {
    private LookTiles() {}

    /** Add a row per look to {@code into} (main thread), now or once the looks are read. */
    public static void fill(@NonNull LinearLayout into, @Nullable String currentId,
                            @NonNull Consumer<String> onPick) {
        Context c = into.getContext();
        VisLabSession s = VisLabSession.get(c);
        s.whenLoaded(() -> {
            if (!into.isAttachedToWindow() && into.getParent() == null) return;
            List<String> ids = s.lookIds();
            List<String> names = s.lookNames();
            for (int i = 0; i < ids.size(); i++) {
                String id = ids.get(i);
                String json = s.lookJson(id);
                VisScene scene = null;
                try {
                    if (json != null) scene = VisScene.parse(json);
                } catch (RuntimeException ignored) {
                    // a look that will not read is not offered
                }
                if (scene == null) continue;
                String name = i < names.size() ? names.get(i) : scene.name();
                into.addView(row(c, id, name, scene, id.equals(currentId), onPick));
            }
        });
    }

    @NonNull
    private static View row(@NonNull Context c, @NonNull String id, @NonNull String name,
                            @NonNull VisScene scene, boolean on, @NonNull Consumer<String> onPick) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.START);
        int pad = Ui.dp(c, 10);
        card.setPadding(pad, Ui.dp(c, 8), pad, Ui.dp(c, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 6);
        card.setLayoutParams(lp);
        card.setBackground(Ui.round(on ? Studio.ARMED : (0xA6 << 24 | (Studio.RAISED & 0xFFFFFF)), Ui.dp(c, 12)));
        TextView nm = Ui.text(c, name, 13f, on ? Studio.GROUND : Studio.INK, true, 650);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.WordFit.bigWhenItFits(nm, 13f);
        card.addView(nm);
        TextView fam = Ui.text(c, scene.family(), 10.5f, on ? Studio.GROUND : Studio.INK_FAINT, false, 400);
        fam.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 6));
        card.addView(fam);
        card.addView(LookStrip.swatch(c, scene.palette()));
        Ui.label(card, name + ". " + scene.description());
        card.setOnClickListener(v -> {
            Motion.press(v);
            onPick.accept(id);
        });
        return card;
    }
}
