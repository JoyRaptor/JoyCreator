package com.fadcam.utils;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;

import java.util.Arrays;
import java.util.List;

/** Sends word to a recorder. Android wants the word that starts a take said "in front"; stop, pause and questions go the plain way. */
public final class ServiceStartPolicy {
    private static final List<String> STARTS = Arrays.asList(Constants.INTENT_ACTION_START_RECORDING, Constants.INTENT_ACTION_START_DUAL_RECORDING,
            Constants.INTENT_ACTION_START_SCREEN_RECORDING, Constants.ACTION_START_SCREEN_RECORDING_FROM_OVERLAY);

    private ServiceStartPolicy() { }

    public static void startRecordingAction(@NonNull Context c, @NonNull Intent word) {
        if (STARTS.contains(word.getAction())) ContextCompat.startForegroundService(c, word);
        else c.startService(word);
    }
}
