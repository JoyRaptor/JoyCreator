package com.fadcam.ui.faditor.ai.joybot;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.bridge.ComputerAi;
import com.fadcam.ui.faditor.ai.bridge.TalkClient;
import com.fadcam.ui.faditor.ai.bridge.TalkWords;

import java.security.SecureRandom;

/**
 * Setting up Joybot's chat to talk to the AI on the person's computer, as a conversation (BOT-6, the
 * talk half; {@link TalkWords} has the words). Joybot makes up the password and puts it in the command
 * to run, so the person types at most the computer's address, and none when the computer already has
 * his tools (the door knows its address). Claude Code and Codex get the plain reason they can't yet.
 */
public final class TalkFlow {

    /** What the chat screen does for the flow. */
    public interface Host {
        @NonNull Context context();
        void say(@NonNull String text);
        void show(@NonNull View card);
        /** Point the typing box at a password (hidden, no suggestions). */
        void readyForSecret(boolean on);
        /** Whether the door is open now (the computer's AI has Joybot's tools). */
        boolean doorOpen();
        /** The address of the computer that connected through the door, or null. */
        @Nullable String pairedComputer();
        void openBridge();
        /** A checked link: save it and start talking to it. */
        void connected(@NonNull ComputerAi.Kind kind, @NonNull String base, @NonNull String secret);
    }

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private ComputerAi.Kind kind;
    @NonNull private String secret = "";
    @Nullable private String base;
    private boolean expectingAddress;
    private boolean expectingSecret;

    public TalkFlow(@NonNull Host host) {
        this.host = host;
    }

    public boolean expectingAddress() { return expectingAddress; }

    public boolean expectingSecret() { return expectingSecret; }

    /** Typing something else mid-setup ends the wait (no trap: Joybot answers it as usual). */
    public void drop() {
        expectingAddress = false;
        if (expectingSecret) host.readyForSecret(false);
        expectingSecret = false;
    }

    /** Start; {@code which} null = ask which AI. */
    public void start(@Nullable ComputerAi.Kind which) {
        drop();
        Context c = host.context();
        if (which == null) {
            JoybotChatViews.Card card = JoybotChatViews.resultCard(c, TalkWords.whichOne(), null);
            for (ComputerAi.Kind k : ComputerAi.Kind.values()) {
                card.buttons.addView(JoybotChatViews.cardButton(c, k.shown, k.canTalk
                        ? "Talk to " + k.shown + " on your computer from here" : "Why " + k.shown + " isn't one yet",
                        v -> start(k)));
            }
            JoybotChatViews.wrapButtons(card);
            host.show(card.root);
            return;
        }
        if (!which.canTalk) {
            JoybotChatViews.Card card = JoybotChatViews.resultCard(c, TalkWords.whyNot(which), null);
            card.buttons.addView(JoybotChatViews.cardButton(c, "Connect my computer",
                    which.shown + " on your computer gets my tools", v -> host.openBridge()));
            host.show(card.root);
            return;
        }
        kind = which;
        secret = TalkWords.newSecret(new SecureRandom());
        boolean door = host.doorOpen();
        JoybotChatViews.Card card = JoybotChatViews.resultCard(c, "Let's connect " + which.shown + ".",
                TalkWords.steps(which, secret, door, wifi()));
        // Over the cable, its line comes first (the same in every terminal).
        final String cable = wifi() ? "" : TalkWords.cableCommand(which) + "\n";
        card.buttons.addView(JoybotChatViews.cardButton(c, "Copy", "Copy the command for a Mac or Linux terminal",
                v -> copy(cable + TalkWords.command(which, secret))));
        card.buttons.addView(JoybotChatViews.cardButton(c, "Copy (Windows)", "Copy the command for Windows PowerShell",
                v -> copy(cable + TalkWords.windowsCommand(which, secret))));
        if (!door) {
            card.buttons.addView(JoybotChatViews.cardButton(c, "Connect my computer",
                    "Give " + which.shown + " my tools first", v -> host.openBridge()));
        }
        JoybotChatViews.wrapButtons(card);
        host.show(card.root);
        askAddress();
    }

