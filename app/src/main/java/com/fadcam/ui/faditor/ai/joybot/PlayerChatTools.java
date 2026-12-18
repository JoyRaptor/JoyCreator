package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.player.PlayerHands;
import com.fadcam.ui.player.edit.EditTrail;
import com.fadcam.ui.player.edit.QuickEdit;
import com.fadcam.ui.player.edit.QuickEdits;

import java.util.List;

/**
 * What Joybot's chat shows next over the player after a quick-edit step (PTK-1): a group's buttons, a tool's slider
 * card, or the offer to tidy the copies with its three answers. The chat calls {@link #show} whenever it would show
 * its usual buttons; when something was left for it ({@link PlayerHands#takeFollowUp}) that shows instead.
 */
public final class PlayerChatTools {

    /** The chat, as these need it. */
    public interface Host extends ChatSlider.Host {
        @NonNull Context context();
        void say(@NonNull String text);
        void chips(@NonNull List<Idea> ideas);
        void hideChips();
        void addCard(@NonNull View card);
    }

    private PlayerChatTools() {}

    /** True when it showed something (the chat then skips its usual buttons this time). */
    public static boolean show(@Nullable PlayerHands.FollowUp f, @NonNull Host h) {
        if (f == null) return false;
        com.fadcam.FLog.i("PlayerChatTools", "shows " + f.kind + (f.id != null ? " " + f.id : ""));
        switch (f.kind) {
            case GROUP: {
                List<Idea> row = PlayerEditIdeas.groupRow(f.id == null ? "" : f.id);
                if (row.isEmpty()) return false;
                h.chips(row);
                return true;
            }
            case OFFER: {
                if (f.offer == null) return false;
                h.say(EditTrail.offerWords(f.offer));
                h.chips(PlayerEditIdeas.tidyRow());
                return true;
            }
            case SLIDER: {
                QuickEdit e = f.id == null ? null : QuickEdits.byId(f.id);
                if (e == null || !e.asks() || PlayerHands.open() == null) return false;
                h.hideChips();
                h.addCard(ChatSlider.card(h.context(), e, h));
                return true;
            }
            default:
                return false;
        }
    }
}
