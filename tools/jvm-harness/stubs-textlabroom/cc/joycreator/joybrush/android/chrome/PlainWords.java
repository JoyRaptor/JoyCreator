package cc.joycreator.joybrush.android.chrome;

/** Harness stand-in for the JoyBrush module's Kotlin PlainWords (not on the room checks' class path). */
public final class PlainWords {
    private PlainWords() {}

    public static String forPerson(String message, String fallback) {
        return message == null || message.trim().isEmpty() ? fallback : message.trim();
    }

    public static String forPerson(String message) {
        return forPerson(message, "Something went wrong.");
    }

    public static boolean isTechnical(String sentence) {
        return false;
    }
}
