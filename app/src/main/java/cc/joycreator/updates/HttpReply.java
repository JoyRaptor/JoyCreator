package cc.joycreator.updates;

/** The status and text a server answered with. */
public final class HttpReply {

    final int status;
    final String body;

    public HttpReply(int status, String body) {
        this.status = status;
        this.body = body == null ? "" : body;
    }

    boolean ok() {
        return status == 200;
    }
}
