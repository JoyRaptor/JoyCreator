import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.ai.joybot.his.UndoNoun;

import java.util.List;

/** Joybot's Undo for what he changes outside a project: once, by name, and never over something the person did since. */
final class AppUndoE2E {
    private AppUndoE2E() { }

    static void all() {
        AppUndo.takeWaiting();
        String[] compass = {"on"};
        AppUndo.did("compass", () -> compass[0], () -> { compass[0] = "off"; return "The compass is off again."; });
        List<AppUndo.Change> l = AppUndo.takeWaiting();
        EffectsE2E.check("shown once", l.size() == 1 && AppUndo.takeWaiting().isEmpty(), "" + l.size());
        AppUndo.Said s = l.get(0).undo();
        EffectsE2E.check("taken back", s.back && compass[0].equals("off") && s.words.equals("The compass is off again."), s.words);
        compass[0] = "on";
        s = l.get(0).undo();
        EffectsE2E.check("only once", !s.back && compass[0].equals("on"), s.words);

        compass[0] = "on";
        AppUndo.did("compass", () -> compass[0], () -> { compass[0] = "off"; return ""; });
        AppUndo.Change c = AppUndo.takeWaiting().get(0);
        compass[0] = "their own";
        s = c.undo();
        EffectsE2E.check("not over what they did since", !s.back && compass[0].equals("their own") && s.words.contains("changed since"), s.words);
        compass[0] = "on";
        EffectsE2E.check("back as he left it, it works again", c.undo().back, "");

        AppUndo.did("file", null, () -> { throw new java.io.IOException("The file is gone."); });
        s = AppUndo.takeWaiting().get(0).undo();
        EffectsE2E.check("he says why not", !s.back && s.words.equals("The file is gone."), s.words);
        EffectsE2E.check("its name", UndoNoun.brief("move of 3 things").equals("Undo Joybot's move of 3 things") && UndoNoun.gone("move of 3 things").equals("My move of 3 things is gone."), UndoNoun.gone("move of 3 things"));
    }
}
