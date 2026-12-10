package com.fadcam.ui.faditor.ai;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.joybrush.android.chrome.JbRoomChat;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/**
 * JBR-d: JoyBrush's Joybot chat is the app's {@link RoomChat}, as in Avatar, TextLab and SpriteLab. The panel overlaps
 * the drawing ({@code workArea} null): the picture is never shrunk to make room (owner, TAB-1: panels shift the
 * picture, then overlap; JoyBrush's canvas is a GL surface that must not resize under a stroke).
 */
public final class JoyBrushRoomChatHost implements JbRoomChat.Host {

    public static void install() { JbRoomChat.install(new JoyBrushRoomChatHost()); }

    @NonNull
    @Override
    public JbRoomChat.Chat attach(@NonNull Activity activity, @NonNull Function0<Unit> afterStep,
                                  @NonNull Function0<Unit> closed) {
        final RoomChat chat = new RoomChat(activity, new RoomChat.Room() {
            @Nullable @Override public View workArea() { return null; }

            @Override public void afterStep() { afterStep.invoke(); }

            @Override public void chatClosed() { closed.invoke(); }
        });
        return new JbRoomChat.Chat() {
            @Override public void open(@Nullable View from, @NonNull Intent intent) { chat.open(from, intent, 0f); }
            @Override public boolean isOpen() { return chat.isOpen(); }
            @Override public boolean back() { return chat.back(); }
            @Override public void onResume() { chat.onResume(); }
            @Override public void onPause() { chat.onPause(); }
            @Override public void onDestroy() { chat.onDestroy(); }
            @Override public void onConfigurationChanged(@NonNull Configuration c) { chat.onConfigurationChanged(c); }
            @Override public void onTouch(@NonNull MotionEvent ev) { chat.onTouch(ev); }
            @Override public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
                chat.onActivityResult(requestCode, resultCode, data);
            }
            @Override public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                                             @NonNull int[] grantResults) {
                chat.onRequestPermissionsResult(requestCode, permissions, grantResults);
            }
        };
    }
}
