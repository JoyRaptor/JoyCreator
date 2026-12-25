package com.fadcam.ui.faditor.transcript;

import com.fadcam.R;

/** Why writing down the words failed, for a person. The system's own words ("Unable to resolve host …") stay in the log. */
public final class SpeechTrouble {

    private SpeechTrouble() {}

    /** The string resource with the words for {@code e}; 0 when nothing better than its own message is known. */
    public static int words(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof java.net.UnknownHostException || t instanceof java.net.SocketException
                    || t instanceof java.net.SocketTimeoutException || t instanceof javax.net.ssl.SSLException) {
                return R.string.transcript_model_no_internet;
            }
            String m = t.getMessage();
            if (m != null && (m.contains("ENOSPC") || m.contains("No space left"))) return R.string.transcript_no_room;
        }
        return 0;
    }
}
