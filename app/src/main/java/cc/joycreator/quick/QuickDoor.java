package cc.joycreator.quick;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.utils.ServiceUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * A button on the home screen that does one thing and shows nothing of its own: whatever was on the screen stays there. It
 * has a task of its own (see the manifest), so being done leads back to where the person was, the home screen or the app.
 */
public abstract class QuickDoor extends ComponentActivity {

    private String[] must = {};
    @Nullable private Runnable then;
    private final ActivityResultLauncher<String[]> ask = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), x -> {
        if (then == null) finish();                 // the app was closed under the question: the next tap does it
        else if (missing(must).isEmpty()) then.run();
        else say(com.fadcam.R.string.camera_permission_denied, false);
    });

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        overridePendingTransition(0, 0);
        // What lies under it is seen and touched as if this were not there.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        getWindow().setLayout(1, 1);
        if (state == null) open(); else finish();   // Android made it anew: the next tap does it
    }

    /** It ends in {@link #finish()}, sooner or later. */
    protected abstract void open();

    /** Asks for what is not allowed yet. @param must without which it cannot be done; {@code also} asked with it, and done without */
    protected final void allowed(@NonNull String[] must, @NonNull String[] also, @NonNull Runnable go) {
        if (missing(must).isEmpty()) {
            go.run();
            return;
        }
        this.must = must;
        then = go;
        List<String> all = missing(must);
        all.addAll(missing(also));
        ask.launch(all.toArray(new String[0]));
    }

    private List<String> missing(String[] of) {
        List<String> no = new ArrayList<>();
        for (String p : of) if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) no.add(p);
        return no;
    }

    /** A camera film is being made, by this. Null: none is, even where a take that broke off left word of one. */
    @Nullable
    protected static Class<?> filming(@NonNull Context c) {
        if (!SharedPreferencesManager.getInstance(c).isRecordingInProgress()) return null;
        if (ServiceUtils.isServiceRunning(c, DualCameraRecordingService.class)) return DualCameraRecordingService.class;
        return ServiceUtils.isServiceRunning(c, RecordingService.class) ? RecordingService.class : null;
    }

    protected final Intent tell(@NonNull Class<?> service, @NonNull String action) { return new Intent(this, service).setAction(action); }

    protected final void say(@StringRes int words, boolean well) {
        if (well) JoyToast.makeText(getApplicationContext(), words, Toast.LENGTH_SHORT).show();
        else JoyToast.warn(getApplicationContext(), words, Toast.LENGTH_LONG).show();
        finish();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
