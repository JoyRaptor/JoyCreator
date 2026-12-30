package com.fadcam.ui.lobby.hero;

/**
 * Which of a phone's H.264 encoders may make a lobby clip: a hardware one that takes the clip's size, and no other.
 * A software encoder takes the processor the room and the phone need (on an emulator it starved the whole app, and
 * a slow phone was held up by it), so with none in hardware no clip is made and the hero keeps what it had. Every
 * room's lobby clip asks here, so they all answer alike. Plain Java: the harness tests it off the phone.
 */
public final class HeroEncoderRule {
    private HeroEncoderRule() {}

    /** One of the phone's H.264 encoders, as Android lists it. */
    public interface Encoder {
        String name();

        /** What Android says (from Android 10 on); null where it does not say, and the name has to tell. */
        Boolean hardware();

        boolean takes(int w, int h);
    }

    /** Before Android 10 only the name tells: Android's own software encoders are named like this. */
    public static boolean softwareByName(String name) {
        if (name == null) return true;
        String n = name.toLowerCase(java.util.Locale.ROOT);
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.");
    }

    public static boolean isHardware(Encoder e) {
        Boolean says = e.hardware();
        return says != null ? says : !softwareByName(e.name());
    }

    /** The first hardware encoder, in the phone's own order, that takes this size; null when there is none. */
    public static String pick(Iterable<? extends Encoder> encoders, int w, int h) {
        for (Encoder e : encoders) {
            if (!isHardware(e)) continue;
            try {
                if (e.takes(w, h)) return e.name();
            } catch (RuntimeException ignored) {
                // an encoder that cannot say what it takes is not one to count on
            }
        }
        return null;
    }
}
