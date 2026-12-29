package cc.joycreator.portal;

import com.fadcam.R;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Map;

/** What "messages on your computer" means, the way to Android's own permission page, and which apps. All off. */
public final class PortalTextsActivity extends Activity {

    private LinearLayout list;

    @Override
    protected void onResume() {
        super.onResume();
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad * 2, pad, pad);
        say("Messages on your computer", 22);
        say("Joy Portal can show a new message on a computer you marked as your own, and send your answer back "
                + "through the same app.", 16);
        say("Android calls this Notification access. It lets Joy Portal see every notification on this phone. Joy "
                + "Portal only passes on messages from the apps you tick below, only to your own computers, and only "
                + "while Joy Portal is running. What a message says is never saved or logged.", 16);
        say("You can take the access back on the same Android page at any time.", 16);
        boolean granted = granted();
        say(granted ? "Access is on." : "Access is off. Nothing is read.", 18);
        Button open = new Button(this);
        open.setText(R.string.portal_texts_open);
        open.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            } catch (android.content.ActivityNotFoundException e) {
                say("Look for Notification access in Android's Settings.", 16);
            }
        });
        list.addView(open);
        say("Apps", 20);
        Map<String, String> apps = PortalTexts.seen(this);
        if (apps.isEmpty()) {
            say("An app appears here after it sends you a message, once access is on.", 16);
        }
        for (Map.Entry<String, String> app : apps.entrySet()) {
            CheckBox box = new CheckBox(this);
            box.setText(app.getValue());
            box.setTextSize(18);
            box.setChecked(PortalTexts.chosen(this).contains(app.getKey()));
            box.setOnCheckedChangeListener((v, on) -> PortalTexts.choose(this, app.getKey(), on));
            list.addView(box);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
    }

    private boolean granted() {
        String on = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return on != null && on.contains(getPackageName() + "/" + PortalTextsListener.class.getName());
    }

    private void say(String words, int size) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(size);
        t.setPadding(0, 0, 0, size);
        list.addView(t);
    }
}
