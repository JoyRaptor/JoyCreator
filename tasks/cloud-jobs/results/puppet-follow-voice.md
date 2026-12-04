# Puppet: a pin follows a voice (finish ledger C4, 12-04)

## What was missing
A picture rig could only be posed by hand. Face and voice driving existed in Avatar Studio only.

## What is built (the voice half)
- Puppet tab, Selected: a **Follow voice** block on every ordinary pin (not Dangle or Stiff). Pick how far
  (A little, Medium, A lot) and press Down, Up, Left or Right. The pin travels that way while the sound under the
  picture is loud and comes home when it is quiet.
- It listens to the sound layer covering most of the picture (muted layers are skipped).
- The result is ordinary keys: scrubs, exports, can be edited by hand, **one undo step**. Pressing again replaces the
  take. Other pins keep their pose or animation.
- Code: `puppet/PuppetVoiceDrive.java` (plain Java), the rows in `tools/PuppetDrawerTabs.java`,
  `puppetFollowVoice` in the editor, strings in `strings_puppet_voice.xml`.

## Proof
- `PuppetVoiceDriveTest` in `run-puppet.sh`: failed first on the old code (`puppet-voice-fail-first.txt`); all pass.
- Phone check owed: rig a picture, put a voiceover under it, press Down on a jaw pin, play and export.

## Limits
- Only sound **layers** are heard, not the sound of a video clip.
- At most two minutes per press.
- Another pin's *curved* (eased) move can change shape slightly between the new keys; its values at its own keys stay.
- The thinning in `MeshPoseTrack.simplifyRange` (used by live recording) can drift further than its tolerance,
  because each removal is judged only against its neighbours. Follow voice does not use it. Worth a look.

## Face driver: not built, written up for the next session
The camera side already exists: `cc.joycreator.avatar.face.FaceDrive` turns a face sample into named signals
(`mouth`, `jaw`, `browInner`, `smile`, blink, gaze, head `turnX/turnY/roll`). A picture rig needs:
1. **A follow setting per pin**: signal name, direction (dx, dy) and reach. New optional fields on `PuppetPin`
   (copy, JSON, old projects unchanged).
2. **A face take in Studio**: open the front camera from the Puppet tab (Recording scope), play the timeline, and
   sample `FaceCapture` through `FaceDrive.apply` at 30 a second. Reuse Studio's record button and the Avatar room's
   camera permission flow; do not build a second recorder.
3. **Bake**: for each pin with a follow setting, turn its signal into a 0..1 track and write keys exactly as
   `PuppetVoiceDrive.drive` does (move its shape-keeping thinning into a shared method). One undo step per take.
4. **Head turn**: `turnX/turnY` drive two directions at once, centred on the first sample (as `FaceDrive.zero` does).
Needs the phone's camera for acceptance (Note 9).
