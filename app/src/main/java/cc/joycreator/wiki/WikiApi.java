package cc.joycreator.wiki;

import androidx.annotation.NonNull;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * The questions the card asks, in Wikipedia's own public interface (the MediaWiki Action API), one at a time and only when
 * the person asks. Rules followed (read 2026-12-25): the Wikimedia User-Agent policy, the Robot policy and API:Etiquette.
 */
public final class WikiApi {

    private WikiApi() { }

    /** Wikimedia asks every program to name itself and a page about it. One place, so it can become the website later. */
    public static final String ABOUT = "https://github.com/JoyRaptor/JoyCreator";
    /** Hosts the card may reach, also after a redirect. Pictures come from thumb. (resized) or upload. (originals). */
    public static final String[] HOSTS = {"*.wikipedia.org", "commons.wikimedia.org", "upload.wikimedia.org", "thumb.wikimedia.org"};
    /** A width Wikimedia keeps ready; it refuses others. */
    static final int PICTURE_WIDTH = 1280;

    private static final String ASK = "action=query&format=json&formatversion=2";

    @NonNull
    public static String userAgent(@NonNull String version) {
        return "JoyCreator/" + version + " (" + ABOUT + ")";
    }

    @NonNull
    static String search(@NonNull String lang, @NonNull String words) {
        return base(lang) + ASK + "&generator=search&gsrnamespace=0&gsrlimit=10&prop=description%7Cpageprops"
                + "&ppprop=disambiguation&gsrsearch=" + enc(words);
    }

    @NonNull
    static String article(@NonNull String lang, @NonNull String title) {
        return base(lang) + ASK + "&prop=extracts%7Cpageprops%7Cinfo%7Cpageimages&explaintext=1&exsectionformat=wiki&redirects=1"
                + "&piprop=name&pilicense=free&ppprop=disambiguation&meta=siteinfo&siprop=rightsinfo&titles=" + enc(title);
    }

    @NonNull
    static String meanings(@NonNull String lang, @NonNull String title) {
        return base(lang) + ASK + "&generator=links&gplnamespace=0&gpllimit=max&redirects=1&titles=" + enc(title);
    }

    @NonNull
    static String picture(@NonNull String lang, @NonNull String file) {
        return base(lang) + ASK + "&prop=imageinfo&iiprop=url%7Csize%7Cmime%7Cextmetadata&iiurlwidth=" + PICTURE_WIDTH
                + "&iiextmetadatafilter=License%7CLicenseShortName%7CLicenseUrl%7CArtist%7CAttribution%7CObjectName%7CNonFree%7CRestrictions"
                + "&titles=" + enc("File:" + file);
    }

    /** A wiki's language code goes into the address, so only the plain shape of one is let in. */
    static boolean isLanguage(@NonNull String lang) {
        return lang.matches("[a-z]{2,3}(-[a-z]{2,10}){0,2}");
    }

    private static String base(String lang) {
        if (!isLanguage(lang)) throw new IllegalArgumentException("not a language code");
        return "https://" + lang + ".wikipedia.org/w/api.php?";
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
