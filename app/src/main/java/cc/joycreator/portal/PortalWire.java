package cc.joycreator.portal;

import org.json.JSONException;
import org.json.JSONObject;

/** The messages between bridge.js and the app. No Android here, so it is tested on the PC. */
final class PortalWire {

    /** One request from the page. */
    static final class Request {
        final long id;
        final String cmd;
        /** What the engine is given: {@code {"cmd":..,"args":{..}}}. */
        final String engineJson;

        private Request(long id, String cmd, String engineJson) {
            this.id = id;
            this.cmd = cmd;
            this.engineJson = engineJson;
        }

        /** Takes a device off his other devices too. */
        boolean everywhere() {
            if (!"forget".equals(cmd)) return false;
            try {
                return new org.json.JSONObject(engineJson).getJSONObject("args").optBoolean("everywhere");
            } catch (org.json.JSONException e) {
                return false;
            }
        }
    }

    private PortalWire() { }

    /** Null for anything that is not {@code {"id":n,"cmd":"..","args":{..}}}. */
    static Request parse(String message) {
        if (message == null) return null;
        try {
            JSONObject in = new JSONObject(message);
            Object id = in.opt("id");
            Object cmd = in.opt("cmd");
            if (!(id instanceof Number) || !(cmd instanceof String) || ((String) cmd).isEmpty()) return null;
            JSONObject args = in.optJSONObject("args");
            if (args == null && in.has("args") && !in.isNull("args")) return null;
            String engine = new JSONObject().put("cmd", cmd)
                    .put("args", args == null ? new JSONObject() : args).toString();
            return new Request(((Number) id).longValue(), (String) cmd, engine);
        } catch (JSONException e) {
            return null;
        }
    }

    /** The engine's answer with the request's id on it; a broken answer becomes a plain failure. */
    static String no(long id, String why) {
        return "{\"id\":" + id + ",\"ok\":false,\"error\":" + org.json.JSONObject.quote(why) + "}";
    }

    static String reply(long id, String engineReply) {
        try {
            JSONObject out = engineReply == null ? null : new JSONObject(engineReply);
            if (out == null || !(out.opt("ok") instanceof Boolean)) return failure(id);
            return out.put("id", id).toString();
        } catch (JSONException e) {
            return failure(id);
        }
    }

    private static String failure(long id) {
        return "{\"id\":" + id + ",\"ok\":false,\"error\":\"Joy Portal could not do that.\"}";
    }
}
