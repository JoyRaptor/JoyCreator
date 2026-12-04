package com.fadcam.ui.faditor.ai;

import android.content.Intent;
import android.os.Bundle;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;

/**
 * Joybot's chat on a screen of its own: a phone held upright, the floating card, and every room that does not
 * hold the chat inside itself yet. The chat itself is {@link ChatPane}; on a wide window Studio holds the same pane
 * as a view beside its work instead (TAB-1 K7b), so the person can keep editing while they talk.
 */
public class ChatAssistantActivity extends AppCompatActivity {

    // The extras stay readable here for every opener; ChatPane reads them.
    public static final String EXTRA_PROJECT_ID = ChatPane.EXTRA_PROJECT_ID;
    public static final String EXTRA_ROOM = ChatPane.EXTRA_ROOM;
    public static final String EXTRA_OPEN_SETTINGS = ChatPane.EXTRA_OPEN_SETTINGS;
    public static final String EXTRA_SELECTED_ID = ChatPane.EXTRA_SELECTED_ID;
    public static final String EXTRA_FROM_PULSE = ChatPane.EXTRA_FROM_PULSE;
    public static final String EXTRA_STARTER_TEXT = ChatPane.EXTRA_STARTER_TEXT;
    public static final String EXTRA_PLAYHEAD_MS = ChatPane.EXTRA_PLAYHEAD_MS;

    @Nullable private ChatPane pane;
    private boolean reallyFinishing;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.fadcam.launch.LaunchGate.hiddenKeys(this);
        // The window stays see-through and undimmed: the drawer itself is the ~55% see-through
        // layer (owner: drawers never opaque; Frost only adds blur). ChatArrival opens it.
        setContentView(R.layout.activity_chat_assistant);
        overridePendingTransition(0, 0);
        pane = new ChatPane(this, findViewById(R.id.chat_root), getIntent(), new ChatPane.Host() {
            @Override public void close() { finishNow(); }
            @Override public boolean inRoom() { return false; }
        });
        pane.create(savedInstanceState);
    }

    @Override
    public void finish() {
        // It closes the way it opened (the pane's ChatArrival), then really finishes, with no window animation.
        if (pane != null && !pane.closed() && !reallyFinishing) { pane.finish(); return; }
        finishNow();
    }

    private void finishNow() {
        if (reallyFinishing && isFinishing()) return;
        reallyFinishing = true;
        super.finish();
        // Closed: his button may open a new chat at once (onDestroy can come seconds later for a see-through screen).
        AIChatState.chatActive = false;
        overridePendingTransition(0, 0);
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (pane != null) pane.onConfigurationChanged(c);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (pane != null && ChatPane.owns(requestCode)) pane.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (pane != null && ChatPane.owns(requestCode)) pane.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    /** Any tap on the screen ends hands-free: the person is back at the phone. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (pane != null) pane.onTouch(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pane != null) pane.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (pane != null) pane.onPause();
    }

    @Override
    protected void onDestroy() {
        if (pane != null) pane.onDestroy();
        super.onDestroy();
    }
}
