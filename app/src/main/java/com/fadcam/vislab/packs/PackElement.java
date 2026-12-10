package com.fadcam.vislab.packs;

import androidx.annotation.NonNull;

import com.fadcam.vislab.model.VisType;

/**
 * One VisLab element that came in a Joy pack (W1-P038), read and checked by {@link ElementReader}: a fullscreen
 * layer type and its fragment shader. It draws only once the person turned it on and it passed its test.
 */
public final class PackElement {

    /** The pack's manifest id and the name people see. */
    @NonNull public final String packId, packName;
    /** The element's own id inside its pack. */
    @NonNull public final String localId;
    /** The layer type looks name it by ({@link ElementIds#typeId}); also {@code type.id}. */
    @NonNull public final String typeId;
    /** Its shader's name in the shader library ({@link ElementIds#shaderName}); also {@code type.frag}. */
    @NonNull public final String fragName;
    @NonNull public final String fragSource;
    /** Fingerprint of the shader text and the type entry ({@link ElementHash}): a changed element goes back off. */
    @NonNull public final String hash;
    @NonNull public final VisType type;

    PackElement(@NonNull String packId, @NonNull String packName, @NonNull String localId, @NonNull String typeId,
                @NonNull String fragName, @NonNull String fragSource, @NonNull String hash, @NonNull VisType type) {
        this.packId = packId;
        this.packName = packName;
        this.localId = localId;
        this.typeId = typeId;
        this.fragName = fragName;
        this.fragSource = fragSource;
        this.hash = hash;
        this.type = type;
    }

    /** What its on-switch is kept under: pack, element and fingerprint ({@link ElementSwitches#key}). */
    @NonNull
    public String switchKey() {
        return ElementSwitches.key(packId, localId, hash);
    }
}
