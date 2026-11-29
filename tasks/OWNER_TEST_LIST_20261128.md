# What to try this week (build ececb1d81, 11-28)

Everything below is in this build. Tick what works, and note what feels wrong. Your notes next Friday steer the next round.

## Before you install on the Note 20
- **Save and close any drawing first** (press Home in JoyBrush): an install closes the app.
- **Never uninstall.** That wipes your projects. If the phone says "App not installed", stop and tell me; don't uninstall.
- **First start after the install:** the app moves your old FadCam folders into the Joy Creator folders. It copies them,
  checks every file, and only removes the old copy on the next start. Allow "all files" access if it asks. The log is in
  `.joycreator/` in your Joy Creator folder.

## Studio
- [ ] **Sprite transform box:** add a sprite, set a keyframe, then move and rotate it. The box stays on the sprite.
- [ ] **Sprite effects:** hold a sprite to open its drawer, tap the **Effects** tab, and add Invert. The preview and the export
  both show it. (The Effects tab's look has not been seen by anyone yet.)
- [ ] **Ping-pong:** clip → Loop → Ping-pong → Extend. It plays backward, and the total time includes the extension.
  Jump to time inside the extension lands on the right frame.
- [ ] **Picture-in-picture sound:** two overlapping PiPs with Include audio on play together, and nothing runs past the end.
- [ ] **Tablet and sideways layout:** turn the phone sideways (or use the tablet). Back, the pin and the name sit at the start of
  the play row, and Export and Joybot at its end. There's no top bar or black strip. Upright on a phone, it's unchanged.
  Rename a project to something really long: the name should end in "...".
- [ ] **Puppets:** pin a figure, tap the puppet badge, drag a pin. The figure keeps its shape; replay the take.
  (Known: a lone Dangle pin with no bone doesn't swing yet.)
- [ ] **Motion blur:** the card has an on/off icon, hold to peek, "Export only", and the exact frame shown when stopped.
  Characters blur with their own movement.

## JoyBrush
- [ ] **Proto Pencil 2** (Pencils shelf, beside Proto Pencil): a light press stays grey, and it only goes black with a firm press.
- [ ] **Whole lines eraser** (Erasers shelf): one stroke across lines removes them, and one Undo brings them back.
- [ ] **Erase through the middle of a line:** you get two lines.
- [ ] **Make editable lines:** lasso some paint → More → Make editable lines. The paint stays under the new lines for now
  (removing it in the same step is next week).
- [ ] **Brush editor:** the pen monitor, the A/B shapes and the live test area, with your pen.

## Avatar Studio (still being built this week)
- [ ] **Perform** shows only the character; the chip rows are faded and the text is Studio-sized.
- [ ] **Scenes:** walk a character across a scene; Send to Studio arrives as separate layers.
- [ ] **A voice on a take.**

## Decisions only you can make
- **Length-change picks** page (what happens to the layers above when a transition or trim changes the length).
- **Store basics:** app ID, privacy email, Play account.
