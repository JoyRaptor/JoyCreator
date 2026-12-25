package com.fadcam.ui.faditor.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.undo.EditAction;
import com.google.gson.JsonParser;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What an open drawer changes on its Mask and Key tabs (and, for a video layer, its Blend) without a step of its own for
 * every value a slider passes: one Undo step each time the hand is done, which is when the drawer closes, Undo or Redo is
 * pressed, or Studio is left.
 */
public final class CompositingSession {

    /** Puts one step on the Undo list. */
    public interface Steps { void add(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo); }

    private final CompositingSpec spec;
    private final Runnable apply;
    private final Steps steps;
    private final String maskLabel;
    private String before;

    @Nullable private String blendLabel;
    @Nullable private Supplier<String> blend;
    @Nullable private Consumer<String> setBlend;
    @Nullable private String blendBefore;

    public CompositingSession(@NonNull CompositingSpec spec, @NonNull Runnable apply, @NonNull String maskLabel,
                              @NonNull Steps steps) {
        this.spec = spec;
        this.apply = apply;
        this.maskLabel = maskLabel;
        this.steps = steps;
        before = text();
    }

    /** The blend is kept beside the masks, not among them: its own step. */
    @NonNull
    public CompositingSession andBlend(@NonNull String label, @NonNull Supplier<String> get, @NonNull Consumer<String> set) {
        blendLabel = label;
        blend = get;
        setBlend = set;
        blendBefore = get.get();
        return this;
    }

    @NonNull private String text() { return spec.toJson().toString(); }

    public boolean changed() {
        return !text().equals(before) || (blend != null && blend.get() != null && !blend.get().equals(blendBefore));
    }

    /** What changed since the last time becomes a step; nothing changed is no step. */
    public void settle() {
        if (blend != null) {
            final String was = blendBefore, now = blend.get();
            if (now != null && !now.equals(was)) {
                blendBefore = now;
                final Consumer<String> set = setBlend;
                steps.add(blendLabel, () -> { set.accept(now); apply.run(); }, () -> { set.accept(was); apply.run(); });
            }
        }
        final String after = text();
        if (after.equals(before)) return;
        // Copies: the live spec goes on changing under the hand.
        final CompositingSpec undo = read(before), redo = read(after);
        before = after;
        steps.add(maskLabel, () -> { spec.copyFrom(redo); apply.run(); }, () -> { spec.copyFrom(undo); apply.run(); });
    }

    /** After Undo or Redo: what is there now is not this hand's doing. */
    public void goOnFromHere() {
        before = text();
        if (blend != null) blendBefore = blend.get();
    }

    @NonNull
    private static CompositingSpec read(@NonNull String json) {
        return CompositingSpec.fromJson(JsonParser.parseString(json).getAsJsonObject());
    }
}
