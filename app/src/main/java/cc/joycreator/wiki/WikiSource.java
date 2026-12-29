package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

/**
 * Where one object of a Wikipedia card came from, saved with it (project.json {@code "wiki"}). Every part of a card carries
 * the whole record, so the credit can be put back even after the credit itself was deleted. Never changed once made, so
 * copies of an object may share it. An object without one is the person's own.
 */
public final class WikiSource {

    /** What this object is on the card. */
    public static final String TITLE = "title", POINTS = "points", PICTURE = "picture", CREDIT = "credit";

    /** Same for every part of one card. */
    @NonNull public final String card;
    @NonNull public final String role;
    @NonNull public final Article article;
    @Nullable public final Picture picture;

    /** The article as it was read: {@code revision} names the exact version, whose page lists every author. */
    public static final class Article {
        @NonNull public final String lang, title, licence, licenceUrl;
        public final long revision;

        public Article(@NonNull String lang, @NonNull String title, long revision, @NonNull String licence, @NonNull String licenceUrl) {
            this.lang = lang;
            this.title = title;
            this.revision = revision;
            this.licence = licence;
            this.licenceUrl = licenceUrl;
        }

        /** Short, and stays with this version of the article. */
        @NonNull public String link() { return lang + ".wikipedia.org/?oldid=" + revision; }
    }

    /** The picture: {@code file} is the copy's name in the project, to notice when another picture took its place. */
    public static final class Picture {
        @NonNull public final String name, author, licence, licenceUrl, link, file;

        public Picture(@NonNull String name, @NonNull String author, @NonNull String licence, @NonNull String licenceUrl,
                       @NonNull String link, @NonNull String file) {
            this.name = name;
            this.author = author;
            this.licence = licence;
            this.licenceUrl = licenceUrl;
            this.link = link;
            this.file = file;
        }
    }

    public WikiSource(@NonNull String card, @NonNull String role, @NonNull Article article, @Nullable Picture picture) {
        this.card = card;
        this.role = role;
        this.article = article;
        this.picture = picture;
    }

    @NonNull
    public WikiSource as(@NonNull String otherRole) {
        return new WikiSource(card, otherRole, article, picture);
    }

    @NonNull
    public JsonObject toJson() {
        JsonObject j = new JsonObject();
        j.addProperty("card", card);
        j.addProperty("role", role);
        j.addProperty("lang", article.lang);
        j.addProperty("title", article.title);
        j.addProperty("revision", article.revision);
        j.addProperty("licence", article.licence);
        j.addProperty("licenceUrl", article.licenceUrl);
        if (picture != null) {
            JsonObject p = new JsonObject();
            p.addProperty("name", picture.name);
            p.addProperty("author", picture.author);
            p.addProperty("licence", picture.licence);
            p.addProperty("licenceUrl", picture.licenceUrl);
            p.addProperty("link", picture.link);
            p.addProperty("file", picture.file);
            j.add("picture", p);
        }
        return j;
    }

    /** Null when the block cannot be read: the object stays, as an ordinary one. */
    @Nullable
    public static WikiSource fromJson(@NonNull JsonObject j) {
        try {
            Article a = new Article(text(j, "lang"), text(j, "title"), j.get("revision").getAsLong(),
                    text(j, "licence"), text(j, "licenceUrl"));
            Picture p = null;
            if (j.has("picture")) {
                JsonObject o = j.getAsJsonObject("picture");
                p = new Picture(text(o, "name"), text(o, "author"), text(o, "licence"), text(o, "licenceUrl"),
                        text(o, "link"), text(o, "file"));
            }
            return new WikiSource(text(j, "card"), text(j, "role"), a, p);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String text(JsonObject o, String key) { return o.get(key).getAsString(); }
}
