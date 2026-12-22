package cc.joycreator.fleet;

import java.util.Collection;

/** Two phones of the same model have the same name; their angles must not. Plain Java for the JVM harness. */
public final class AngleNames {

    private AngleNames() {}

    /** The name as it is, or with the first free number behind it: "Pixel 8", "Pixel 8 (2)". */
    public static String free(String name, Collection<String> taken) {
        String n = name;
        for (int i = 2; taken.contains(n); i++) n = name + " (" + i + ")";
        return n;
    }
}
