package com.fadcam.vislab.model;

import androidx.annotation.NonNull;

/**
 * A small picture a layer type draws for itself before it draws on screen ({@code types.json} {@code "maps"}): the land
 * seen from above, where the curtains of an aurora stand. Drawn every frame with the layer's own knobs over exactly the
 * box the layer fills (common.glsl {@code viewBox}), in half floats, and read as {@code uMap0}, {@code uMap1}... by the maps
 * after it and by the type's own shader. It holds nothing between frames.
 */
public final class VisMap {

    /** The vertex shader every map is drawn with. */
    public static final String VERT = "map.vert";

    @NonNull public final String frag;
    public final int w, h;
    /** Also keeps smaller copies of itself, for a shader that reads it from far off. */
    public final boolean mips;

    public VisMap(@NonNull String frag, int w, int h, boolean mips) {
        this.frag = frag;
        this.w = w;
        this.h = h;
        this.mips = mips;
    }
}
