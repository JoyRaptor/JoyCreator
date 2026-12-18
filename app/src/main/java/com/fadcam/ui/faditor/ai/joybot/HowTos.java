package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * BOT2-g (12-11, orchestrator's call; the owner can override): every room's chat offers ideas that work with NO AI
 * connected. Each is a "How do I…" the {@link HelpBook} answers on the phone (with its Take me there / Show me how);
 * with a model connected the same tap goes to the model. They rank below the room's AI ideas, so with a model they
 * only show when the room has room for them.
 */
final class HowTos {
    private HowTos() {}

    /** Below every room's AI idea (their lowest is 28). */
    static final int PRIORITY = 12;

    static void add(@NonNull IdeaEngine.Room room, @NonNull List<Idea> out) {
        switch (room) {
            case VISLAB:
                one(out, "howto_vislab_build", "How do I build a look from scratch?", "Pieces, colours and moves: MusicScape's builder");
                one(out, "howto_vislab_music", "How do I make it move with the music?", "Link the look to the kick, the bass or the voice");
                break;
            case TEXTLAB:
                one(out, "howto_textlab_save", "How do I save my look?", "Keep this look as one of yours");
                one(out, "howto_textlab_title", "How do I give my title a look?", "Put this look on your own words");
                break;
            case JOYBRUSH:
                one(out, "howto_joybrush_layers", "How do I lock a layer?", "Keep a layer safe while you draw on the others");
                one(out, "howto_joybrush_brushes", "How do I change brush settings?", "Hold a brush for its size, feel and pressure");
                break;
            case LIBRARY:
                one(out, "howto_library_find", "How do I search my library?", "Search, kinds and sorting");
                one(out, "howto_library_import", "How do I import files?", "Photos, videos and sounds from the phone");
                break;
            case SPRITELAB:
                one(out, "howto_sprite_slice", "How do I slice a sheet?", "Cut a picture into frames");
                one(out, "howto_sprite_animation", "How do I make a sprite animation?", "Play the frames as an animation");
                break;
            default:
                break;
        }
    }

    private static void one(@NonNull List<Idea> out, @NonNull String key, @NonNull String question, @NonNull String hint) {
        out.add(Idea.of(key, Idea.Kind.ASK, question).say(question).hint(hint).priority(PRIORITY).build());
    }
}
