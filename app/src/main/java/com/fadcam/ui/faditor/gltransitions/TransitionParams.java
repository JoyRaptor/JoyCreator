package com.fadcam.ui.faditor.gltransitions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.Transition;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which shader a transition draws with, and the values of that shader's settings. One answer for the
 * export ({@link GlTransitionShaderProgram}) and the editor's preview ({@link GlTransitionPreviewView}).
 *
 * <p>Before 2026-12-09 both looked the shader up by {@code glTransitionId}, which only a "More effects" pick
 * sets. The built-in types (Fade White, TV Channel, Mirror, Glitch...) draw with a catalog shader chosen by
 * {@link Transition#resolveGlTransitionId()}, so their settings were never found and went to the shader as 0:
 * Fade White exported pixel-for-pixel as a Crossfade on the Note 9. The preview set no settings at all.
 */
public final class TransitionParams {

    /** The settings parsed from a user-added shader's own {@code // = N} comments (not in the catalog). */
    public interface ExternalLookup {
        @NonNull Map<String, Float> params(@NonNull String shaderId);
    }

    private TransitionParams() {}

    /** The shader this transition draws with. A type that resolves to nothing draws Cross Zoom. */
    @NonNull
    public static String shaderId(@NonNull Transition transition) {
        String id = transition.resolveGlTransitionId();
        return id != null ? id : "CrossZoom";
    }

    /**
     * Every setting of {@link #shaderId}'s shader with its value: the catalog default (or the user-added
     * shader's own default), replaced by the transition's override when it has one. Catalog values are kept
     * inside the setting's range.
     */
    @NonNull
    public static Map<String, Float> values(@NonNull Transition transition, @NonNull ExternalLookup external) {
        String id = shaderId(transition);
        Map<String, Float> overrides = transition.paramOverrides;
        Map<String, Float> out = new LinkedHashMap<>();
        GLTransitionCatalog.Entry entry = GLTransitionCatalog.find(id);
        if (entry == null) {
            for (Map.Entry<String, Float> e : external.params(id).entrySet()) {
                Float o = overrides == null ? null : overrides.get(e.getKey());
                out.put(e.getKey(), o != null ? o : e.getValue());
            }
            return out;
        }
        for (GLTransitionCatalog.Param p : entry.params) {
            Float o = overrides == null ? null : overrides.get(p.name);
            float v = o != null ? o : p.defaultValue;
            out.put(p.name, Math.max(p.minValue, Math.min(p.maxValue, v)));
        }
        return out;
    }

    /** No user-added shaders: for callers and tests that only use the catalog. */
    @NonNull
    public static Map<String, Float> values(@NonNull Transition transition) {
        return values(transition, id -> Collections.emptyMap());
    }
}
