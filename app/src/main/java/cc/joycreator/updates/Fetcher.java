package cc.joycreator.updates;

import java.io.IOException;

/** One blocking GET. Swapped for a fake in tests. */
public interface Fetcher {
    HttpReply get(String url) throws IOException;
}
