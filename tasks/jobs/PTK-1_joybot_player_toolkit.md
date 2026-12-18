# PTK-1: Joybot player toolkit (quick edits from the player, never opening Studio)

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** player-toolkit side session (Claude Opus 5.5)  ·  **Checked:** 2026-12-17 against `43717bbb5`

## Why it matters (for the user)
A bad recording made good, and quick edits done, straight from the video player: tap a button (or ask Joybot), get a
new copy beside the original. Owner 12-17: "Let's get all the lowest hanging fruit first and then the rest!"

## Rules (owner, 12-17)
- Every edit makes a NEW copy beside the source in the Library, named by what was done
  (`<name> - trimmed.mp4`, `<name> - B&W.mp4`). The original is never overwritten.
- Reuse Studio's engines: FFmpeg (`ffmpeg-kit-full-6.0`, LGPL: no x264, no vid.stab; H.264 through
  `h264_mediacodec`, then `mpeg4`; no OpenH264 in the build either, checked 12-17; `deshake` is there), Clean-up `Do it all` (VOX-1/2), face tracking, looks.
- Each tool is a button in the player (the edit strip, plus the two 🏁 flags) and a Joybot action. Joybot holds ⋮.
- A tool with a value shows a slider in the chat; while it is dragged the chat goes see-through except the slider,
  so the video shows; simple tools are a button, or asked in words.
- After several edits on one file Joybot offers: keep original + final (remove the in-between copies), only the
  final, or don't touch anything. Removals go to Recently deleted, and only files this chain made are touched.
- One Undo = one step: Undo of an edit moves its new copy to Recently deleted and the player goes back.

## Done when
- [ ] Batch 1 (PTK-1 .. PTK-10) built, emulator-proven, Note 9 proof through the queue, STATE rows.
- [ ] Batch 2 (PTK-11 ..) built and proven the same way.
- [ ] Owner tries it on his own recordings (PTK-o).

## Plan (how it is built)
- `ui/player/edit/` (new, small files):
  - `QuickEdit` (pure): every tool as data: id, chat label, words, hint, name tag, value (slider min/max/step/default
    and what the slider previews on the player).
  - `EditRecipe` (pure): the FFmpeg arguments for one edit (filters, encoder fallback list, audio handling).
  - `CopyNames` (pure): the new copy's name from the source name and the tag (keeps the extension, strips nothing).
  - `ShrinkPlan`, `SilencePlan` (pure): bitrate for a target size; keep-ranges from `silencedetect`.
  - `EditTrail` (pure + prefs store): which copy came from which, so cleanup only ever touches this chain.
  - `QuickEditRunner` (Android): probe, run FFmpeg into the cache, save beside the source through `JoyFolder.addFile`,
    progress on the player, the new card back (`FolderReader.placedItem`).
- Player: an Edit button opens a strip of tool buttons; 🏁 delete before / after here beside the wave bar.
- Joybot: one app action per tool (`player_edit_<id>`), chips in `PlayerIdeas`, a slider bubble in the chat
  (`ChatSlider`, with `SoloView` fading everything else while dragging), and the three-way cleanup offer.
- Tests: JVM harness `run-quickedit.sh` (names, recipes, trail plan, shrink maths, silence plan), fail-first;
  emulator script `ptk_player_tools`; Note 9 queue entry.

## Where it stands
- 12-18: batch 1 built on `claude/ptk1-player-toolkit-r` (rebased over LIB-m 13ec7bfc7) and landed on `joy-creator`
  (see STATE "Player quick edits"). 25 tools + LIB-m's Save frame / Save sound pills in the strip; Joybot's chat row,
  groups, slider cards, the chat stepping aside while dragging (SoloView), the tidy offer after three edits.
- Proof: JVM QuickEditTest 246/0 + QuickEditFfmpegTest 36/0 (every recipe on the PC's FFmpeg); cloud Studio 399/0,
  joybot suites green; emulator `ptk_player_tools` 15/15 (run 50232188067), control on old code 15 of 16 fail.
- Not yet: copies made on a phone (the x86 emulator build has no FFmpeg). Phone queue entry
  `tools/phone-checks/ptk_player_tools_queue.ps1`: runs 1-3 stopped on script problems (rows not slid, clip ended,
  a stale media entry); run 4 (`ptk1-player-tools-any-r4`, APK 4fcd11983) queued 12-18.
- PTK-chat closed (-5). PTK-core, PTK-trail, PTK-1..10 close on the phone pass.

## What is left
- [x] PTK-chat (12-18, emulator)
- [ ] PTK-core, PTK-trail (phone pass)
- [ ] Batch 1: PTK-1 clean voice, PTK-2 🏁 before/after, PTK-3 cut out a bit, PTK-4 silences, PTK-5 turn/straighten,
      PTK-6 crop to a shape, PTK-7 B&W + five grades, PTK-8 shrink to send, PTK-9 GIF/loop, PTK-10 speed
- [ ] Batch 2: PTK-11 steady (deshake), PTK-12 lock on my eyes, PTK-13 crop follows the face, PTK-14 auto-fix,
      PTK-15 VisLab/TextLab looks, PTK-16 loudness/mute/music that ducks, PTK-17 captions, PTK-18 blur faces,
      PTK-19 logo/title card

## Files and traps
- Owned: `app/src/main/java/com/fadcam/ui/player/edit/**`, new `ui/faditor/ai/actions/PlayerEditActions.java`,
  new `ui/faditor/ai/joybot/ChatSlider.java`, `SoloView.java`, `PlayerEditIdeas.java`; small hooks in
  `PlayerActivity`, `PlayerHands`, `PlayerIdeas`, `ChatPane` (slider + follow-up chips only), `activity_player.xml`.
- The Studio pattern session holds `FaditorEditorActivity`, `FaditorPlayerManager`, `AudioLayerSync`: not touched.
- `VoiceCleanBake` is package-private: reached through a new public `VoiceCleanFile` in the same package.
