package cc.joycreator.updates;

/** A run of text in one style. The text is only ever shown as text. */
public final class NotesSpan {

    public final String text;
    public final boolean bold;
    /** The http or https address this run opens, or null. */
    public final String url;

    NotesSpan(String text, boolean bold, String url) {
        this.text = text;
        this.bold = bold;
        this.url = url;
    }
}
