package cc.joycreator.portal;

import android.content.Context;
import android.content.SharedPreferences;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.ai.AiKey;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.joybot.AiProviders;
import com.fadcam.ui.faditor.ai.joybot.NetCheck;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSource;

/**
 * Joybot on his own computer asks this phone's AI (portal/CONTRACT.md, "Joybot's AI"). The engine has already checked
 * who asks and how often. Here: the key, the call, and the words going back in pieces.
 *
 * <p>The key stays in this class and the request header. Questions, answers and the service's error texts are never
 * logged, nor an exception's message, which may quote a header: only its class.</p>
 */
final class PortalBrain {

    private static final String PREF_MODEL = "ai_model";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .build();
    /** The most of an error or a whole reply that is read. */
    private static final int BODY_MAX = 256 * 1024;

    /** One question being answered. */
    private static final class Run {
        final String ask;
        final StringBuilder waiting = new StringBuilder();
        volatile Call call;
        volatile boolean stopped;

        Run(String ask) {
            this.ask = ask;
        }
    }

    private final Context app;
    private final RustPortalEngine engine;
    private final Map<String, Run> runs = new ConcurrentHashMap<>();
    private final ExecutorService work = Executors.newCachedThreadPool();
    private final ExecutorService told = Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    /** Held here: the preferences keep only a weak reference to their listeners. */
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (prefs, key) -> tell();
    /** The app's own preferences change all the time; only these two say which AI it is. */
    private final SharedPreferences.OnSharedPreferenceChangeListener chosen = (prefs, key) -> {
        if (key == null || key.equals(PREF_MODEL) || key.equals("ai_base_url")) tell();
    };

    /** The app's own settings, where the chosen model lies. */
    private SharedPreferences settings() { return app.getSharedPreferences("app_prefs", Context.MODE_PRIVATE); }

