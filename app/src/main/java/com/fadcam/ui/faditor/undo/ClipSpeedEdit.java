package com.fadcam.ui.faditor.undo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ClipKeys;
import com.fadcam.ui.faditor.model.LinkedPairMirror;
import com.fadcam.ui.faditor.model.RiderPositions;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * A clip's speed being chosen: try as many speeds as the slider passes, each from how things were at first, and the whole
 * visit is one step. A linked partner (a screen recording and its webcam) keeps in step, as it does for a trim and a cut.
 *
 * <p>Use: {@link #back}, open a structural bracket, {@link #set}, close it (the bracket moves the layers). Always from the
 * first state, so passing through a very high speed, where moments lie milliseconds apart, wears nothing down.</p>
 */
public final class ClipSpeedEdit {
    private final Timeline tl;
    private final Clip clip;
    @Nullable private final Clip partner;
    private final float speed, partnerSpeed;
    private final boolean pitch;
    private final ClipKeys keys;
    @Nullable private final ClipKeys partnerKeys;
    private final RiderPositions layers;

    public ClipSpeedEdit(@NonNull Timeline tl, @NonNull Clip clip) {
        this.tl = tl;
        this.clip = clip;
        tl.syncFilmKeys();
        partner = tl.findLinkedClip(clip);
        speed = clip.getSpeedMultiplier();
        partnerSpeed = partner == null ? 1f : partner.getSpeedMultiplier();
        pitch = clip.isPitchCompensationEnabled();
        keys = ClipKeys.of(clip);
        partnerKeys = partner == null ? null : ClipKeys.of(partner);
        layers = RiderPositions.capture(tl);
    }

    /** A picture-in-picture, not a clip of the film. */
    public boolean ofLayer() { return clip.isOverlayClip(); }

    /** Whether the clip now differs from how it was. */
    public boolean changed() {
        return clip.getSpeedMultiplier() != speed || clip.isPitchCompensationEnabled() != pitch;
    }

    /** Clip, partner, keys and layers as they were at first. */
    public void back() {
        speedsBack();
        layers.restore(tl);
    }

    /** The clip at {@code to}, its keys on their footage, its partner in step. The layers are the bracket's. */
    public void set(float to) {
        clip.setSpeedMultiplier(to);
        keys.follow(clip);
        if (partner == null || partnerKeys == null) return;
        partner.setSpeedMultiplier(LinkedPairMirror.speed(partnerSpeed, speed, clip.getSpeedMultiplier()));
        partnerKeys.follow(partner);
    }

    private void speedsBack() {
        clip.setSpeedMultiplier(speed);
        keys.restore(clip);
        if (partner == null || partnerKeys == null) return;
        partner.setSpeedMultiplier(partnerSpeed);
        partnerKeys.restore(partner);
    }

    /** The step from how it was to how the clip is now; the editor puts the layers back itself. */
    @NonNull
    public EditAction step() {
        final float now = clip.getSpeedMultiplier();
        final boolean nowPitch = clip.isPitchCompensationEnabled();
        return new EditAction() {
            @Override public void execute() { set(now); clip.setPitchCompensationEnabled(nowPitch); }
            @Override public void undo() { speedsBack(); clip.setPitchCompensationEnabled(pitch); }
            @NonNull @Override public String getDescription() { return "Speed " + speed + "x → " + now + "x"; }
        };
    }
}
