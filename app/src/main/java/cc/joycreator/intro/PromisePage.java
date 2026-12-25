package cc.joycreator.intro;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.lobby.JoybotView;
import com.fadcam.ui.motion.Motion;
import com.fadcam.ui.size.BarClearance;
import com.fadcam.ui.size.ContentColumn;

/** The second page: three promises, the AI offered once, and the way in. */
public final class PromisePage extends Fragment implements ContentColumn.Page {

    private JoybotView bot;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater in, @Nullable ViewGroup parent, @Nullable Bundle state) {
        View v = in.inflate(R.layout.intro_promises, parent, false);
        BarClearance.keep((ScrollView) v, v.findViewById(R.id.intro_block), R.id.intro_bar);
        v.setBackground(new LayerDrawable(new Drawable[]{
                new GlowSlide(Studio.alpha(Studio.GO, 0x46), 0xFF101C19, 0xFF0A110F, 0.5f, 0.24f),
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Studio.alpha(Studio.GROUND, 0), Studio.GROUND, Studio.GROUND})}));
        bot = v.findViewById(R.id.intro_joybot);
        bot.setTint(Studio.INK);
        View card = v.findViewById(R.id.intro_ai_card);
        button(v, R.id.intro_ai_add, R.string.hover_intro_ai_add, this::connectAi);
        button(v, R.id.intro_ai_later, R.string.hover_intro_ai_later, () -> card.setVisibility(View.GONE));
        button(v, R.id.intro_enter, R.string.hover_intro_continue, () -> ((IntroScreen) requireActivity()).done());
        return v;
    }

    @Override public void onResume() {
        super.onResume();
        if (!Motion.reduced(requireContext())) bot.postDelayed(bot::react, 500);
    }

    private static void button(View page, int id, int says, Runnable does) {
        View b = page.findViewById(id);
        TooltipCompat.setTooltipText(b, b.getContext().getString(says));
        Motion.press(b);
        b.setOnClickListener(x -> does.run());
    }

    private void connectAi() {
        try {
            startActivity(new Intent(requireContext(), ChatAssistantActivity.class)
                    .putExtra(ChatAssistantActivity.EXTRA_ROOM, "LOBBY")
                    .putExtra(ChatAssistantActivity.EXTRA_OPEN_SETTINGS, true));
        } catch (ActivityNotFoundException e) {
            FLog.w("Intro", "Joybot's settings did not open", e);
        }
    }
}
