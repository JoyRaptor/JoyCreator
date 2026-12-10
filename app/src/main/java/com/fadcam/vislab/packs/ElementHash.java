package com.fadcam.vislab.packs;

import androidx.annotation.NonNull;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * A pack element's fingerprint (W1-P038): SHA-256 of its shader text and its type entry, as hex. The on-switch is kept
 * under it, so an element whose shader (or knob ranges) changed in a pack update is off again until it passes a new
 * test. Pure Java.
 */
public final class ElementHash {

    private ElementHash() {}

    @NonNull
    public static String of(@NonNull String fragSource, @NonNull String typeEntry) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(fragSource.getBytes(StandardCharsets.UTF_8));
            md.update((byte) 0);
            md.update(typeEntry.getBytes(StandardCharsets.UTF_8));
            byte[] d = md.digest();
            StringBuilder b = new StringBuilder(d.length * 2);
            for (byte x : d) b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("no SHA-256", e);   // every Java and Android has it
        }
    }
}
