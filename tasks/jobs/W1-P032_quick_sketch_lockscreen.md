# W1-P032 JoyBrush: Quick sketch from the lock screen

State 2026-12-09: built, cloud-green (see the roadmap/POINTS row), lock-screen pen check owed after the rush.

## What the person gets
A row in JoyBrush's More menu, Pen group: "Quick sketch from the lock screen" (off by default, tick when on).
When on, Joy Creator answers Android's "new note" request (the pen tap on a locked screen once Joy Creator is the
phone's Notes app) and offers a "Quick sketch" app shortcut. It opens a small fresh board straight away, over the
lock screen. The phone stays locked, and only the drawing is reachable. It is saved in the normal JoyBrush list as
"Quick sketch 2026-12-09 14-05" (date and time). Back or the screen turning off ends it, saving the drawing.

## How
- `joybrush-android/.../quicksketch/`: `QuickSketchPolicy` (decisions), `QuickSketchName` (names), `QuickSketchSwitch`
  (enables the alias and the shortcut through PackageManager), `QuickSketchActivity` (thin door).
  Tests: `QuickSketchPolicyTest`.
- `app/src/main/AndroidManifest.xml`: `QuickSketchActivity` (showWhenLocked, turnScreenOn, never dismisses the keyguard)
  and the `QuickSketchNote` activity-alias (CREATE_NOTE filter, `enabled=false` until the row is switched on).
- `JoyBrushActivity`: a locked flag on the existing launch path (`EXTRA_LOCKED`). While set: shows over the lock screen,
  every other screen is refused (`startActivity`/`startActivityForResult` overrides: Library, file pickers, export,
  share, Studio hand-off), the Files rows are hidden, the settings row is hidden, the screen is not kept on, and
  `onStop` finishes it.
- No new permission; `app/src/play/AndroidManifest.xml` untouched (it removes FadCam's static shortcuts file, so the
  shortcut is a dynamic one).

## What was left / not proven
- Nothing was tried on a phone. Owed: on the Note 20, Joy Creator set as Notes app, switch the row on, lock, tap with the
  pen: does the board open over the lock screen, can a stroke be drawn, does Back/screen-off save it, is the phone still
  locked afterwards, and are Library/export unreachable?
- Samsung's own "Screen off memo" cannot be hooked; this works only through the Notes role and the shortcut.
- Buttons in the editor that start other screens are not greyed while locked; they show "Unlock your phone to do that".
- A first-time person who has not chosen the Joy Creator folder gets no sketch (the door closes quietly).
