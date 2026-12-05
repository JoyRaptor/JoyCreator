package cc.joycreator.updates;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** The real network fetch: 10 second timeouts, and a size limit so a wrong answer cannot fill memory. */
final class HttpFetcher implements Fetcher {

    private static final int TIMEOUT_MS = 10_000;
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    @Override
    public HttpReply get(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", "JoyCreator");
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) return new HttpReply(status, "");
            try (InputStream in = connection.getInputStream()) {
                return new HttpReply(status, text(in));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
            if (out.size() + n > MAX_BYTES) throw new IOException("Answer too large");
            out.write(buffer, 0, n);
        }
        return out.toString("UTF-8");
    }
}
