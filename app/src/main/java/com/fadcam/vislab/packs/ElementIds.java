package com.fadcam.vislab.packs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Names for VisLab elements that come in Joy packs (W1-P038, socket {@code vis-element}).
 *
 * <p>A pack element's layer type is {@code pack.<pack id>.<element id>}, both parts lower-case letters, digits and
 * dashes. Built-in type ids never hold a dot, so a pack can never take a built-in's name; the pack's own manifest id
 * (never its folder name) keeps the name the same on every phone and after every update, so a look that uses the
 * element finds it again. Its shader is filed under the same name plus a piece of its fingerprint, so a changed shader
 * can never be mistaken for the old one by a renderer that already built it.</p>
 *
 * <p>Pure Java: tested on a plain JVM ({@code tools/jvm-harness/run-pack-element.sh}).</p>
 */
public final class ElementIds {

    public static final String PREFIX = "pack.";

    private ElementIds() {}

    /** Lower-case letters, digits and dashes ("Film Titles.v2" becomes "film-titles-v2"); "x" when nothing is left. */
    @NonNull
    public static String slug(@Nullable String s) {
        String b = s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return b.isEmpty() ? "x" : b;
    }

    /** The layer type of element {@code elementId} of pack {@code packId}. */
    @NonNull
    public static String typeId(@NonNull String packId, @NonNull String elementId) {
        return PREFIX + slug(packId) + "." + slug(elementId);
    }

    /** True for a layer type that names a pack element (on, off or not installed). */
    public static boolean isPackType(@Nullable String typeId) {
        return packSlugOf(typeId) != null;
    }

    /** The pack part of a pack element's layer type ("film-titles"), or null when it is not one. */
    @Nullable
    public static String packSlugOf(@Nullable String typeId) {
        if (typeId == null || !typeId.startsWith(PREFIX)) return null;
        int dot = typeId.indexOf('.', PREFIX.length());
        if (dot <= PREFIX.length() || dot == typeId.length() - 1) return null;
        return typeId.substring(PREFIX.length(), dot);
    }

    /** The name its shader is filed under in the shader library: the type id, a piece of its fingerprint, ".frag". */
    @NonNull
    public static String shaderName(@NonNull String typeId, @NonNull String hash) {
        return typeId + "-" + hash.substring(0, Math.min(12, hash.length())) + ".frag";
    }
}
