package com.fadcam.ui.faditor.ai.actions;

import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;

import java.util.Arrays;
import java.util.List;

import cc.joycreator.rooms.HomeRoom;
import cc.joycreator.rooms.RoomPin;

/** Joybot puts a room's own icon on the phone's home screen. Android asks the person itself, over the chat. */
final class HomeScreenActions {
    private HomeScreenActions() { }

    private static final String FAMILY = "home screen";
    /** The person has this long to answer before he says it is still being asked. */
    private static final long WAIT_MS = 20_000;

    /** The rooms' lasting ids: a room is found by them whatever it is called on screen. */
    private static final List<String> ROOMS = Arrays.asList("studio", "capture", "sprites", "avatar", "viz", "textlab", "joybrush");

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("put_room_on_home_screen", "Put a room's icon on the phone's home screen")
                .help("Puts one room's own icon on the phone's home screen: a tap on it opens that room straight away, without"
                        + " the lobby. Use it when they ask for a shortcut, icon or button for a room. studio (the video editor),"
                        + " capture (filming), sprites (Sprite Lab), avatar (Avatar Studio), viz (MusicScape), textlab (TitleScreen),"
                        + " joybrush (drawing). The phone itself asks the person to agree. One room a call. Say to them what this"
                        + " answers, no more: it knows whether the icon is there.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Lobby › hold a room's name › Put it on the home screen")
                .choice("room", true, "Which room", ROOMS)
                .build(), HomeScreenActions::put);
    }

    @NonNull
    private static ActionResult put(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        HomeRoom room = HomeRoom.of(a.choice("room", ROOMS));
        if (room == null) throw new ActionError("put_room_on_home_screen needs a room: " + ROOMS + ".");
        String name = ctx.app.getString(room.name);
        if (!room.here(ctx.app)) return ActionResult.unchanged(name + " isn't in this version of Joy Creator yet.");
        if (RoomPin.there(ctx.app, room)) return ActionResult.unchanged(name + " is on your home screen already.");
        try {
            if (!RoomPin.ask(ctx.app, room)) {
                return ActionResult.unchanged("This phone's home screen takes no icons from apps, so " + name
                        + " can't go there. The Rooms widget may: hold a finger on the home screen and look under Widgets.");
            }
        } catch (IllegalStateException e) {         // Android lets only an app that is in front ask
            throw new ActionError("The phone only asks while Joy Creator is open in front. Open it and ask me again.");
        }
        boolean mayWait = Looper.myLooper() != Looper.getMainLooper();
        for (long end = SystemClock.uptimeMillis() + WAIT_MS; mayWait && SystemClock.uptimeMillis() < end; SystemClock.sleep(300)) {
            if (RoomPin.there(ctx.app, room)) return ActionResult.unchanged(name + " is on your home screen.");
        }
        return ActionResult.unchanged("Your phone is asking whether " + name + " may go on your home screen. Say yes there and it is on.");
    }
}
