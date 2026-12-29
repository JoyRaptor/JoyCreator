package cc.joycreator.portal;

/**
 * What a phone keyboard does while keys go straight to the computer. Some keyboards commit each letter, others build
 * a word and replace it at every letter: both must give one key press a letter. No Android: tested on the PC.
 */
final class PortalKeyFeed {

    interface Out {
        /** One character, typed. */
        void typed(String character);

        /** Many at once: spoken, pasted, glided. Always text. */
        void text(String words);

        void backspace();
    }

    private final Out out;
    /** The word the keyboard is building, as far as it has gone there. */
    private String gone = "";

    PortalKeyFeed(Out out) {
        this.out = out;
    }

    /** The keyboard shows this as unfinished. One letter more is a typed one; a whole word may still change. */
    void composing(String now) {
        if (now.equals(gone)) return;
        if (now.startsWith(gone) && one(now.substring(gone.length()))) {
            String more = now.substring(gone.length());
            gone = now;
            out.typed(more);
        } else if (gone.startsWith(now)) {
            back(gone.substring(now.length()));
            gone = now;
        }
    }

    /** The keyboard is done with this. */
    void commit(String words) {
        String was = gone;
        gone = "";
        if (words.equals(was)) return;
        String more = words.startsWith(was) ? words.substring(was.length()) : null;
        if (more == null) {
            // A word it corrected: what we typed goes, the better one comes.
            back(was);
            more = words;
        }
        if (one(more)) out.typed(more);
        else if (!more.isEmpty()) out.text(more);
    }

    /** It leaves the word as it stands. */
    void finish() {
        gone = "";
    }

    void delete(int before) {
        int n = Math.max(0, before);
        if (n < gone.length()) gone = gone.substring(0, gone.length() - n);
        else gone = "";
        for (int i = 0; i < n; i++) out.backspace();
    }

    private void back(String letters) {
        for (int i = letters.codePointCount(0, letters.length()); i > 0; i--) out.backspace();
    }

    private static boolean one(String s) {
        return !s.isEmpty() && s.codePointCount(0, s.length()) == 1;
    }
}
