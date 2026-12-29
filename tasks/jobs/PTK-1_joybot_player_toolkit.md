# PTK-1: Joybot player toolkit (quick edits from the player, never opening Studio)

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** player-toolkit side session (Claude Opus 5.5)  ·  **Checked:** 2026-12-17 against `43717bbb5`

## Why it matters (for the user)
A bad recording made good, and quick edits done, straight from the video player: tap a button (or ask Joybot), get a
new copy beside the original. Owner 12-17: "Let's get all the lowest hanging fruit first and then the rest!"

## Rules (owner, 12-17)
- **Superseded 12-18 by the recipe model (PTK-r, orchestrator for the owner):** an edit is a step of the file's
  recipe, played from ONE cached render per source; real files (named by what was done, `<name> - B&W - trimmed.mp4`)
  only on Save as new, Share, Shrink to send, GIF. The original is never overwritten. (Was: a new copy per edit.)
- Reuse Studio's engines: FFmpeg (`ffmpeg-kit-full-6.0`, GPL 3 or later: x264 is in it, as the Note 9 showed on 2026-07-02; no OpenH264, no vid.stab; H.264 through
  `h264_mediacodec`, then `mpeg4`; no OpenH264 in the build either, checked 12-17; `deshake` is there), Clean-up `Do it all` (VOX-1/2), face tracking, looks.
- Each tool is a button in the player (the edit strip, plus the two 🏁 flags) and a Joybot action. Joybot holds ⋮.
- A tool with a value shows a slider in the chat; while it is dragged the chat goes see-through except the slider,
  so the video shows; simple tools are a button, or asked in words.
- After three Save as new versions of one original Joybot offers: keep original + newest, only the newest, or don't
  touch anything. Removals go to Recently deleted, and only saved versions of that original are touched.
- One Undo = one step: Undo takes the newest step off the recipe and the player shows the version before it.

