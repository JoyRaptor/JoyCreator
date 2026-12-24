package com.fadcam.ui.faditor.links;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.ItemLabel;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.puppet.PuppetPin;
import com.fadcam.ui.faditor.puppet.PuppetRig;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshPinPose;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

/**
 * NAME-2: what the pins on a picture or sprite are called. A puppet's pins keep their names in the rig, a bend's in the
 * bend, so a name is saved, copied, split and undone with the thing it is on. The one place that knows which is which.
 */
public final class PinNames {
    private PinNames() {}

    /** How many pins this object has; 0 for anything that cannot have any. */
    public static int count(@Nullable LinkPose owner) {
        if (owner instanceof TextOverlayItem) return MeshPinPose.pinCount((TextOverlayItem) owner);
        if (owner instanceof SpriteOverlayItem) return MeshPinPose.pinCount((SpriteOverlayItem) owner);
        return 0;
    }

    /** Are its pins the points of a bend made by hand, which a reset takes away, and not a puppet's? */
    public static boolean isBend(@Nullable LinkPose owner) { return count(owner) > 0 && rig(owner) == null; }

    /** The pin's name, or null while it has none ("pin 3"). */
    @Nullable
    public static String of(@Nullable LinkPose owner, int pin) {
        if (pin < 0 || pin >= count(owner)) return null;
        PuppetRig rig = rig(owner);
        if (rig != null) {
            if (pin >= rig.pinCount()) return null;
            PuppetPin p = rig.pin(pin);
            return !p.nameIsMine && p.typeLabel().equals(p.name) ? null : ItemLabel.clean(p.name);   // (its kind is no name)
        }
        MeshWarpSpec bend = bend(owner);
        return bend == null ? null : bend.handleName(pin);
    }

    /** Name a pin; blank takes the name off again. */
    public static void set(@Nullable LinkPose owner, int pin, @Nullable String name) {
        if (pin < 0 || pin >= count(owner)) return;
        String clean = ItemLabel.clean(name);
        PuppetRig rig = rig(owner);
        if (rig != null) {
            rig.renamePin(pin, clean == null ? "" : clean);
        } else {
            MeshWarpSpec bend = bend(owner);
            if (bend != null) bend.setHandleName(pin, clean);
        }
    }

    /** A puppet pin's name exactly as it was, also whether a person gave it: what Undo puts back. */
    public static final class Kept {
        private final int pin;
        private String name;
        private boolean mine;
        private Kept(int pin) { this.pin = pin; }

        public void read(@NonNull PuppetRig rig) {
            if (pin < 0 || pin >= rig.pinCount()) return;
            name = rig.pin(pin).name;
            mine = rig.pin(pin).nameIsMine;
        }

        public void putBack(@NonNull PuppetRig rig) {
            if (pin < 0 || pin >= rig.pinCount()) return;
            rig.pin(pin).name = name;
            rig.pin(pin).nameIsMine = mine;
        }
    }

    @Nullable
    public static Kept keep(@NonNull PuppetRig rig, int pin) {
        if (pin < 0 || pin >= rig.pinCount()) return null;
        Kept k = new Kept(pin);
        k.read(rig);
        return k;
    }

    /** Name a pin, with its way back. Null when the name is what it was. */
    @Nullable
    public static ObjectLinks.Change rename(@NonNull LinkPose owner, int pin, @Nullable String name) {
        if (pin < 0 || pin >= count(owner) || java.util.Objects.equals(of(owner, pin), ItemLabel.clean(name))) return null;
        PuppetRig rig = rig(owner);
        if (rig == null) {
            final String was = of(owner, pin);
            set(owner, pin, name);
            return new ObjectLinks.Change(() -> set(owner, pin, name), () -> set(owner, pin, was));
        }
        final Kept was = keep(rig, pin);
        set(owner, pin, name);
        final Kept now = keep(rig, pin);
        // (read again each time: other Undo steps put a whole rig back in this one's place)
        return new ObjectLinks.Change(
                () -> { PuppetRig r = rig(owner); if (r != null) now.putBack(r); },
                () -> { PuppetRig r = rig(owner); if (r != null) was.putBack(r); });
    }

    /** Where the pin rests on its own picture, 0..1 from the top left; false when there is no such pin. */
    public static boolean rest(@Nullable LinkPose owner, int pin, @NonNull float[] out) {
        if (pin < 0 || pin >= count(owner)) return false;
        PuppetRig rig = rig(owner);
        if (rig != null && pin < rig.pinCount()) {
            out[0] = rig.pin(pin).restX;
            out[1] = rig.pin(pin).restY;
            return true;
        }
        MeshWarpSpec bend = bend(owner);
        if (bend == null || bend.topology() == null) return false;
        out[0] = bend.topology().handleRestX(pin);
        out[1] = bend.topology().handleRestY(pin);
        return true;
    }

    @Nullable
    private static PuppetRig rig(@Nullable LinkPose owner) {
        return owner instanceof TextOverlayItem && MeshPinPose.pinsAreThePuppets((TextOverlayItem) owner)
                ? ((TextOverlayItem) owner).getPuppet() : null;
    }

    @Nullable
    private static MeshWarpSpec bend(@Nullable LinkPose owner) {
        if (owner instanceof TextOverlayItem) return ((TextOverlayItem) owner).getMesh();
        return owner instanceof SpriteOverlayItem ? ((SpriteOverlayItem) owner).getMesh() : null;
    }
}
