package cc.joycreator.webpage;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** DEBUG BUILDS ONLY: an empty window for the device tests of {@link WebPageRender}. */
public final class WebPageStage extends Activity {

    public FrameLayout stage;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        stage = new FrameLayout(this);
        setContentView(stage);
    }
}