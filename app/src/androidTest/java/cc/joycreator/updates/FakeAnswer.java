package cc.joycreator.updates;

/** Answers of the release feed, for tests. */
public final class FakeAnswer {
    private FakeAnswer() { }

    public static UpdateAnswer version(String v) {
        return new UpdateAnswer(v, "https://example.com/", null, null, true, false, false);
    }

    public static UpdateAnswer none() { return UpdateAnswer.nothing(); }

    public static UpdateAnswer noAnswer() { return UpdateAnswer.failure(); }
}
