package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What Joybot does for everything he is told (owner, 12-04: "every possible thing that he can receive feedback from in
 * the conversation, he should have some animation for responding ... different types of thinking ... anything at all
 * where we can have input from the agent on the other side or from the app on our side, he should be doing
 * something. We have a very composable library of images of him. So use it, and use it creatively").
 *
 * <p>One table: every tool his agent (or the computer's AI, through the bridge) can run, to the animation that shows
 * that job, chosen by looking at the drawings: scissors for cutting, the bin for deleting, the film strip for joining,
 * the cards for ordering, sunglasses and sliders for a grade, the keyboard for words, the paintbrush for drawing and
 * animating, a hand to his ear for sound, the floating files for the library, the scroll for reading, the warning
 * board for checking, the checklist for plans, the magnifier for looking, the screen held up for an export. Plus the
 * kind of thinking your words ask for. A tested host check keeps every tool in the app on this table. Pure Java.</p>
 */
public final class JoybotCues {
    private JoybotCues() {}

    /** Tools that show themselves another way (a trick, a flight to a room): no working animation. */
    static final String[] OWN_SHOW = {"do_trick", "open_room"};

    /** Animation name, then the tools it shows. Every name here is one of his packed animations (checked by a test). */
    static final String[][] TABLE = {
            {"cutting-film", "split_clip", "split_item", "remove_span", "cut_all_fillers", "remove_silence", "detect_silence",
                    "set_item_time", "edit_sequence", "apply_edit_script"},
            {"discarding-clip", "delete_clip", "delete_item", "remove_text_overlay", "remove_transitions", "clear_motion",
                    "clear_volume_points", "vislab_delete_look", "textlab_delete", "remove_sprite_sheet", "vislab_revert", "player_trash", "storyboard_delete", "player_edit_tidy", "player_revert", "remove_effect", "delete_row", "delete_marker", "delete_region"},
            {"joining-film", "join_split", "add_transition", "set_transition", "add_broll_overlay", "apply_broll_proposal"},
            {"arranging-clips", "move_clip_to", "reorder_clips_by_name", "set_layer_order", "duplicate_layer", "duplicate_clip",
                    "set_layer_transform", "resize_overlay", "set_clip_zoom", "auto_zoom", "set_canvas_preset",
                    "set_layer_flags", "set_row", "move_row", "add_row", "move_picture", "unlink_pair", "link_things", "unlink_thing", "set_clip_shape", "set_clip_loop", "apply_narrative_proposal",
                    "avatar_layer_stack", "avatar_layer_visible", "storyboard_undo", "storyboard_cards",
                    "vislab_undo", "textlab_undo", "avatar_undo", "edit_sprite_cells", "order_sprite_cells", "copy_sprite_cells"},
            {"color-grading", "set_color_grade", "apply_look", "set_filter", "copy_look", "save_look", "set_clip_opacity", "set_mask", "remove_mask", "set_chroma_key", "set_blend_mode", "add_effect", "change_effect", "vislab_apply_look"},
            {"adjusting-colors", "add_adjustment_layer", "set_visualizer_look", "add_visualizer", "vislab_change", "vislab_brand",
                    "player_look", "add_opacity_keyframe", "set_fades", "set_title_look", "set_text_style", "set_caption_look", "set_caption_track", "delete_caption_track", "save_caption_style", "delete_caption_style",
                    "textlab_change", "textlab_light", "storyboard_look", "add_colour_clip"},
            {"choosing-video", "vislab_pick_look", "textlab_pick_look", "list_transitions", "list_fonts",
                    "list_caption_styles", "vislab_looks", "textlab_looks", "vislab_layer_types",
                    "suggest_broll_placements", "list_effects", "avatar_part_choose", "list_broll", "storyboard_switch", "player_edit_group"},
            {"checking-errors", "check_project", "health_check", "relink_missing"},
            {"checklists", "propose_plan", "auto_chapters", "add_marker", "change_marker", "set_region", "chapters_from_markers", "list_markers", "ai_enhance",
                    "tag_broll_assets", "tag_library_media", "tag_sprite_cells", "label_sprite_cells", "storyboard_note"},
            {"transcribing-audio", "add_text_overlay", "set_text_words", "set_text_wrap", "set_timer", "set_project_options", "set_snapping", "set_caption_style", "toggle_captions",
                    "retime_words", "rename_clip", "rename_item", "rename_sprite_sheet", "name_pin", "rename_asset", "generate_transcript",
                    "correct_transcript", "synthesize_transcript", "vislab_rename", "set_slide", "storyboard_rename"},
            {"reading-transcript", "get_transcript", "find_words", "strike_words", "set_speaker", "style_words", "transcript_version", "add_transcript", "merge_transcripts", "ai_merge_transcript",
                    "analyze_narrative_structure", "describe_sequence", "get_project_state", "list_rows", "get_item", "list_items", "list_links",
                    "get_slide", "help_topic", "joybrush_describe", "textlab_describe", "vislab_describe", "avatar_describe", "avatar_pins", "avatar_characters", "avatar_card", "avatar_scenes", "storyboard_now", "storyboard_explain"},
            {"inspecting-files", "list_library", "rename_library_item", "move_library_items", "trash_library_items", "pin_library_items", "save_to_gallery", "tag_project", "sort_library", "earlier_copies", "save_file", "web_copies", "read_file", "share_item", "open_ai_app", "open_library_item", "new_project_from", "list_media", "add_media",
                    "find_library_media", "joybrush_drawings", "joybrush_layers", "more_tools",
                    "describe_sprite_sheet", "set_sprite_grid", "slice_sprite_sheet", "export_sprite_frames", "align_sprite_cells", "vislab_save_as", "vislab_parts", "vislab_save_part", "vislab_to_studio", "textlab_rename", "textlab_export", "textlab_to_studio",
                    "textlab_save", "avatar_save", "avatar_open", "avatar_scene_open", "avatar_from_drawing", "avatar_to_studio", "player_share", "player_edit_in_studio", "player_rename", "player_move", "player_show_in_library", "storyboard_send", "player_save_new"},
            {"inspecting-video", "look", "looking", "describe_clip", "recording", "capture_describe", "take_photo", "set_camera", "set_camera_film", "set_stamp", "teleprompter", "camera_bubble", "set_clip_speed",
                    "player_now", "player_info", "player_save_frame", "player_save_sound", "player_screen_off", "player_sleep_timer",
                    "player_speed", "player_undo", "player_play", "textlab_play"},
            {"listening", "voice_recorder", "vislab_play", "make_voiceover", "fix_audio", "treat_stretch", "set_audio_volume", "set_audio_fade", "set_audio_mix", "set_sound_group", "crossfade_sounds", "mark_beats", "align_sounds", "set_ducking", "hear_rows",
                    "set_volume_point", "set_clip_muted", "set_clip_keep_pitch", "avatar_mic"},
            {"painting", "joybrush_draw", "joybrush_brush", "joybrush_brush_knobs", "joybrush_tune_brush", "joybrush_make_brush", "joybrush_frames", "joybrush_undo", "joybrush_guides", "joybrush_fingers",
                    "joybrush_paper", "joybrush_select", "joybrush_trace", "joybrush_picture", "joybrush_place_picture", "joybrush_send_board", "joybrush_send_to_studio", "cut_out_picture", "cut_out_person", "design_picture", "author_sprite_animation",
                    "apply_sprite_proposal", "place_sprite", "sprite_to_gif", "bake_sprite_sheet", "build_sprite_rig", "add_vislab_look", "add_textlab_title", "set_sprite_playback", "edit_sprite_animation", "set_sprite_options",
                    "apply_avatar_rig", "author_avatar_rig", "avatar_stage", "avatar_pose", "avatar_mouth_sheet", "avatar_mouth_sound", "avatar_pin_follow", "avatar_pin_add", "avatar_pin_name", "avatar_rig_part", "avatar_control", "avatar_part_edit", "avatar_scene_look", "avatar_scene_cast", "avatar_scene_place", "avatar_scene_shot", "avatar_stance", "avatar_colours", "avatar_look", "avatar_take", "studio_add_character",
                    "character_act_from", "character_bake_acting", "add_motion", "set_text_animation", "vislab_float",
                    "generate_slide"},
            {"showcasing-video", "export_video", "export_project"},
            {"having-idea", "new_studio_project", "storyboard_new"},
            {"arranging-clips", "put_room_on_home_screen"},
    };

    private static final Map<String, String> BY_TOOL = new HashMap<>();

    static {
        for (String[] row : TABLE) for (int i = 1; i < row.length; i++) BY_TOOL.put(row[i], row[0]);
    }

    /** The animation that shows {@code tool} running, or null for a tool with its own show (or one not on the table). */
    @Nullable
    public static String forTool(@Nullable String tool) {
        if (tool == null) return null;
        String t = tool.trim().toLowerCase(Locale.ROOT);
        String a = BY_TOOL.get(t);
        return a != null ? a : quickEdit(t);
    }

    /** The player's quick edits (PTK-1) are named player_edit_<id>, one per tool, made from their catalogue. */
    @Nullable
    static String quickEdit(@NonNull String t) {
        if (!t.startsWith("player_edit_")) return null;
        String id = t.substring("player_edit_".length());
        if (id.startsWith("look_")) return "color-grading";
        if (id.equals("clean_voice")) return "listening";
        if (id.equals("steady") || id.equals("lock_eyes")) return "inspecting-video";
        if (id.startsWith("turn_") || id.startsWith("crop_") || id.equals("straighten")) return "arranging-clips";
        if (id.equals("shrink") || id.equals("gif") || id.equals("loop")) return "showcasing-video";
        if (id.startsWith("speed") || id.equals("slow_mo") || id.equals("timelapse")) return "inspecting-video";
        return "cutting-film";
    }

    /**
     * The animation for the agent's "working" line: a tool's name as the chat shows it ("split clip", "Step 2 of up to
     * 8 · split clip", "looking"), or null when the line is a tool's own progress words (those go by their words).
     */
    @Nullable
    public static String forTask(@Nullable String task) {
        if (task == null) return null;
        String t = task;
        int dot = t.lastIndexOf('·');
        if (dot >= 0) t = t.substring(dot + 1);
        t = t.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        return BY_TOOL.get(t);
    }

    /**
     * The kind of thinking your words ask for (owner, 12-04: "different types of thinking"): ideas fly round him for
     * something creative, he weighs the A, B and C cards for a choice, holds two screens side by side to compare, unrolls
     * the scroll for something to read or sum up, writes a checklist for a plan or many steps. Null: his plain thinking.
     */
    @Nullable
    public static String thinkingFor(@Nullable String asked) {
        if (asked == null) return null;
        String t = " " + asked.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ") + " ";
        if (has(t, " idea", " ideas", " brainstorm", " suggest", " inspire", " creative", " come up with", " invent",
                " name for", " title for", " what could", " what should i make")) return "brainstorming";
        if (has(t, " compare", " comparing", " versus ", " vs ", " better ", " difference", " before and after"))
            return "comparing-videos";
        if (has(t, " which ", " choose", " pick ", " or the ", " option", " decide")) return "choosing-video";
        if (has(t, " plan", " steps", " step by step", " checklist", " list of", " organise", " organize",
                " every ", " all the ", " batch")) return "checklists";
        if (has(t, " read ", " summar", " transcript", " what did", " what was said", " explain", " tell me about",
                " look through", " review")) return "reading-transcript";
        return null;
    }

    private static boolean has(@NonNull String t, @NonNull String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }
}
