package com.fadcam.fadrec.ui;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.fadrec.MediaProjectionHelper;

/**
 * Transparent activity to request screen capture permission without showing the main app.
 * This allows starting recording from the overlay without bringing the app to foreground.
 * Uses ComponentActivity (not AppCompatActivity) to support transparent theme.
 */
public class TransparentPermissionActivity extends ComponentActivity {
    private static final String TAG = "TransparentPermission";
    /**
     * Start the screen recording from here once allowed, instead of telling a listening screen
     * (there may be none: Joybot asks from anywhere in the app).
     */
    public static final String EXTRA_START_HERE = "startHere";
    
    private MediaProjectionHelper mediaProjectionHelper;
    private ActivityResultLauncher<Intent> screenCapturePermissionLauncher;
    private boolean permissionRequested = false;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        FLog.d(TAG, "TransparentPermissionActivity created");
        
        // Check if we already requested permission (activity recreated)
        if (savedInstanceState != null) {
            permissionRequested = savedInstanceState.getBoolean("permissionRequested", false);
            FLog.d(TAG, "Activity recreated, permissionRequested: " + permissionRequested);
            if (permissionRequested) {
                // Permission already requested, activity was recreated
                // Don't request again, just wait for result or finish
                return;
            }
        }
        
        // Initialize MediaProjectionHelper
        mediaProjectionHelper = new MediaProjectionHelper(this);
        
        // Register activity result launcher for screen capture permission
        screenCapturePermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                FLog.d(TAG, "Screen capture permission result: " + result.getResultCode());
                FLog.d(TAG, "Result data is null: " + (result.getData() == null));
                
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    // Permission granted, start recording
                    Intent data = result.getData();
                    
                    FLog.d(TAG, "Permission GRANTED - resultCode: " + result.getResultCode());
                    
                    if (startHere(data)) {
                        finish();
                        return;
                    }

                    // Send broadcast with permission result to start recording
                    // Use LocalBroadcastManager to guarantee delivery on Android 12+
                    Intent broadcastIntent = new Intent(Constants.ACTION_SCREEN_RECORDING_PERMISSION_GRANTED);
                    broadcastIntent.putExtra("resultCode", result.getResultCode());
                    // Copy the entire data intent into the broadcast (including all extras)
                    if (data.getExtras() != null) {
                        broadcastIntent.putExtras(data.getExtras());
                    }
                    // Also store the data intent itself as a parcelable
                    broadcastIntent.putExtra("mediaProjectionData", data);
                    
                    LocalBroadcastManager.getInstance(this).sendBroadcast(broadcastIntent);
                    
                    FLog.d(TAG, "[BROADCAST-SEND] Permission granted broadcast sent via LocalBroadcastManager with data extras");
                } else {
                    // Permission denied or data is null
                    FLog.w(TAG, "Screen capture permission DENIED or data null - resultCode: " + result.getResultCode());
                    
                    Intent broadcastIntent = new Intent(Constants.ACTION_SCREEN_RECORDING_PERMISSION_DENIED);
                    LocalBroadcastManager.getInstance(this).sendBroadcast(broadcastIntent);
                }
                
                // Close this transparent activity
                finish();
            }
        );
        
        // Request permission immediately (only if not already requested)
        requestScreenCapturePermission();
    }
    
    /** Starts the recording with this grant if the caller asked for that; false otherwise. */
    private boolean startHere(@NonNull Intent grant) {
        if (!getIntent().getBooleanExtra(EXTRA_START_HERE, false)) return false;
        new MediaProjectionHelper(getApplicationContext()).startScreenRecording(Activity.RESULT_OK, grant,
                getIntent().getBooleanExtra(Constants.EXTRA_SCREEN_RECORDING_FORCE_NO_AUDIO, false),
                getIntent().getBooleanExtra(Constants.EXTRA_SCREEN_RECORDING_FROM_WIDGET, false));
        return true;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("permissionRequested", permissionRequested);
        FLog.d(TAG, "Saving state - permissionRequested: " + permissionRequested);
    }
    
    private void requestScreenCapturePermission() {
        if (permissionRequested) {
            FLog.d(TAG, "Permission already requested, skipping");
            return;
        }
        
        Intent reusable = MediaProjectionHelper.reusableGrant();
        if (reusable != null) {
            if (startHere(reusable)) {
                finish();
                return;
            }
            Intent broadcastIntent = new Intent(Constants.ACTION_SCREEN_RECORDING_PERMISSION_GRANTED);
            broadcastIntent.putExtra("resultCode", Activity.RESULT_OK);
            if (reusable.getExtras() != null) broadcastIntent.putExtras(reusable.getExtras());
            broadcastIntent.putExtra("mediaProjectionData", reusable);
            LocalBroadcastManager.getInstance(this).sendBroadcast(broadcastIntent);
            finish();
            return;
        }

        try {
            Intent permissionIntent = mediaProjectionHelper.createScreenCaptureIntent();
            if (permissionIntent != null) {
                permissionRequested = true;
                FLog.d(TAG, "Launching permission dialog");
                screenCapturePermissionLauncher.launch(permissionIntent);
            } else {
                FLog.e(TAG, "Failed to create screen capture intent");
                finish();
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error requesting screen capture permission", e);
            finish();
        }
    }
}
