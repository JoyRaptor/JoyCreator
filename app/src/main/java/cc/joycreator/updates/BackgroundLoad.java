package cc.joycreator.updates;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Work off the main thread, answer on it. After {@link #cancel()} (the screen is gone) the answer
 * is dropped. Create and cancel on the main thread.
 */
final class BackgroundLoad<T> {

    private static final String TAG = "BackgroundLoad";

    private Consumer<T> receiver;

    private BackgroundLoad(Consumer<T> receiver) {
        this.receiver = receiver;
    }

    /** {@code done} is not called when the work yields null or fails. */
    @NonNull
    static <T> BackgroundLoad<T> start(@NonNull Supplier<T> work, @NonNull Consumer<T> done) {
        BackgroundLoad<T> load = new BackgroundLoad<>(done);
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            T result;
            try {
                result = work.get();
            } catch (RuntimeException | OutOfMemoryError e) {
                FLog.w(TAG, "Loading failed", e);
                return;
            }
            if (result != null) main.post(() -> load.deliver(result));
        }, "updates-load").start();
        return load;
    }

    private void deliver(T result) {
        if (receiver != null) receiver.accept(result);
    }

    void cancel() {
        receiver = null;
    }
}
