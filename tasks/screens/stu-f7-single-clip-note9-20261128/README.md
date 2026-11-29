# STU-F7 single ping-pong clip, Note 9, 11-28 (build ec498c3f4): preview PASS, Jump to time still open
Project "Untitled 9" (stu-b3-talk.mp4, 18 s, ping-pong extended to 22 s), played from 0:00.
play_17_20_22_end.png: at 17 s the picture reads 17.37; at 20 s 15.77 (the backward leg); at 22 s 14.03 and playback STOPS there (no restart). Total time reads 00:22. Logcat: gapless=true.
backward_at_20600.png: timeline 20.600, picture 15.300 (18.0 - 2.6).
Before (0dd90399b): forward 0-17.9 s, then forward again from frame 0; total 00:18.
STILL OPEN, not this change: Jump to time 0:19 lands on 18.021 (jump_to_019_lands_18021.png). EditorTimelineView.seekToTimelineMs turns the time into a fraction of the SOURCE file, clamped at 1, so any timeline seek into a loop extension (Jump, likely a playhead drag too) lands on the clip's last frame.

FIXED 11-28 (build 5472ce139): Jump to time 0:19 lands on 19.000 and shows 16.967 (frame 509), the backward leg (jump_to_019_after_fix.png).
