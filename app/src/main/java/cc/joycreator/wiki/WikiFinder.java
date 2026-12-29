package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Search, then one article with its picture. Waits for the network, so never on the main thread; one question at a time. */
public final class WikiFinder {

    /** Why there is nothing to show. */
    public enum Trouble { NONE, NO_INTERNET, TOO_SLOW, BUSY, SITE, STOPPED, NOTHING_FOUND, NO_TEXT, LICENCE }

    /** Why a card has no picture. */
    public enum NoPicture { HAS_ONE, NONE_FREE, NOT_REUSABLE, NOT_LOADED }

    /** A list to choose from, an article, or a trouble. */
    public static final class Found {
        @NonNull public final Trouble trouble;
        @NonNull public final List<Choice> choices;
        @Nullable public final Article article;

        private Found(Trouble trouble, List<Choice> choices, Article article) {
            this.trouble = trouble;
            this.choices = choices;
            this.article = article;
        }

        static Found no(Trouble t) { return new Found(t, Collections.emptyList(), null); }
    }

    public static final class Choice {
        @NonNull public final String title, about;
        /** Opens another list, not an article. */
        public final boolean manyMeanings;

        Choice(String title, String about, boolean manyMeanings) {
            this.title = title;
            this.about = about;
            this.manyMeanings = manyMeanings;
        }
    }

    /** All a card needs. Nothing more is asked of the network after this. */
    public static final class Article {
        @NonNull public final WikiSource.Article source;
        @NonNull public final List<String> points;
        public final boolean rightToLeft;
        @NonNull public final NoPicture noPicture;
        @Nullable public final byte[] picture;
        @Nullable public final String extension;
        @Nullable final WikiPicture about;

        private Article(WikiSource.Article source, List<String> points, boolean rightToLeft, NoPicture noPicture,
                        byte[] picture, WikiPicture about) {
            this.source = source;
            this.points = points;
            this.rightToLeft = rightToLeft;
            this.noPicture = noPicture;
            this.picture = picture;
            this.about = about;
            this.extension = picture == null ? null : WikiPicture.kind(picture);
        }

        /** The picture's record once it is kept in the project under {@code file}. */
        @Nullable
        public WikiSource.Picture pictureSource(@NonNull String file) {
            return about == null ? null
                    : new WikiSource.Picture(about.name, about.author, about.licence, about.licenceUrl, about.link, file);
        }
    }

    /** More than this on a list is no help. */
    private static final int LONGEST_LIST = 40;

    private final WikiNet net;

    public WikiFinder(@NonNull WikiNet net) { this.net = net; }

    @NonNull
    public Found search(@NonNull String lang, @NonNull String words) {
        if (words.trim().isEmpty()) return Found.no(Trouble.NOTHING_FOUND);
        WikiNet.Answer a = net.get(WikiApi.search(lang, words.trim()), false);
        if (a.how != WikiNet.How.OK) return Found.no(trouble(a.how));
        try {
            return list(WikiRead.hits(a.body));
        } catch (RuntimeException e) {
            return Found.no(Trouble.SITE);
        }
    }

    @NonNull
    public Found open(@NonNull String lang, @NonNull String title) {
        WikiNet.Answer a = net.get(WikiApi.article(lang, title), false);
        if (a.how != WikiNet.How.OK) return Found.no(trouble(a.how));
        WikiRead.Page page;
        List<String> points;
        try {
            page = WikiRead.page(a.body);
            if (page.missing) return Found.no(Trouble.NOTHING_FOUND);
            if (page.manyMeanings) return meanings(lang, page);
            points = MainPoints.of(page.words);
        } catch (RuntimeException e) {
            return Found.no(Trouble.SITE);
        }
        if (points.isEmpty()) return Found.no(Trouble.NO_TEXT);
        // The credit names a licence the site itself stated; without one there is no card.
        if (page.licence.isEmpty()) return Found.no(Trouble.LICENCE);
        WikiSource.Article source = new WikiSource.Article(lang, page.title, page.revision, page.licence, page.licenceUrl);

        NoPicture why = NoPicture.NONE_FREE;
        WikiPicture picture = null;
        byte[] bytes = null;
        if (page.picture != null) {
            WikiNet.Answer p = net.get(WikiApi.picture(lang, page.picture), false);
            if (p.how == WikiNet.How.STOPPED) return Found.no(Trouble.STOPPED);
            why = NoPicture.NOT_LOADED;
            if (p.how == WikiNet.How.OK) {
                try {
                    picture = WikiRead.picture(p.body);
                    if (picture == null) why = NoPicture.NOT_REUSABLE;
                } catch (RuntimeException ignored) { }
            }
            if (picture != null) {
                WikiNet.Answer b = net.get(picture.address, true);
                if (b.how == WikiNet.How.STOPPED) return Found.no(Trouble.STOPPED);
                if (b.how == WikiNet.How.OK && b.body != null && WikiPicture.kind(b.body) != null) {
                    bytes = b.body;
                    why = NoPicture.HAS_ONE;
                } else {
                    picture = null;
                }
            }
        }
        return new Found(Trouble.NONE, Collections.emptyList(),
                new Article(source, points, page.rightToLeft, why, bytes, picture));
    }

    public void stop() { net.stop(); }

    private Found meanings(String lang, WikiRead.Page page) {
        WikiNet.Answer a = net.get(WikiApi.meanings(lang, page.title), false);
        if (a.how != WikiNet.How.OK) return Found.no(trouble(a.how));
        return list(WikiRead.meanings(a.body, page.words));
    }

    private static Found list(List<WikiRead.Hit> hits) {
        if (hits.isEmpty()) return Found.no(Trouble.NOTHING_FOUND);
        List<Choice> out = new ArrayList<>();
        for (WikiRead.Hit h : hits) {
            if (out.size() == LONGEST_LIST) break;
            out.add(new Choice(h.title, h.about, h.manyMeanings));
        }
        return new Found(Trouble.NONE, out, null);
    }

    private static Trouble trouble(WikiNet.How how) {
        switch (how) {
            case NO_INTERNET: return Trouble.NO_INTERNET;
            case TOO_SLOW: return Trouble.TOO_SLOW;
            case BUSY: return Trouble.BUSY;
            case STOPPED: return Trouble.STOPPED;
            default: return Trouble.SITE;
        }
    }
}