## Done when
- [x] Batch 1 (PTK-1 .. PTK-10) built, emulator-proven, Note 9 proof through the queue, STATE rows.
- [x] Batch 2 (PTK-11 ..) built and proven the same way.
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
- 12-22: **PTK-12 to PTK-19 built and proven on the Note 9** (queue `ptk-steer-words-looks-a29472dcc` 72 passed, 2 failed, then
  `ptk-talk-efbb38123` 11 passed, 0 failed: captions, music 12 dB quieter under the voice, title + logo, music look, Gold crown title; frames looked at). The first run (`ptk-faces-fix-captions-2bc2bd0a2`, 60/4) found two faults no PC test could:
  - **FFmpeg 6.0 (the app's) files a filter written `crop@fb0` under `fb0` alone**, so sendcmd steering reached nothing. That broke
    Lock on my eyes, Follow face, Blur faces, music ducking and **Steady it, which was closed 12-18 on a check that only looked for a
    version**: on the phone it cropped in and steadied nothing. `Steer.both` names each filter both ways; the bench now measures it
    (a shaken picture 10.88 -> 4.58 frame-to-frame).
  - **The app's FFmpeg has no `subtitles` filter.** Captions and title words are drawn by Android (`WordPicture`) and laid on as pictures.
  - The PC test refuses filters the phone lacks (`NOT_ON_THE_PHONE`).
  New: `AutoFix`, `CaptionCues`, `WordPicture`, `FaceBlur`, `MusicBed`, `TitleCard`, `LookOver`, `FramePipe` (pictures drawn in the app piped
  into FFmpeg), `Steer`. A recipe step can hold texts (a picked file, typed words, a look). Joybot's row stays at 14 with groups for
  Captions/title/blur and Sound; the strip still opens on the flags. Captions are burnt in; no separate subtitle file.
  The face clip is drawn by a script (`app/src/debug/assets/ptk/synthetic-face.mp4`): nobody's likeness.
  Known, not ours: Clean my voice can fail now and then with "Could not measure the loudness" (`VoiceCleanBake.run` reads FFmpeg's text
  from a callback that may arrive after FFmpeg returns; `session.getAllLogsAsString()` waits for it).
- 12-18 (3): **PTK-r recipe model + PTK-rl live look**, proven on the Note 9 (`ptk-r-bench-4af3dcda7` 57/57): see STATE
  "Player quick edits". `EditStack` (the recipe, `.joycreator/Edits.json`), `RenderCache` (one render per source,
  2 GB / 5%-free budget, LRU), `SpaceCheck` (2 GB stays free), `LiveLook` (the cheap tail: trims, turns, straighten,
  crops, B&W; `affine()` = FFmpeg's geometry), `EditStackStore`; player: `LiveEffects` draws it on the TextureView,
  `PlayerHolder.setMediaClipped` plays a trim, the Edited/Original pill; Save as new / Back to original in Joybot.
  The first phone run showed media3's `setVideoEffects` draws nothing here (as Studio found in August): the view
  draws it now. Emulator `ptk_player_tools` 15/15 on the landed code (run 50425990960).
- 12-18 (2): **PTK-p batch 1 + PTK-11 proven on the Note 9**: phone queue `ptk-p-bench-edf14c063` 45/45 through the
  debug bench `QuickEditBenchActivity` (`tools/phone-checks/ptk_bench_queue.ps1`; no taps, it runs every tool through
  the real `QuickEditRunner` on a video and a sound it makes and files in the Joy Creator folder, checks each copy, the
  tidy offer and the source). Bugs it found and fixed: a `saf:` link reused across FFmpeg runs (every edit on a folder
  file failed; Clean my voice hung), the Note 9's `h264_mediacodec` refused without `-pix_fmt nv12 -g <fps>` (copies
  were MPEG-4), the tidy offer listed every copy of the original (now only the chain's own steps). The swipe-driven
  queue entry `ptk_player_tools_queue.ps1` stays for the buttons, but horizontal swipes do not slide the rows on the
  Note 9 (run 4); the emulator script covers the buttons.
- PTK-11 Steady it: our own tracker (`ShakeTracker` block matcher + `SteadyPath` calm Gaussian path, per-frame
  shift and turn through FFmpeg sendcmd); FFmpeg's deshake barely helped (9.18 -> 8.90), ours 9.18 -> 3.60 (a still
  clip scores 2.40). PTK-12 Lock on my eyes and PTK-13 Follow face 9:16 / 1:1: `FaceTracker` (the Avatar room's
  MediaPipe model in VIDEO mode, every frame up to 30 a second, through an FFmpeg pipe) + `FacePath` (lock: move and
  turn so the eyes keep their usual spot and tilt, exact corner fit inside the zoom; follow: a calm glide inside the
  picture). PC: eyes wander 97.6 -> 7.0 px; follow keeps them in frame. Phone: run on a faceless clip, they read it
  all and say no face. **Owed: a phone pass on a clip with a face** (the owner's recording or a clip he OKs).
- 12-18 (1): batch 1 built and landed (see STATE "Player quick edits"); emulator `ptk_player_tools` 15/15 (runs
  50232188067, 50402219866), control on old code 15 of 16 fail. PTK-chat closed (-5).

## What is left
- [x] PTK-chat (12-18, emulator)
- [x] PTK-core, PTK-trail, PTK-1..10 (12-18, Note 9 bench 45/45)
- [x] PTK-11 steady (12-18, own tracker; Note 9 copy + PC calm)
- [x] PTK-r recipe edits, PTK-rl live look (12-18, Note 9 bench + JVM)
- [x] PTK-12 lock on my eyes, PTK-13 crop follows the face (12-22, Note 9 on a drawn face)
- [x] (12-22, Note 9) PTK-14 auto-fix, PTK-15 VisLab/TextLab looks, PTK-16 loudness/mute/music that ducks, PTK-17 captions,
      PTK-18 blur faces (FaceTracker reusable), PTK-19 logo/title card
- [x] PTK-p for the rest of batch 2 (12-22)
- [ ] PTK-o owner tries it

## Files and traps
- Owned: `app/src/main/java/com/fadcam/ui/player/edit/**`, new `ui/faditor/ai/actions/PlayerEditActions.java`,
  new `ui/faditor/ai/joybot/ChatSlider.java`, `SoloView.java`, `PlayerEditIdeas.java`; small hooks in
  `PlayerActivity`, `PlayerHands`, `PlayerIdeas`, `ChatPane` (slider + follow-up chips only), `activity_player.xml`.
- The Studio pattern session holds `FaditorEditorActivity`, `FaditorPlayerManager`, `AudioLayerSync`: not touched.
- `VoiceCleanBake` is package-private: reached through a new public `VoiceCleanFile` in the same package.