    PortalBrain(Context app, RustPortalEngine engine) {
        this.app = app;
        this.engine = engine;
        settings().registerOnSharedPreferenceChangeListener(chosen);
        app.getSharedPreferences("JoyAiSecrets", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(changed);
    }

    /** The engine's events that hold his words: for this class only, never the page. */
    static boolean isPrivate(String event) {
        return event.contains("\"name\":\"think_ask\"") || event.contains("\"name\":\"think_stop\"");
    }

    /** Any thread; never calls the engine from this one. True when the event was for the brain. */
    boolean took(String event) {
        if (!isPrivate(event)) return false;
        try {
            JSONObject in = new JSONObject(event);
            JSONObject d = in.getJSONObject("data");
            String ask = d.getString("ask");
            if ("think_stop".equals(in.optString("name"))) {
                Run run = runs.remove(ask);
                if (run != null) stop(run);
                return true;
            }
            Run run = new Run(ask);
            runs.put(ask, run);
            work.execute(() -> answer(run, d));
        } catch (JSONException e) {
            FLog.w("Portal", "a question could not be read");
        }
        return true;
    }

    private static void stop(Run run) {
        run.stopped = true;
        Call call = run.call;
        if (call != null) call.cancel();
    }

    /** Tell the engine whether an AI is set up, and its model. Any thread. */
    void tell() {
        told.execute(() -> {
            try {
                boolean ready = ready(AiKey.get(app));
                engine.commandIfRunning(command("think_ai", new JSONObject().put("ready", ready)
                        .put("model", ready ? model() : "")));
            } catch (JSONException | RuntimeException e) {
                FLog.w("Portal", "the AI's state was not told: " + e.getClass().getSimpleName());
            }
        });
    }

    /** For the page: the service's name, for the words under the switch. No key, no address beyond its host. */
    JSONObject about() throws JSONException {
        String base = AiService.base(app);
        String name = base.contains("127.0.0.1") || base.contains("localhost")
                ? "the AI service on this phone" : AiProviders.nameForBase(base);
        return new JSONObject().put("service", name);
    }

    private String model() {
        return settings().getString(PREF_MODEL, "openrouter/free");
    }

    private boolean ready(String key) {
        return PortalBrainRules.ready(AiService.ready(app, key), AiService.isCustom(app), model());
    }

    private static String command(String cmd, JSONObject args) throws JSONException {
        return new JSONObject().put("cmd", cmd).put("args", args).toString();
    }

    private void answer(Run run, JSONObject d) {
        int why;
        // Sends what has come about seven times a second, so that one word is not one message.
        ScheduledFuture<?> flush = clock.scheduleWithFixedDelay(() -> work.execute(() -> flush(run)),
                150, 150, TimeUnit.MILLISECONDS);
        try {
            why = call(run, d.optJSONArray("past"), d.getString("words"));
        } catch (IOException e) {
            why = NetCheck.of(app) == NetCheck.State.OK ? PortalBrainRules.FAILED : PortalBrainRules.NO_INTERNET;
            if (!run.stopped) FLog.w("Portal", "the AI call failed: " + e.getClass().getSimpleName());
        } catch (JSONException | RuntimeException e) {
            why = PortalBrainRules.FAILED;
            FLog.w("Portal", "the AI call failed: " + e.getClass().getSimpleName());
        } finally {
            flush.cancel(false);
        }
        flush(run);
        if (runs.remove(run.ask) == null || run.stopped) return;
        try {
            engine.commandIfRunning(command("think_end", new JSONObject().put("ask", run.ask).put("why", why)));
        } catch (JSONException e) {
            FLog.w("Portal", "the answer's end was not told");
        }
    }

    /** One at a time for a run, so that the pieces keep their order. */
    private void flush(Run run) {
        synchronized (run) {
            String text;
            synchronized (run.waiting) {
                text = run.waiting.toString();
                run.waiting.setLength(0);
            }
            if (text.isEmpty() || run.stopped) return;
            try {
                String said = engine.commandIfRunning(
                        command("think_piece", new JSONObject().put("ask", run.ask).put("text", text)));
                // The question is over there, or the engine stopped.
                if (said == null || !new JSONObject(said).optBoolean("ok")) {
                    runs.remove(run.ask);
                    stop(run);
                }
            } catch (JSONException e) {
                FLog.w("Portal", "a piece of an answer was not sent");
            }
        }
    }

    /** Ask the service. Gives the number the answer ends with. */
    private int call(Run run, JSONArray past, String words) throws IOException, JSONException {
        String key = AiKey.get(app);
        if (!ready(key)) return PortalBrainRules.NO_AI;
        if (NetCheck.of(app) == NetCheck.State.NONE && !AiService.base(app).contains("127.0.0.1")) {
            return PortalBrainRules.NO_INTERNET;
        }
        String model = model();
        boolean completionTokens = false;
        while (true) {
            Request.Builder request = new Request.Builder()
                    .url(AiService.chatUrl(app))
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(PortalBrainRules.body(model,
                            past == null ? new JSONArray() : past, words, completionTokens), JSON));
            if (!key.isEmpty()) request.addHeader("Authorization", "Bearer " + key);
            Call call = HTTP.newCall(request.build());
            run.call = call;
            if (run.stopped) return PortalBrainRules.FAILED;
            try (Response response = call.execute()) {
                if (response.body() == null) return PortalBrainRules.FAILED;
                BufferedSource source = response.body().source();
                if (!response.isSuccessful()) {
                    String error = head(source);
                    if (!completionTokens && PortalBrainRules.wantsOtherLimit(response.code(), error)) {
                        completionTokens = true;
                        continue;
                    }
                    return PortalBrainRules.reason(response.code(), error);
                }
                String type = response.header("Content-Type", "");
                if (type != null && type.contains("application/json")) {
                    PortalBrainRules.Said whole = PortalBrainRules.read(head(source).replace('\n', ' '));
                    keep(run, whole.text);
                    return whole.why;
                }
                return stream(run, source);
            }
        }
    }

    private int stream(Run run, BufferedSource source) throws IOException {
        long last = System.nanoTime();
        boolean any = false;
        while (!run.stopped) {
            // Strict: a line without end from a broken service must not fill the memory. The end of the reply
            // without a last line break ends it as broken off.
            String line = source.readUtf8LineStrict(BODY_MAX);
            PortalBrainRules.Said said = PortalBrainRules.read(line);
            if (!said.text.isEmpty()) {
                keep(run, said.text);
                any = true;
                last = System.nanoTime();
            }
            if (said.done) return said.why;
            // Keep-alives with no words, for a minute: it will not answer.
            if (System.nanoTime() - last > TimeUnit.SECONDS.toNanos(any ? 90 : 60)) break;
        }
        return PortalBrainRules.FAILED;
    }

    private static void keep(Run run, String text) {
        synchronized (run.waiting) {
            run.waiting.append(text);
        }
    }

    private static String head(BufferedSource source) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[4096];
        int n;
        while (out.size() < BODY_MAX && (n = source.read(part)) > 0) out.write(part, 0, n);
        return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }
}
