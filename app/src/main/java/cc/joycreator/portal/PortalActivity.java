package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.miniapps.QRScannerActivity;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Joy Portal room: portal/ui (packed into the assets under portalui/) in a WebView that can reach nothing
 * else, joined to the {@link PortalEngine} by bridge.js.
 */
public final class PortalActivity extends AppCompatActivity {

    private static final String HOST = WebViewAssetLoader.DEFAULT_DOMAIN;
    private static final String ORIGIN = "https://" + HOST;
    private static final String START = ORIGIN + "/index.html";

    private PortalHub hub;
    private PortalEngine engine;
    private ActivityResultLauncher<String[]> picker;
    private ActivityResultLauncher<Intent> scanner;
    private ActivityResultLauncher<String[]> wallPicker;
    private ActivityResultLauncher<Uri> placePicker;
    private ActivityResultLauncher<Intent> filesPage;
    private ActivityResultLauncher<Intent> itIsHim;
    /** Waits for his fingerprint or PIN. */
    @Nullable private PortalWire.Request held;
    private ActivityResultLauncher<String> filesAsk;
    /** The page's question that a chosen folder answers; -1 when there is none. */
    private long placeFor = -1;
    /** The device the files being picked are for. */
    @Nullable private String sendTo;
    /** The lobby's "Send": what to send is asked at once, for the computer used last. */
    public static final String EXTRA_SEND = "portal_send";
    /** True while only that question stands: with nothing picked he is back where he came from. */
    private boolean onlySend;
    private final Runnable jobsChanged = () -> event("app_jobs", hub.jobs.json());
    /** Input has its own single lane: it stays in order and never waits behind a slow command. */
    private final ExecutorService input = Executors.newSingleThreadExecutor();
    private final ExecutorService work = Executors.newCachedThreadPool();
    private final PortalEngine.Listener events = json -> {
        // Clipboard text stays in the app (PortalHub puts it on the clipboard); the page never gets it. Nor what
        // his computer asks the AI, which PortalBrain answers.
        if (!PortalClip.isClipboard(json) && !PortalClip.isPicture(json) && !PortalBrain.isPrivate(json)) {
            runOnUiThread(() -> post(json));
            if (json.contains("\"media\"")) runOnUiThread(() -> played(json));
        }
    };

    /** The phone's volume buttons turn the computer the page is on. */
    @Nullable private PortalFarVolume loud;

