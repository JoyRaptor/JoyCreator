package com.fadcam.ui.faditor.captions;

import java.util.ArrayList;
import java.util.List;

/** Hiding captions on one clip or many: one step, and Undo puts each clip back the way it was. */
public final class CaptionHideStep {

    /** One clip's captions on/off. */
    public interface Switch {
        boolean isOn();
        void set(boolean on);
    }

    private final List<Switch> targets;
    private final List<Boolean> before;

    private CaptionHideStep(List<Switch> targets, List<Boolean> before) {
        this.targets = targets;
        this.before = before;
    }

    /** Null when nothing is showing, so no empty step is recorded. */
    public static CaptionHideStep of(List<? extends Switch> targets) {
        List<Switch> copy = new ArrayList<>(targets);
        List<Boolean> before = new ArrayList<>();
        boolean any = false;
        for (Switch s : copy) {
            before.add(s.isOn());
            any |= s.isOn();
        }
        return any ? new CaptionHideStep(copy, before) : null;
    }

    public void hide() {
        for (Switch s : targets) s.set(false);
    }

    public void restore() {
        for (int i = 0; i < targets.size(); i++) targets.get(i).set(before.get(i));
    }
}
