package com.fadcam.ui.faditor.ai.bridge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * What Joybot says while he connects his chat to the AI on the person's computer, and the words that
 * start and end it (BOT-6, the talk half). Plain words only: never a status code or an error name
 * (JoyBrush's three bars). Pure Java (TalkTest).
 */
public final class TalkWords {
    private TalkWords() { }

    // ------------------------------------------------------------------ starting and ending

    /** "talk to OpenCode", "connect Hermes", "send this to Codex": which AI; null when none is named. */
    @Nullable
    public static ComputerAi.Kind asksToTalk(@Nullable String text) {
        String t = norm(text);
        // A brand alone is too common in edit requests ("add a title that says OpenCode"): needs a talking verb.
        if (!t.matches(".*\\b((talk|speak|chat) (to|with)|connect|hook up|link|send (this |it |that |my messages )?to)\\b.*")) return null;
        if (t.matches(".*\\bopen ?code\\b.*")) return ComputerAi.Kind.OPENCODE;
        if (t.matches(".*\\bhermes\\b.*")) return ComputerAi.Kind.HERMES;
        if (t.matches(".*\\bclaude code\\b.*")) return ComputerAi.Kind.CLAUDE_CODE;
        if (t.matches(".*\\bcodex\\b.*")) return ComputerAi.Kind.CODEX;
        return null;
    }

    /** "talk to the AI on my computer": asks which. */
    public static boolean asksToTalkAny(@Nullable String text) {
        String t = norm(text);
        return t.matches(".*\\b(talk|speak|chat) (to|with) (the |my )?(ai|agent|assistant) on (my|the) (computer|pc|mac|laptop)\\b.*")
                || t.matches(".*\\b(talk|speak|chat) (to|with) my (computer|pc|mac|laptop)('?s)?( ai)?\\b.*")
                || t.matches(".*\\b(talk|speak|chat) (to|with) (my |a )?(coding agent|computer ai)\\b.*");
    }

    /** "back to Joybot", "stop talking to OpenCode", "talk to Joybot". */
    public static boolean asksToStop(@Nullable String text) {
        String t = norm(text);
        return t.matches("(ok |okay )?(go )?back to joybot( please)?")
                || t.matches(".*\\b(talk|speak|chat) (to|with) (you|joybot) (again|instead)\\b.*")
                || t.matches("(talk|speak|chat) (to|with) joybot( please)?")
                || t.matches(".*\\bstop (talking|speaking|chatting) (to|with) (open ?code|hermes|my computer|the computer)\\b.*")
                || t.matches("(disconnect|hang up)( from)?( (open ?code|hermes|my computer|the computer))?( please)?");
    }

    // ------------------------------------------------------------------ setting it up

    /** The first card: which AI is on the computer. */
    @NonNull
    public static String whichOne() {
        return "I can pass your messages to an AI on your computer and bring its answers back here. "
                + "It uses my tools while it works, and everything it changes comes with an Undo. Which one do you have?";
    }

    /** A password Joybot makes up for the computer's server, so the person never types one. */
    @NonNull
    public static String newSecret(@NonNull SecureRandom rnd) {
        char[] a = "abcdefghijkmnpqrstuvwxyz23456789".toCharArray();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 20; i++) b.append(a[rnd.nextInt(a.length)]);
        return b.toString();
    }

    /** The command(s) to run on the computer; {@code secret} is the password Joybot made up. */
    @NonNull
    public static String command(@NonNull ComputerAi.Kind kind, @NonNull String secret) {
        switch (kind) {
            case OPENCODE:
                return "OPENCODE_SERVER_PASSWORD=" + secret + " opencode serve --hostname 0.0.0.0 --port 4096";
            case HERMES:
                return "printf 'API_SERVER_ENABLED=true\\nAPI_SERVER_KEY=" + secret + "\\nAPI_SERVER_HOST=0.0.0.0\\n' >> ~/.hermes/.env\n"
                        + "hermes gateway";
            default:
                return "";
        }
    }

    /** The same on Windows (PowerShell). */
    @NonNull
    public static String windowsCommand(@NonNull ComputerAi.Kind kind, @NonNull String secret) {
        switch (kind) {
            case OPENCODE:
                return "$env:OPENCODE_SERVER_PASSWORD=\"" + secret + "\"; opencode serve --hostname 0.0.0.0 --port 4096";
            case HERMES:
                return "Add-Content ~/.hermes/.env \"API_SERVER_ENABLED=true`nAPI_SERVER_KEY=" + secret
                        + "`nAPI_SERVER_HOST=0.0.0.0\"; hermes gateway";
            default:
                return "";
        }
    }

    /**
     * The steps on the computer. {@code doorOpen}: the computer already has my tools (the door is
     * open); else step one is opening it. {@code wifi}: whether this phone may talk to it over Wi-Fi; when not, the
     * cable is the only way shown.
     */
    @NonNull
    public static String steps(@NonNull ComputerAi.Kind kind, @NonNull String secret, boolean doorOpen, boolean wifi) {
        StringBuilder b = new StringBuilder();
        int n = 1;
        if (!doorOpen) {
            b.append(n++).append(". Give ").append(kind.shown).append(" my tools first: tap “Connect my computer”.\n");
        }
        if (!wifi) {
            b.append(n++).append(". Plug this phone into your computer with a USB cable (USB debugging on, in the phone's "
                    + "developer options).\n");
            b.append(n++).append(". On your computer, in a terminal, run:\n").append(cableCommand(kind)).append('\n')
                    .append(command(kind, secret)).append('\n')
                    .append("(Windows PowerShell: the same first line, then ").append(windowsCommand(kind, secret)).append(")\n");
            b.append(n).append(". Tap “USB cable”.\n\n").append(noWifiYet()).append("\n\n")
                    .append("I made up its password, so there's nothing for you to type. It stays on this phone.");
            return b.toString();
        }
        b.append(n++).append(". On your computer, in a terminal, run:\n").append(command(kind, secret)).append('\n')
                .append("(Windows PowerShell: ").append(windowsCommand(kind, secret)).append(")\n");
        b.append(n).append(". Tell me your computer's address (like 192.168.1.20). ")
                .append(kind.shown).append(" shows it, or it's in your Wi-Fi settings.\n\n")
                .append("A USB cable instead of Wi-Fi: run ").append(cableCommand(kind))
                .append(" on the computer and tell me “usb”.\n\n")
                .append("I made up its password, so there's nothing for you to type. It stays on this phone.");
        return b.toString();
    }

    /** Lets the computer's AI answer through the USB cable. */
    @NonNull
    public static String cableCommand(@NonNull ComputerAi.Kind kind) {
        return "adb reverse tcp:" + kind.port + " tcp:" + kind.port;
    }

    /** Why only the cable, for now. */
    @NonNull
    public static String noWifiYet() {
        return "Wi-Fi isn't ready yet: your words would cross it unprotected, so this phone doesn't let me.";
    }

    @NonNull
    public static String askAddress(@NonNull ComputerAi.Kind kind, @Nullable String guess, boolean wifi) {
        if (!wifi) return "When " + kind.shown + " is running and the cable is in, tap USB cable.";
        if (guess != null) {
            return "Your computer that has my tools is at " + guess + ". Is " + kind.shown + " on that one? "
                    + "Tap it, or type another address.";
        }
        return "What's your computer's address? Type it here (like 192.168.1.20), or “usb” for the cable.";
    }

    @NonNull
    public static String notAnAddress() {
        return "That doesn't look like an address at home. It's four numbers with dots, like 192.168.1.20 "
                + "(or “usb” for the cable). I only ever talk to computers on your own Wi-Fi.";
    }

    @NonNull
    public static String askPassword(@NonNull ComputerAi.Kind kind) {
        return kind == ComputerAi.Kind.HERMES
                ? "Paste Hermes's key here (API_SERVER_KEY in its .env file). I keep it locked on this phone."
                : "Paste the password you gave OpenCode here. I keep it locked on this phone.";
    }

    @NonNull
    public static String checking(@NonNull ComputerAi.Kind kind) {
        return "Knocking on " + kind.shown + "'s door…";
    }

    @NonNull
    public static String talkingNow(@NonNull ComputerAi.Kind kind) {
        return "✓ " + kind.shown + " answered. From now on what you type here goes to " + kind.shown
                + ", and its answers come back here. Say “back to Joybot” or tap ✕ above the typing box to talk to me again.";
    }

    @NonNull
    public static String backToJoybot(@NonNull ComputerAi.Kind kind) {
        return "It's me again. " + kind.shown + " stays set up: say “talk to " + kind.shown + "” to go back.";
    }

    @NonNull
    public static String carrying(@NonNull ComputerAi.Kind kind) {
        return "Taking that to " + kind.shown + "…";
    }

    @NonNull
    public static String stoppedIt(@NonNull ComputerAi.Kind kind) {
        return "I told " + kind.shown + " to stop. Anything it changed already has an Undo.";
    }

    /** The bubble for a pasted password: none of it is shown. */
    @NonNull
    public static String maskedSecret() {
        return "•••••• (password, kept on this phone)";
    }

    @NonNull
    public static String couldNotLock() {
        return "This phone couldn't lock the password away safely, so I didn't keep it. Nothing was saved.";
    }

    // ------------------------------------------------------------------ the bar above the typing box

    @NonNull
    public static String barLabel(@NonNull ComputerAi.Kind kind) {
        return "Talking to " + kind.shown + " on your computer";
    }

    @NonNull
    public static String barTip(@NonNull ComputerAi.Kind kind) {
        return "What you type goes to " + kind.shown + " on your computer, and its answers come back here. "
                + "It uses my tools, and what it changes has an Undo.";
    }

    public static final String BACK_LABEL = "✕ Joybot";
    public static final String BACK_TIP = "Talk to Joybot again";

    @NonNull
    public static String sendTip(@NonNull ComputerAi.Kind kind) {
        return "Send your message to " + kind.shown + " on your computer";
    }

    // ------------------------------------------------------------------ talking

    /**
     * Said to the computer's AI with the person's first message, so it knows who is talking and what it
     * can use. {@code where}: the room's name; {@code project}: the open project's name, or null.
     */
    @NonNull
    public static String firstNote(@NonNull String where, @Nullable String project, boolean doorOpen) {
        String tools = doorOpen
                ? "Joy Creator's tools are connected as the MCP server \"joycreator\" (start with where_am_i)."
                : "Joy Creator's tools are not connected right now; if you need them, ask the person to tap "
                        + "\"Connect my computer\" in Joybot's chat.";
        return "[From Joybot's chat in Joy Creator on the person's phone. They are in " + where
                + (project == null || project.isEmpty() ? "" : ", project \"" + project + "\"") + ". " + tools
                + " Your answer is shown in a small chat bubble on a phone: keep it short and plain.]\n\n";
    }

    /** A problem, in words for an artist with a baby on one arm. */
    @NonNull
    public static String problem(@NonNull TalkClient.Problem p, @NonNull ComputerAi.Kind kind) {
        String k = kind.shown;
        switch (p) {
            case OFFLINE:
                return "I can't reach " + k + " on your computer. Is the computer awake, on the same Wi-Fi as this "
                        + "phone, and is " + k + " still running there?";
            case WIFI_NOT_YET:
                return "I can't talk to " + k + " over Wi-Fi yet. Your words would cross it unprotected, so this phone "
                        + "stopped me, and nothing was sent. For now, use a USB cable between this phone and your computer.";
            case WRONG_PASSWORD:
                return k + " didn't accept my password. Run the command I gave you again (it carries the password), "
                        + "or paste its password here.";
            case NOT_THERE:
                return "Something answered at that address, but it isn't " + k + "'s server. Check the address, "
                        + "and that " + k + " was started with the command I gave you.";
            case STOPPED:
                return stoppedIt(kind);
            case ITS_OWN_TROUBLE:
            default:
                return k + " had trouble with that one and didn't answer. Its own window on your computer will say why. "
                        + "Try again, or say “back to Joybot”.";
        }
    }

    /** Why Joybot doesn't start Claude Code or Codex himself yet, and what works today. */
    @NonNull
    public static String whyNot(@NonNull ComputerAi.Kind kind) {
        if (kind == ComputerAi.Kind.CLAUDE_CODE) {
            return "I can't send your messages to Claude Code myself yet. Anthropic's rules say apps may not use "
                    + "people's Pro or Max plans on their behalf, and we've asked them in writing whether this is allowed. "
                    + "Until they say yes, two things work today:\n"
                    + "• Claude Code gets all my tools: tap “Connect my computer”.\n"
                    + "• To talk to it from your phone, run claude remote-control on your computer and scan its code "
                    + "with the Claude app. It still uses my tools, and what it changes shows up here with an Undo.";
        }
        if (kind == ComputerAi.Kind.CODEX) {
            return "I can't send your messages to Codex myself yet. OpenAI hasn't said in writing that an app may start "
                    + "Codex for you on your ChatGPT plan, and we've asked. Until then, Codex gets all my tools "
                    + "(tap “Connect my computer”) and you type to it on your computer: what it changes shows up "
                    + "here with an Undo.";
        }
        return "";
    }

    @NonNull
    private static String norm(@Nullable String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.US).replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ").trim();
    }
}