    private void played(String json) {
        try {
            JSONObject in = new JSONObject(json), d = in.optJSONObject("data");
            if (loud != null && d != null && "media".equals(in.optString("name"))) loud.heard(d);
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "an event could not be read");
        }
    }

    private void line(String command, PortalFarVolume.Then then) {
        if (work.isShutdown()) return;
        work.execute(() -> {
            JSONObject data = null;
            try {
                JSONObject reply = new JSONObject(engine.command(command));
                if (reply.optBoolean("ok")) data = reply.optJSONObject("data");
            } catch (JSONException | RuntimeException e) {
                com.fadcam.FLog.w("Portal", "a command failed");
            }
            JSONObject got = data;
            runOnUiThread(() -> then.with(got));
        });
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull android.view.KeyEvent e) {
        return loud != null && loud.key(e, !live) || super.dispatchKeyEvent(e);
    }

    /** True while the page controls a computer. UI thread, like the next three. */
    private boolean live;
    private boolean calling;
    private final android.os.Handler calls = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable callLook = this::lookForCall;
    @Nullable private WebView web;
    /** Joybot's chat over this room, with what the page can set in it. */
    @Nullable private PortalJoybot joybot;
    /** How to talk back to the page; known once it has said something. UI thread only. */
    @Nullable private JavaScriptReplyProxy page;

    public static Intent intent(@NonNull Context c) {
        return new Intent(c, PortalActivity.class);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            com.fadcam.ui.dialogkit.JoyToast.error(getApplicationContext(), R.string.portal_old_webview,
                    android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        hub = PortalHub.of(this);
        engine = hub.engine;
        sendTo = state == null ? null : state.getString("sendTo");
        onlySend = state != null && state.getBoolean("onlySend");
        if (state == null && getIntent().getBooleanExtra(EXTRA_SEND, false)) {
            String last = RustPortalEngine.last(this);
            if (!last.isEmpty()) {          // with no computer yet, the page shows how to add one
                sendTo = last;
                onlySend = true;
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (!isFinishing() && !isDestroyed()) picker.launch(new String[]{"*/*"});
                });
            }
        }
        picker = registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), this::picked);
        scanner = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            Intent data = result.getData();
            String code = data == null ? null : data.getStringExtra(QRScannerActivity.EXTRA_CODE);
            if (result.getResultCode() == Activity.RESULT_OK && code != null) event("app_scanned", code);
        });
        wallPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::chose);
        placePicker = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), this::placed);
        filesPage = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> mayPlace());
        itIsHim = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            PortalWire.Request r = held;
            held = null;
            if (r == null) return;                       // this page is a new one: nothing was asked here
            if (result.getResultCode() == Activity.RESULT_OK) engine(r);
            else notHim(r);
        });
        filesAsk = registerForActivityResult(new ActivityResultContracts.RequestPermission(), yes -> mayPlace());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        PortalSkin.night(getWindow());
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(false);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PortalSkin.wall(this));  // until the page is there: plain black would look like a fault
        web = new WebView(this);
        web.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        FrameLayout beside = new FrameLayout(this);     // Joybot's chat makes room by padding this: a WebView ignores its own
        beside.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(beside, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        joybot = new PortalJoybot(this, beside, hub, this::event);
        loud = new PortalFarVolume(this, this::line);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        lockDown(web);
        WebViewCompat.addWebMessageListener(web, "__portalNative", Collections.singleton(ORIGIN),
                (view, message, origin, mainFrame, reply) -> {
                    if (!mainFrame) return;
                    page = reply;
                    PortalWire.Request r = PortalWire.parse(message.getData());
                    // "hello" only tells us where events go.
                    if (r == null || "hello".equals(r.cmd)) return;
                    if (r.cmd.startsWith("app_") || "joybot".equals(r.cmd) || "joybot_rows".equals(r.cmd)) {
                        app(r);
                        return;
                    }
                    if (r.everywhere()) {
                        surelyHim(r);
                        return;
                    }
                    engine(r);
                });
        engine.addListener(events);
        hub.watch(jobsChanged);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (web == null) {
                    finish();
                    return;
                }
                // An open box hears of it first, as from a keyboard: it may go one step back itself. Then the page goes back to its first screen.
                web.evaluateJavascript("(function(){var d=document.querySelector('dialog[open]');"
                        + "if(d){if(d.dispatchEvent(new Event('cancel',{cancelable:true})))d.close();return true}return !!(window.portalBack&&portalBack())})()", closed -> {
                    if (!"true".equals(closed)) finish();
                });
            }
        });
        web.loadUrl(START);
    }

    /** What only the phone can do, asked by the page. UI thread. */
    private void engine(@NonNull PortalWire.Request r) {
        ExecutorService lane = "input".equals(r.cmd) ? input : work;
        if (lane.isShutdown()) return;
        lane.execute(() -> {
            String answer;
            try {
                answer = engine.command(r.engineJson);
            } catch (RuntimeException e) {
                com.fadcam.FLog.e("Portal", "command failed: " + r.cmd, e);
                answer = null;
            }
            String out = PortalWire.reply(r.id, answer);
            runOnUiThread(() -> post(out));
        });
    }

    /** What reaches his other devices wants the phone's own lock first. A phone without a lock has only the page's question. */
    private void surelyHim(@NonNull PortalWire.Request r) {
        android.app.KeyguardManager keys = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        Intent ask = keys == null || !keys.isDeviceSecure() ? null : keys.createConfirmDeviceCredentialIntent(
                getString(R.string.portal_everywhere), getString(R.string.portal_everywhere_words));
        if (ask == null) {
            engine(r);
            return;
        }
        if (held != null) {
            notHim(r);
            return;
        }
        held = r;
        try {
            itIsHim.launch(ask);
        } catch (android.content.ActivityNotFoundException e) {
            held = null;
            notHim(r);
        }
    }

    private void notHim(@NonNull PortalWire.Request r) {
        post(PortalWire.no(r.id, getString(R.string.portal_everywhere_not)));
    }

    private void app(@NonNull PortalWire.Request r) {
        try {
            JSONObject args = new JSONObject(r.engineJson).getJSONObject("args");
            switch (r.cmd) {
                case "joybot":                // his chat, with the page's rows in it
                    if (joybot == null || web == null) {
                        post(PortalWire.reply(r.id, null));
                        return;
                    }
                    joybot.open(args, web);
                    answer(r.id, new JSONObject().put("open", true));
                    return;
                case "joybot_rows":
                    if (joybot != null) joybot.update(args);
                    break;
                case "app_about":
                    about(r.id);
                    return;
                case "app_ai":
                    if (hub.brain == null) post(PortalWire.reply(r.id, null));
                    else answer(r.id, hub.brain.about());
                    return;
                case "app_type":
                    String field = args.optString("field");
                    startActivity(field.isEmpty()
                            ? PortalTypeActivity.intent(this, args.getString("to"), args.getString("name"))
                            : PortalTypeActivity.forField(this, args.getString("to"), args.getString("name"),
                                    "password".equals(field)));
                    break;
                case "app_screen":
                    screen("phone".equals(args.optString("kind"))
                            ? PortalScreenActivity.phone(this, args.getString("to"), args.getString("name"))
                            : PortalScreenActivity.intent(this, args.getString("to"), args.getString("name")),
                            args.optJSONObject("from"));
                    break;
                case "app_live":              // the page is, or stops, controlling a computer
                    live = args.getBoolean("on");
                    if (live && engine instanceof RustPortalEngine) {
                        ((RustPortalEngine) engine).used(args.optString("to"), args.optString("name"));
                    }
                    if (loud != null) loud.to(live ? args.optString("to") : "", args.optString("name"));
                    watchForCall();
                    break;
                case "app_look":              // {look}: all he set in the mixer, for the native screens too (PortalLook)
                    PortalLook.keep(this, args.getJSONObject("look"));
                    lookOwed();
                    walls();
                    break;
                case "app_jobs":
                    answer(r.id, hub.jobs.json());
                    return;
                case "app_pick_send":
                    sendTo = args.getString("to");
                    picker.launch(new String[]{"*/*"});
                    break;
                case "app_pick_place":        // {path}, or {path: null, why: "no"|"not_allowed"|"elsewhere"|"card"}
                    pickPlace(r.id);
                    return;
                case "app_files_access":      // {allowed, askable}: "All files access" for the file pages, asked for with {ask: true}
                    filesAccess(r);
                    return;
                case "app_stop":              // the copies being made are the service's to stop
                    hub.startService(PortalService.cancel(this));
                    break;
                case "app_pen":               // the plain page with what the pen says on this glass
                    startActivity(new Intent(this, PortalPenActivity.class));
                    break;
                case "app_pen_feel":          // {on}: while the page says "press the button you mean" (pen_learn)
                    penFeel = args.getBoolean("on");
                    penSaid = -1;
                    break;
                case "app_texts":
                    startActivity(new Intent(this, PortalTextsActivity.class));
                    break;
                case "app_color":
                    color(args.optString("title"), args.getString("color"));
                    break;
                case "app_scan":
                    scanner.launch(new Intent(this, QRScannerActivity.class)
                            .putExtra(QRScannerActivity.EXTRA_WANT_CODE, true));
                    break;
                case "app_share_files":       // {files} or {job}: the engine looks at each path, fetches what is elsewhere, and calls PortalOwnFiles.share
                    engine(r);
                    return;
                case "app_share_code":
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, args.getString("text")), null));
                    break;
                case "app_copy":
                    clipboard().setPrimaryClip(ClipData.newPlainText(PortalCopyRules.OWN_LABEL, args.getString("text")));
                    break;
                case "app_paste":
                    String pasted = readClipboard();
                    answer(r.id, new JSONObject().put("text", pasted == null ? "" : pasted));
                    return;
                case "app_auto_copy":
                    if (args.has("on")) PortalCopy.setAuto(this, args.getBoolean("on"));
                    answer(r.id, new JSONObject().put("on", PortalCopy.auto(this)));
                    return;
                case "app_auto_send":
                    if (args.has("on")) PortalAutoCopy.set(this, args.getBoolean("on"));
                    answer(r.id, PortalAutoCopy.state(this));
                    return;
                case "app_auto_send_allow":
                    askOverlay(r.id);
                    return;
                case "app_stay":
                    if (args.has("on")) PortalStayService.set(this, args.getBoolean("on"));
                    answer(r.id, new JSONObject().put("on", PortalStayService.on(this)));
                    return;
                case "app_pace": {            // {to, wide?, pace?} -> {pace, start}: how fast the touchpad pushes that computer's pointer
                    String whose = args.getString("to");
                    if (args.has("wide")) PortalPace.wide(this, whose, args.getDouble("wide"));
                    if (args.has("pace")) PortalPace.keep(this, whose, false, args.getDouble("pace"));
                    answer(r.id, new JSONObject().put("pace", PortalPace.of(this, whose, false))
                            .put("start", PortalPace.start(PortalPace.wide(this, whose), false)));
                    return;
                }
                case "app_pick_wallpaper":
                    wallPicker.launch(new String[]{"image/*"});
                    break;
                case "app_own_wallpaper":
                    PortalWallpaper.forgetChosen(this);
                    pictureAgain();
                    break;
                case "app_send_clip":
                    sendClip(r.id);
                    return;
                case "app_start_over":
                    askStartOver(r.id);
                    return;
                default:
                    post(PortalWire.reply(r.id, null));
                    return;
            }
            answer(r.id, new JSONObject());
        } catch (JSONException | RuntimeException e) {
            com.fadcam.FLog.e("Portal", "command failed: " + r.cmd, e);
            post(PortalWire.reply(r.id, null));
        }
    }

    private ClipboardManager clipboard() {
        return (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
    }

    /** Null when the clipboard is marked secret: then it is not even read. "" when there is no text. */
    @Nullable
    private String readClipboard() {
        ClipboardManager board = clipboard();
        ClipDescription about = board.getPrimaryClipDescription();
        if (about != null && about.getExtras() != null && about.getExtras().getBoolean(PortalClip.SENSITIVE)) {
            return null;
        }
        ClipData clip = board.getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(this);
        return text == null ? "" : text.toString();
    }

    /** One tap: what is on this phone's clipboard joins the omniclip. */
    /** Joy Creator's one colour drawer over the page, which follows it with every move. Cancel gives the first one back. */
    private void color(@NonNull String title, @NonNull String first) {
        int start = android.graphics.Color.parseColor(first);
        int[] now = {start};
        com.fadcam.ui.faditor.tools.ColorPickerDialog.showSolid(this, title, start, c -> {
            if (c == null || c == now[0]) return;
            now[0] = c;
            colorEvent(c, false);
        }, c -> { }, null, () -> colorEvent(now[0], true));
    }

    private void colorEvent(int color, boolean done) {
        try {
            event("color", new JSONObject().put("done", done)
                    .put("color", String.format(java.util.Locale.ROOT, "#%06x", color & 0xFFFFFF)));
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "color: " + e);
        }
    }

    private void sendClip(long id) throws JSONException {
        PortalCopy.Found found = PortalCopy.read(this, false);
        if (!found.sendable()) {
            answer(id, new JSONObject().put("sent", false)
                    .put("why", found.kind == PortalCopyRules.Kind.SECRET ? "secret" : "empty"));
            return;
        }
        work.execute(() -> {
            String said = PortalCopy.give(getApplicationContext(), engine, found);
            runOnUiThread(() -> {
                try {
                    if (said == null) answer(id, new JSONObject().put("sent", false).put("why", "bad"));
                    else post(PortalWire.reply(id, sent(said)));
                } catch (JSONException e) {
                    post(PortalWire.reply(id, null));
                }
            });
        });
    }

    /** The engine's answer to a copy, saying for the page that it went. */
    private static String sent(String answer) throws JSONException {
        JSONObject a = new JSONObject(answer);
        if (a.optBoolean("ok")) a.put("data", new JSONObject().put("sent", true));
        return a.toString();
    }

    /** Android lets an app read the clipboard only while it is in front: then a new copy joins by itself. */
    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused || hub == null || work.isShutdown() || !PortalCopy.auto(this)) return;
        PortalCopy.Found found = PortalCopy.read(this, true);
        if (!found.sendable()) return;
        work.execute(() -> {
            String said = PortalCopy.give(getApplicationContext(), engine, found);
            if (said != null && said.contains("\"ok\":true")) {
                runOnUiThread(() -> event("app_copied", new JSONObject()));
            }
        });
    }

    private void chose(@Nullable Uri uri) {
        if (uri == null || work.isShutdown()) return;
        work.execute(() -> {
            if (PortalWallpaper.choose(getApplicationContext(), uri)) runOnUiThread(this::pictureAgain);
            else runOnUiThread(() -> com.fadcam.ui.dialogkit.JoyToast.error(getApplicationContext(),
                    R.string.portal_bad_picture, android.widget.Toast.LENGTH_LONG).show());
        });
    }

    private void pictureAgain() {
        if (engine instanceof RustPortalEngine) ((RustPortalEngine) engine).picture();
    }

    private void answer(long id, Object data) throws JSONException {
        post(PortalWire.reply(id, new JSONObject().put("ok", true).put("data", data).toString()));
    }

    /** The wall is at hand before a computer's screen opens, and for the phone turned on its side. */
    private void walls() {
        android.view.View all = getWindow().getDecorView();
        PortalWall.ready(this, all.getWidth(), all.getHeight());
        PortalWall.ready(this, all.getHeight(), all.getWidth());
    }

    /** He changed the wall on a computer's screen: the page, which has all of the look, takes it over. */
    private void lookOwed() {
        JSONObject levels = engine == null ? null : PortalLook.owed(this);
        if (levels != null) event("look_levels", levels);
    }

    private void event(@NonNull String name, @NonNull Object data) {
        try {
            post(new JSONObject().put("name", name).put("data", data).toString());
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "event " + name + ": " + e);
        }
    }

    /** Whether this is the real engine, and whether it runs. Starting it may take a moment. */
    private void about(long id) {
        work.execute(() -> {
            boolean real = engine instanceof RustPortalEngine;
            String problem = real ? ((RustPortalEngine) engine).start() : "";
            boolean lost = real && ((RustPortalEngine) engine).lost();
            runOnUiThread(() -> {
                try {
                    answer(id, new JSONObject().put("real", real).put("problem", problem).put("lost", lost));
                } catch (JSONException e) {
                    post(PortalWire.reply(id, null));
                }
            });
        });
    }

    private void askStartOver(long id) {
        StudioDialog.builder(this)
                .setTitle(R.string.portal_start_over)
                .setMessage(R.string.portal_start_over_words)
                .setPositiveButton(R.string.portal_start_over, (d, w) -> work.execute(() -> {
                    if (engine instanceof RustPortalEngine) ((RustPortalEngine) engine).startOver();
                    runOnUiThread(() -> about(id));
                }))
                .setNegativeButton(R.string.portal_cancel, (d, w) -> about(id))
                .setOnCancelListener(d -> about(id))
                .show();
    }

    /** Why "Display over other apps" is wanted, before Android's own page. The owner grants it there, or not. */
    private void askOverlay(long id) {
        Runnable done = () -> {
            try {
                answer(id, new JSONObject());
            } catch (JSONException e) {
                post(PortalWire.reply(id, null));
            }
        };
        StudioDialog.builder(this)
                .setTitle(R.string.portal_auto_title)
                .setMessage(R.string.portal_auto_words)
                .setPositiveButton(R.string.portal_auto_open, (d, w) -> {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName())));
                    } catch (RuntimeException e) {
                        com.fadcam.FLog.w("Portal", "the permission page did not open: " + e.getClass().getSimpleName());
                    }
                    done.run();
                })
                .setNegativeButton(R.string.portal_cancel, (d, w) -> done.run())
                .setOnCancelListener(d -> done.run())
                .show();
    }

    /** Choose a folder to keep the same. The first time, Android has to allow it. */
    private void pickPlace(long id) {
        if (placeFor >= 0) place(null, "no");
        placeFor = id;
        if (PortalFolders.allowed(this)) {
            placePicker.launch(null);
            return;
        }
        if (!PortalFolders.askable(this)) {
            place(null, "not_allowed");
            return;
        }
        StudioDialog.builder(this)
                .setTitle(R.string.portal_folders_title)
                .setMessage(R.string.portal_folders_words)
                .setPositiveButton(R.string.portal_folders_open, (d, w) -> {
                    if (!openFilesPage()) place(null, "not_allowed");
                })
                .setNegativeButton(R.string.portal_cancel, (d, w) -> place(null, "no"))
                .setOnCancelListener(d -> place(null, "no"))
                .show();
    }

    /** The page that waits to hear whether its file pages may show this phone; -1 when none does. */
    private long accessFor = -1;

    private void filesAccess(@NonNull PortalWire.Request r) throws JSONException {
        boolean ask = new JSONObject(r.engineJson).getJSONObject("args").optBoolean("ask");
        if (!ask || PortalFolders.allowed(this) || !PortalFolders.askable(this)) {
            accessSaid(r.id);
            return;
        }
        if (accessFor >= 0) accessSaid(accessFor);
        accessFor = r.id;
        StudioDialog.builder(this)
                .setTitle(R.string.portal_folders_title)
                .setMessage(R.string.portal_files_words)
                .setPositiveButton(R.string.portal_folders_open, (d, w) -> {
                    if (!openFilesPage()) accessDone();
                })
                .setNegativeButton(R.string.portal_cancel, (d, w) -> accessDone())
                .setOnCancelListener(d -> accessDone())
                .show();
    }

    private void accessDone() {
        long id = accessFor;
        accessFor = -1;
        if (id >= 0) accessSaid(id);
    }

    private void accessSaid(long id) {
        try {
            answer(id, new JSONObject().put("allowed", PortalFolders.allowed(this)).put("askable", PortalFolders.askable(this)));
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "an answer could not be written");
        }
    }

    /** Android's own page, or its question on older phones. False when neither opened. */
    private boolean openFilesPage() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                filesPage.launch(PortalFolders.page(this));
            } else {
                filesAsk.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
            return true;
        } catch (RuntimeException e) {
            com.fadcam.FLog.w("Portal", "the permission page did not open: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void mayPlace() {
        accessDone();
        if (placeFor < 0) return;
        if (PortalFolders.allowed(this)) placePicker.launch(null);
        else place(null, "not_allowed");
    }

    private void placed(@Nullable Uri tree) {
        String path = tree == null ? null : PortalFolders.path(tree);
        if (path == null) place(null, tree == null ? "no" : "elsewhere");
        else if (!new java.io.File(path).canWrite()) place(null, "card");  // Android 10 and older: memory cards
        else place(path, null);
    }

    private void place(@Nullable String path, @Nullable String why) {
        long id = placeFor;
        placeFor = -1;
        if (id < 0) return;
        try {
            answer(id, new JSONObject().put("path", path == null ? JSONObject.NULL : path).putOpt("why", why));
        } catch (JSONException e) {
            post(PortalWire.reply(id, null));
        }
    }

    private void picked(List<Uri> uris) {
        boolean only = onlySend;
        onlySend = false;
        if (only && (uris == null || uris.isEmpty())) { finish(); return; }
        if (uris == null || uris.isEmpty() || sendTo == null) return;
        if (!hub.startService(PortalService.send(this, sendTo, uris))) {
            com.fadcam.ui.dialogkit.JoyToast.error(getApplicationContext(), R.string.portal_share_failed,
                    android.widget.Toast.LENGTH_LONG).show();
        }
        sendTo = null;
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (hub != null) {
            hub.acquire();
            PortalStayService.begin(this);        // back after a restart or a force stop
            PortalAutoCopy.refresh(this);         // a permission may have been given meanwhile
            event("app_resume", new JSONObject());
            // Android tells nobody of changes made while the app slept: look for them now.
            if (engine instanceof RustPortalEngine && !work.isShutdown()) {
                work.execute(() -> ((RustPortalEngine) engine)
                        .commandIfRunning("{\"cmd\":\"folder_look\",\"args\":{}}"));
            }
        }
    }

    /** A call rings or starts: let go of everything on the computer. No permission is needed to ask this. */
    private void watchForCall() {
        calls.removeCallbacks(callLook);
        if (live) calls.postDelayed(callLook, 500);
    }

    private void lookForCall() {
        android.media.AudioManager audio = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        boolean now = audio != null && audio.getMode() != android.media.AudioManager.MODE_NORMAL;
        if (now && !calling) event("app_release", new JSONObject());
        calling = now;
        watchForCall();
    }

    @Override
    protected void onPause() {
        if (live) event("app_release", new JSONObject());
        calls.removeCallbacks(callLook);
        if (joybot != null) joybot.chat.onPause();
        super.onPause();
    }

    /** Into a computer's live screen; from its picture on the page, when the page says where that is. */
    private void screen(Intent go, @androidx.annotation.Nullable org.json.JSONObject from) {
        if (from == null) {
            startActivity(go);
            return;
        }
        float px = getResources().getDisplayMetrics().density;
        int[] at = new int[2];
        web.getLocationInWindow(at);
        float x = at[0] + (float) from.optDouble("x") * px, y = at[1] + (float) from.optDouble("y") * px;
        PortalZoom.open(this, new android.graphics.RectF(x, y, x + (float) from.optDouble("w") * px,
                y + (float) from.optDouble("h") * px), () -> {
            if (isFinishing() || isDestroyed()) return;
            startActivity(go);
            overridePendingTransition(0, 0);
        });
    }

    private static boolean dress;

    /** From a key of the typing or live screen to where its look is chosen. */
    static void dress(@NonNull Activity from) {
        dress = true;
        from.startActivity(new Intent(from, PortalActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (dress && engine != null) {
            dress = false;
            event("app_design", new JSONObject(java.util.Collections.singletonMap("screen", "keys")));
        }
        if (joybot != null) joybot.onResume();
        lookOwed();
        getWindow().getDecorView().post(this::walls);
        watchForCall();
        if (engine != null) pictureAgain();           // the wallpaper may have changed meanwhile
        if (hub != null && hub.brain != null) hub.brain.tell();   // and the AI that is set up
    }

    @Override
    protected void onStop() {
        if (hub != null) hub.release();
        super.onStop();
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (joybot != null) joybot.chat.onConfigurationChanged(c);
    }

    private boolean penFeel;
    private int penSaid;

    /** A web page is not told all of a pen's buttons, so while one is being learned the engine hears them from here. */
    private void penFelt(android.view.MotionEvent e, boolean touch) {
        int tool = e.getToolType(0), action = e.getActionMasked();
        boolean eraser = tool == android.view.MotionEvent.TOOL_TYPE_ERASER;
        if (!penFeel || !eraser && tool != android.view.MotionEvent.TOOL_TYPE_STYLUS) return;
        boolean touching = touch && action != android.view.MotionEvent.ACTION_UP && action != android.view.MotionEvent.ACTION_CANCEL;
        int now = (touching ? PortalStylus.TOUCHING : 0) | PortalStylus.buttons(e.getButtonState(), eraser);
        if (now == penSaid) return;
        penSaid = now;
        android.view.InputDevice d = e.getDevice();
        String pen = PortalPenActivity.about(d, !touch);
        input.execute(() -> engine.command("{\"cmd\":\"pen_feel\",\"args\":{\"pen\":" + pen + ",\"flags\":" + now + "}}"));
    }

    @Override
    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        penFelt(e, false);
        return super.dispatchGenericMotionEvent(e);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        penFelt(e, true);
        if (joybot != null) joybot.chat.onTouch(e);
        return super.dispatchTouchEvent(e);
    }

    @Override
    @SuppressWarnings("deprecation")      // the chat inside the room asks this way
    protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        if (joybot != null) joybot.chat.onActivityResult(request, result, data);
    }

    @Override
    public void onRequestPermissionsResult(int request, @NonNull String[] names, @NonNull int[] grants) {
        super.onRequestPermissionsResult(request, names, grants);
        if (joybot != null) joybot.chat.onRequestPermissionsResult(request, names, grants);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("sendTo", sendTo);
        out.putBoolean("onlySend", onlySend);
    }

    private void lockDown(@NonNull WebView view) {
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);   // the page keeps the chosen look here
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setTextZoom(100);             // the look is drawn to size

        WebViewAssetLoader.AssetsPathHandler assets = new WebViewAssetLoader.AssetsPathHandler(this);
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                // The first that fits answers: the small pictures of the file pages, as on the computer.
                .addPathHandler("/preview/", this::preview)
                .addPathHandler("/", path -> path.contains("..") ? null : assets.handle("portalui/" + path))
                .build();
        view.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri url = request.getUrl();
                if ("data".equals(url.getScheme()) || "blob".equals(url.getScheme())) return null;
                WebResourceResponse found = local(url) ? loader.shouldInterceptRequest(url) : null;
                if (found == null) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not found",
                            Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
                }
                // No sockets, fetches, frames or forms to anywhere else.
                found.setResponseHeaders(Collections.singletonMap("Content-Security-Policy",
                        "connect-src 'self'; frame-src 'none'; object-src 'none'; form-action 'none'"));
                return found;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                return !local(request.getUrl());
            }

            @Override
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail detail) {
                finish();               // a dead page must not take the app with it
                return true;
            }
        });
    }

    @Nullable
    private WebResourceResponse preview(@NonNull String name) {
        java.io.File f = RustPortalEngine.preview(getApplicationContext(), name);
        try {
            return f == null ? null : new WebResourceResponse(name.endsWith("jpg") ? "image/jpeg"
                    : name.endsWith("png") ? "image/png" : "image/webp", null, new java.io.FileInputStream(f));
        } catch (java.io.FileNotFoundException e) {
            return null;                // thrown out meanwhile: the page shows the sign of its kind
        }
    }

    private static boolean local(@NonNull Uri url) {
        return "https".equals(url.getScheme()) && HOST.equals(url.getAuthority());
    }

    @SuppressLint("RequiresFeature")   // checked in onCreate
    private void post(@NonNull String json) {
        if (page != null && web != null && !isDestroyed()) page.postMessage(json);
    }

    @Override
    protected void onDestroy() {
        if (joybot != null) joybot.onDestroy();
        if (engine != null) engine.removeListener(events);
        if (hub != null) hub.unwatch(jobsChanged);
        input.shutdown();
        work.shutdown();
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
