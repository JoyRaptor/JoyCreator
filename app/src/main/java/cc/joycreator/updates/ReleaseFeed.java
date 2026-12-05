package cc.joycreator.updates;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the releases Atom feed (newest first). Only ids inside an {@code <entry>} are releases; the
 * last path segment of such an id is the git tag, and only tags starting with {@code v} count.
 */
final class ReleaseFeed {

    static final String FEED_URL = "https://github.com/JoyRaptor/JoyCreator/releases.atom";
    private static final String PAGE_PREFIX = "https://github.com/JoyRaptor/JoyCreator/releases/tag/";

    private static final Pattern ENTRY = Pattern.compile("<entry(?:\\s[^>]*)?>(.*?)</entry>", Pattern.DOTALL);
    private static final Pattern ID = Pattern.compile("<id(?:\\s[^>]*)?>([^<]*)</id>");

    private ReleaseFeed() { }

    static UpdateAnswer read(String xml, String currentVersion) {
        String stable = null;
        String beta = null;
        Matcher entries = ENTRY.matcher(xml);
        while (entries.find() && (stable == null || beta == null)) {
            Matcher id = ID.matcher(entries.group(1));
            if (!id.find()) continue;
            String path = id.group(1).trim();
            String tag = path.substring(path.lastIndexOf('/') + 1);
            if (tag.length() < 2 || tag.charAt(0) != 'v') continue;
            String version = tag.substring(1);
            if (version.toLowerCase(java.util.Locale.ROOT).contains("beta")) {
                if (beta == null) beta = version;
            } else if (stable == null) {
                stable = version;
            }
        }
        return new UpdateAnswer(stable, page(stable), beta, page(beta),
                ReleaseVersion.isNewer(currentVersion, stable),
                ReleaseVersion.isNewer(currentVersion, beta), false);
    }

    private static String page(String version) {
        return version == null ? null : PAGE_PREFIX + "v" + version;
    }
}
