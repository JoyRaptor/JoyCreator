package cc.joycreator.updates;

/** What one look at the release feed found. */
public final class UpdateAnswer {

    /** The newest stable release in the feed, or null when it lists none. */
    public final String stableVersion;
    public final String stableUrl;
    /** The newest beta in the feed, or null when it lists none. */
    public final String betaVersion;
    public final String betaUrl;
    /** True only when that release is newer than the running version. */
    public final boolean hasStable;
    public final boolean hasBeta;
    /** The feed could not be read. */
    public final boolean failed;

    UpdateAnswer(String stableVersion, String stableUrl, String betaVersion, String betaUrl,
                 boolean hasStable, boolean hasBeta, boolean failed) {
        this.stableVersion = stableVersion;
        this.stableUrl = stableUrl;
        this.betaVersion = betaVersion;
        this.betaUrl = betaUrl;
        this.hasStable = hasStable;
        this.hasBeta = hasBeta;
        this.failed = failed;
    }

    static UpdateAnswer nothing() {
        return new UpdateAnswer(null, null, null, null, false, false, false);
    }

    static UpdateAnswer failure() {
        return new UpdateAnswer(null, null, null, null, false, false, true);
    }

    public boolean hasAnyUpdate() {
        return hasStable || hasBeta;
    }
}