    /**
     * Whether this phone lets me talk to a computer over Wi-Fi: its own rule (network_security_config) refuses unprotected
     * addresses. Asked, not assumed, so the Wi-Fi way comes back by itself the day it is protected.
     */
    private static boolean wifi() {
        return android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("192.168.1.20");
    }

    private void askAddress() {
        ComputerAi.Kind k = kind;
        if (k == null) return;
        expectingAddress = true;
        String paired = host.pairedComputer();
        // A computer on the cable came in as the phone's own loopback: that's the USB button, not an address.
        final String guess = !wifi() || paired == null || paired.startsWith("127.") || paired.contains(":") ? null : paired;
        String guessBase = guess == null ? null : ComputerAi.address(guess, k);
        Context c = host.context();
        JoybotChatViews.Card card = JoybotChatViews.resultCard(c, TalkWords.askAddress(k, guessBase == null ? null : guess, wifi()), null);
        if (guessBase != null) {
            card.buttons.addView(JoybotChatViews.cardButton(c, guess, "Talk to " + k.shown + " on that computer",
                    v -> gotAddress(guess)));
        }
        card.buttons.addView(JoybotChatViews.cardButton(c, "USB cable", "The phone is plugged into the computer",
                v -> gotAddress("usb")));
        host.show(card.root);
    }

    /** True when {@code typed} is a home address this flow took; false leaves it for Joybot. */
    public boolean takeAddress(@NonNull String typed) {
        ComputerAi.Kind k = kind;
        if (!expectingAddress || k == null || ComputerAi.address(typed, k) == null) return false;
        gotAddress(typed);
        return true;
    }

    private void gotAddress(@NonNull String typed) {
        ComputerAi.Kind k = kind;
        if (k == null) return;
        String b = ComputerAi.address(typed, k);
        if (b == null) {
            host.say(TalkWords.notAnAddress());
            return;
        }
        expectingAddress = false;
        base = b;
        check(k, b, secret);
    }

    /** A password the person pasted (already masked in the bubble). */
    public void gotSecret(@NonNull String typed) {
        expectingSecret = false;
        host.readyForSecret(false);
        ComputerAi.Kind k = kind;
        String b = base;
        if (k == null || b == null) return;
        secret = typed.trim();
        check(k, b, secret);
    }

    private void check(@NonNull ComputerAi.Kind k, @NonNull String b, @NonNull String s) {
        host.say(TalkWords.checking(k));
        new Thread(() -> {
            TalkClient.Reply r = TalkClient.of(k, b, s, new TalkClient.UrlHttp()).check();
            main.post(() -> {
                if (r.ok()) {
                    host.connected(k, b, s);
                    host.say(TalkWords.talkingNow(k));
                    return;
                }
                host.say(TalkWords.problem(r.problem, k));
                Context c = host.context();
                if (r.problem == TalkClient.Problem.WRONG_PASSWORD) {
                    JoybotChatViews.Card card = JoybotChatViews.resultCard(c, TalkWords.askPassword(k), null);
                    card.buttons.addView(JoybotChatViews.cardButton(c, "Try again", "I ran the command again",
                            v -> check(k, b, secret)));
                    host.show(card.root);
                    expectingSecret = true;
                    host.readyForSecret(true);
                } else if (r.problem == TalkClient.Problem.WIFI_NOT_YET) {
                    askAddress();
                } else {
                    JoybotChatViews.Card card = JoybotChatViews.resultCard(c, "When it's running, try again.", null);
                    card.buttons.addView(JoybotChatViews.cardButton(c, "Try again", "Knock on its door again",
                            v -> check(k, b, secret)));
                    card.buttons.addView(JoybotChatViews.cardButton(c, "Other address", "Type another address",
                            v -> askAddress()));
                    host.show(card.root);
                }
            });
        }, "joybot-talk-check").start();
    }

    private void copy(@NonNull String text) {
        Context c = host.context();
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText("Joy Creator", text));
        com.fadcam.ui.dialogkit.JoyToast.makeText(c, com.fadcam.R.string.qr_scanner_copied, Toast.LENGTH_SHORT).show();
    }
}
