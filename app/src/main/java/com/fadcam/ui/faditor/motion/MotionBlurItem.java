package com.fadcam.ui.faditor.motion;

import androidx.annotation.NonNull;

/** Timeline payloads that can author rigid transform blur. */
public interface MotionBlurItem {
    @NonNull String getId();
    boolean isRigidMotionBlurEnabled();
    void setRigidMotionBlurEnabled(boolean enabled);
    @NonNull MotionShutter.Controls getRigidMotionShutter();
    void setRigidMotionShutter(@NonNull MotionShutter.Controls controls);

    /** STU-7 §K: the card's Shutter and Mix keyframes (absolute timeline ms). */
    @NonNull ShutterKeys getRigidMotionShutterKeys();

    void setRigidMotionShutterKeys(@NonNull ShutterKeys keys);

    /** The shutter as it is at {@code timelineMs}: the fixed setting with any keys applied. */
    @NonNull
    default MotionShutter.Controls rigidMotionShutterAt(long timelineMs) {
        return getRigidMotionShutterKeys().at(timelineMs, getRigidMotionShutter());
    }

    // ── STU-7 §K.3: the three display states (owner, 11-28) ──
    //
    // Off is stored as "blur not enabled" plus this marker, so every renderer that already asks
    // isRigidMotionBlurEnabled() (export, preview, Joybot's frame) draws nothing without being
    // touched, and the marker only keeps the card and its settings. Export only keeps the blur
    // enabled for export; the editor asks isMotionBlurInPreview() instead.

    /** Off: the card is kept with its settings, and nothing is drawn. Implies not enabled. */
    boolean isMotionBlurOff();

    void setMotionBlurOff(boolean off);

    /** Export only: the blur is exported, never drawn in the editor. */
    boolean isMotionBlurExportOnly();

    void setMotionBlurExportOnly(boolean exportOnly);

    /** The object carries a Motion Blur card: on, export only, or off. */
    default boolean hasMotionBlurCard() {
        return isRigidMotionBlurEnabled() || isMotionBlurOff();
    }

    /** The editor draws this object's blur (on, and not export only). */
    default boolean isMotionBlurInPreview() {
        return isRigidMotionBlurEnabled() && !isMotionBlurExportOnly();
    }

    // ── STU-7 plan step 3: what the renderers draw (own card, or an effect layer's) ──
    //
    // The accessors above are the object's OWN card: the card, saving and undo use them. The
    // ones below are what gets drawn: the own card when the object has one (on, export only or
    // off), otherwise the Motion Blur of the effect layer above it (MotionLayers.resolve). Every
    // preview and export producer asks these, so a layer's blur reaches each kind of object
    // through the drawing that object already has.

    /** The effect layer's blur this object takes, as last resolved. Transient: never saved. */
    @androidx.annotation.Nullable MotionBorrow getMotionBorrow();

    void setMotionBorrow(@androidx.annotation.Nullable MotionBorrow borrow);

    /** The layer's blur, when it applies: an object's own card always wins. */
    @androidx.annotation.Nullable
    default MotionBorrow borrowedMotion() {
        return hasMotionBlurCard() ? null : getMotionBorrow();
    }

    /** Export: this object is drawn with Motion Blur (its own, or its layer's). */
    default boolean blurOn() {
        return isRigidMotionBlurEnabled() || borrowedMotion() != null;
    }

    /** Editor: this object's blur is drawn in the preview (not export only). */
    default boolean blurInPreview() {
        if (hasMotionBlurCard()) return isMotionBlurInPreview();
        MotionBorrow b = getMotionBorrow();
        return b != null && !b.exportOnly();
    }

    @NonNull
    default MotionShutter.Controls blurShutter() {
        MotionBorrow b = borrowedMotion();
        return b == null ? getRigidMotionShutter() : b.shutter();
    }

    @NonNull
    default ShutterKeys blurKeys() {
        MotionBorrow b = borrowedMotion();
        return b == null ? getRigidMotionShutterKeys() : b.keys();
    }

    /** The drawn shutter at {@code timelineMs}, keys (and a layer's time on the timeline) applied. */
    @NonNull
    default MotionShutter.Controls blurShutterAt(long timelineMs) {
        return blurKeys().at(timelineMs, blurShutter());
    }
}
