package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import java.util.Locale;

/**
 * May the article's picture go on a card? Only when it is on Wikimedia Commons (a wiki's own files can be there under "fair
 * use", which does not cover a film), its licence is public domain, CC0, CC BY or CC BY-SA, and both its author and its
 * licence can be read. Anything else, or anything unclear, is a no.
 */
final class WikiPicture {

    /** Longer than this, the author line is not a name any more and would not fit on the card. */
    private static final int LONGEST_AUTHOR = 120;

    @NonNull final String address;
    @NonNull final String name, author, licence, licenceUrl, link;

    private WikiPicture(String address, String name, String author, String licence, String licenceUrl, String link) {
        this.address = address;
        this.name = name;
        this.author = author;
        this.licence = licence;
        this.licenceUrl = licenceUrl;
        this.link = link;
    }

    /** From one page of an imageinfo answer; null = this picture may not be used. */
    @Nullable
    static WikiPicture read(@NonNull JsonObject page) {
        try {
            if (!"shared".equals(page.get("imagerepository").getAsString())) return null;
            JsonObject info = page.getAsJsonArray("imageinfo").get(0).getAsJsonObject();
            JsonObject meta = info.getAsJsonObject("extmetadata");
            String descr = info.get("descriptionurl").getAsString();
            if (!descr.startsWith("https://commons.wikimedia.org/")) return null;
            if (value(meta, "NonFree").equalsIgnoreCase("true")) return null;
            // "personality": a recognisable person, as on every article about one. The rest ("trademarked"...) is a no.
            String limits = value(meta, "Restrictions");
            if (!limits.isEmpty() && !limits.equals("personality")) return null;

            String code = value(meta, "License").toLowerCase(Locale.ROOT);
            String licence = WikiRead.plain(value(meta, "LicenseShortName"));
            String licenceUrl = WikiRead.shortAddress(value(meta, "LicenseUrl"));
            if (licence.isEmpty()) return null;
            String link = shortLink(info, descr);
            if (code.matches("cc-by(-sa)?-[0-9].*")) {
                if (!licenceUrl.startsWith("creativecommons.org/licenses/by")) return null;
            } else if (code.equals("pd") || code.startsWith("pd-") || code.equals("cc-pd") || code.equals("cc0") || code.startsWith("cc-zero")) {
                if (licenceUrl.isEmpty()) licenceUrl = link;   // the file's page says why it is public domain
            } else {
                return null;
            }

            String author = WikiRead.plain(value(meta, "Attribution"));   // how the author asks to be named
            if (author.isEmpty()) author = WikiRead.plain(value(meta, "Artist"));
            String known = author.toLowerCase(Locale.ROOT);
            if (author.isEmpty() || author.length() > LONGEST_AUTHOR || known.startsWith("unknown") || known.startsWith("anonymous")) return null;

            String name = WikiRead.plain(value(meta, "ObjectName"));
            if (name.isEmpty()) name = fileName(page.get("title").getAsString());

            return new WikiPicture(info.get("thumburl").getAsString(), WikiRead.shorten(name, 60), author, licence, licenceUrl, link);
        } catch (RuntimeException e) {
            return null;   // something needed is not there
        }
    }

    /** What the bytes themselves say they are, whatever the site calls them: a file ending, or null for no picture the card takes. */
    @Nullable
    static String kind(@NonNull byte[] b) {
        if (b.length < 12) return null;
        if ((b[0] & 255) == 0xFF && (b[1] & 255) == 0xD8 && (b[2] & 255) == 0xFF) return "jpg";
        if ((b[0] & 255) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }

    private static String shortLink(JsonObject info, String descr) {
        if (info.has("descriptionshorturl")) {
            String s = info.get("descriptionshorturl").getAsString();
            String id = s.substring(s.lastIndexOf('/') + 1);
            if (id.matches("[0-9]+")) return "commons.wikimedia.org/?curid=" + id;
        }
        return WikiRead.shortAddress(descr);
    }

    private static String fileName(String title) {
        String s = title.substring(title.indexOf(':') + 1);
        int dot = s.lastIndexOf('.');
        return dot > 0 ? s.substring(0, dot) : s;
    }

    private static String value(JsonObject meta, String key) {
        if (meta == null || !meta.has(key)) return "";
        return meta.getAsJsonObject(key).get("value").getAsString().trim();
    }
}
