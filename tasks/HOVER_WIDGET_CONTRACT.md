# The hover widget: everything it does today

The floating screen recorder: a small tab that sits over any app, opens a menu to record, draw on the screen, float your webcam and
show a visualiser. It is the reason this project exists (owner, 12-22), so this list is a promise: **nothing on it may be lost.** A
rebuild may add, and may do a thing in fewer touches; the old widget stays selectable until the owner says the new one is better.

- Written from the code at 98f751b54 (12-22). Pictures: `tasks/screens/hover-widget-20261222/`.
- Every line has a number. A line is proved by the test that names it (`@Covers("T1")` in
  `app/src/androidTest/java/com/fadcam/fadrec/ui/`), run on a cloud emulator by `.github/workflows/hover-widget.yml`.
- **(hand)** = an emulator cannot show it; it needs a real phone and a person.
- `tools/check_hover_contract.py` fails when a line has neither a test nor **(hand)**, or a test names a line that is not here.

## Start, stop, notification

- **S1** The Overlay pill in the Capture lobby (and the switch on the classic screen-recorder home) puts the widget up and takes it down.
- **S2** Without "display over other apps" it explains why, opens Android's page, and starts by itself when you come back with a yes.
- **S3** (hand) The real Android permission page, tapped by a person.
- **S4** It stays up over every app, and Android restarts it if it is killed.
- **S5** Its notification stays while it runs, names the project, says whether drawing is on, and opens the app when tapped.
- **S6** The notification's Hide / Show button hides the tab, menu, drawings and side tabs, and brings them back.
- **S7** The notification's other button closes the widget.
- **S8** Closing saves the drawing. The next start opens the same project with everything still in it.

## The tab

- **T1** A small tab on the right edge, halfway down. One tap opens the menu, one tap closes it.
- **T2** Drag it anywhere; the menu goes with it.
- **T3** Let go near any of the four edges and it snaps to that edge: upright at the sides, lying down at top and bottom.
- **T4** Let go in the middle and it stays there.
- **T5** The menu opens on the side with room, beside the tab, and stays on the screen.
- **T6** Red while recording, orange while paused, plain otherwise. The colour can be switched off in settings.
- **T7** Its arrow turns to say which way the menu opens.
- **T8** With the menu closed, only the tab catches touches: the app below works as usual.

## The menu

- **M1** Webcam row: On / Off, and says which.
- **M2** Visualiser row: On / Off, and says which, also when it was closed elsewhere.
- **M3** Compact button: shrinks the menu to a small bar.
- **M4** Three sections that fold: Quick access (open at first), Project, Drawing tools (both folded at first).
- **M5** The compact bar can be dragged by its body, and the tab goes along.
- **M6** Every icon has a hover label or its word under it.
- **M7** The full menu can be dragged by any part of it, a row too, and the tab goes along (12-24). Too tall for the screen, it scrolls up and down and drags sideways.

## The compact bar

- **B1** Record / stop, pause / resume, webcam, turn, and back to the full menu.
- **B2** Turns between lying and standing; the choice is remembered.
- **B3** Compact or full is remembered the next time the widget starts.
- **B4** Shows the running time during a take.

## Recording

- **R1** One tap on Record closes the menu first, so it is not in the picture, then asks Android for the screen and starts the take.
- **R2** (hand) Android's own "start recording?" screen, tapped by a person, and a real take with sound on the phone.
- **R3** During a take the menu shows Stop, Pause (Resume when paused) and the running time.
- **R4** While paused the time stands still and says so.
- **R5** Opening the menu pauses the take and closing it goes on, so the menu stays out of the video. A pause you made yourself is not undone. Can be switched off in settings.
- **R6** After Stop the menu is ready to record again.
- **R7** The recording's own notification has Stop and Pause / Resume.
- **R8** (hand) Without microphone permission it still records, without sound.
- **R9** (hand) Dual recording: the webcam also goes to its own file beside the screen's.
- **R10** A Start pressed while the last take is still being closed films as soon as it is closed, and not when it was pressed on the widget and the widget was closed meanwhile.
- **R11** A widget opened in the middle of a take shows that it films.

## Drawing on the screen

- **D1** Off at first: touches go to the app below and the drawing tools are grey. On: a finger or pen draws.
- **D2** Switching off keeps the drawings on screen.
- **D3** Hide drawings: gone from the screen, not deleted; pinned layers stay. Show brings them back.
- **D4** Pen in red, blue, green, yellow, white and black.
- **D5** A palette of 24 more colours. Picking a colour picks up the pen.
- **D6** Four widths, each thicker than the last.
- **D7** Eraser: rubs out what it touches on the layer you are on, and leaves other layers alone.
- **D8** Undo and redo, with how many steps are left on each.
- **D9** Clear all empties the page; one undo brings everything back.
- **D10** A black or white board behind the drawing, or none (the app below shows).
- **D11** (hand) A real S Pen draws too.

## Text, shapes, moving things

- **O1** Text: a full-screen editor opens; what you type lands on the screen.
- **O2** Its editor has colour, size, bold, italic, left / centre / right, a white or black background, Done.
- **O3** Tap the pencil under a selected text to change it; Delete there removes it.
- **O4** Shapes: rectangle, circle, arrow, triangle, star and line, filled or outlined, in six colours.
- **O5** Select: a tap picks a thing, a tap on another picks that one, a tap on nothing lets go.
- **O6** Drag a picked thing to move it.
- **O7** The side handles make it bigger and smaller.
- **O8** The top handle turns it.
- **O9** While drawing, holding a finger on a thing picks it up to move; a tap on it selects it.
- **O10** Snap guides: lines appear at the middle and the safe edges and pull gently; a switch turns them off.
- **O11** Undo takes back an added or deleted text, an added shape, a move, a size and a turn, one step each; redo puts them back, also after the widget was closed.
- **O12** The handles catch a fingertip: a finger 20 dp beside one still takes hold of it.
- **O13** The background of words is behind them, set left, middle or right (12-24).

## Layers

- **L1** The Layers panel floats, opens from the menu, can be dragged by its grip, and closes.
- **L2** Add a layer; tap a layer to draw on it; the menu says which one you are on.
- **L3** Show / hide a layer.
- **L4** Lock a layer: nothing draws on it, and the menu shows the lock.
- **L5** Pin a layer: it stays when the drawings are hidden.
- **L6** A see-through slider for each layer.
- **L7** Rename a layer.
- **L8** Delete a layer (never the last one); undo brings it back.
- **L9** Hold the grip and drag to change the order.
- **L10** Shrinks to a small "Layers" tab on the edge that can be dragged, snaps to any edge, and opens the panel again.

## Pages

- **P1** The Pages bar floats, opens from the menu, can be dragged, and closes.
- **P2** Add a page; tap a page to go to it; each keeps its own drawings, layers and undo. The menu says which page of how many.
- **P3** Rename a page.
- **P4** Delete a page (never the last one).
- **P5** Hold the grip and drag to change the order.
- **P6** Shrinks to a small "Pages" tab, like Layers.

## Projects

- **J1** Drawings save by themselves, as a project in Documents / Joy Creator / Screen drawings, named with the date and time.
- **J2** The menu shows the project's name and description; tap to change both.
- **J3** The project list shows each one's picture, name, description, size and date, newest first; tap to open.
- **J4** New project from the list. The old one stays.
- **J5** Delete one, after a question. Delete all, after a question, then a fresh one starts.
- **J6** Projects from FadCam's old folder still open.
- **J7** Open another drawing or page and the menu shows its own board, pen, colour and width (12-24).

## The webcam bubble

- **W1** Floats over any app with the live camera. Drag it anywhere.
- **W2** The corner handle makes it bigger and smaller, never smaller than a thumb, never bigger than the screen. The handle shows when it moves and then fades.
- **W3** A tap shows its buttons; they leave by themselves after a few seconds.
- **W4** Close.
- **W5** Shrink to a small round button that can be dragged; a tap opens it again where it was. The camera is off while it is small.
- **W6** Front / back camera.
- **W7** Lens icons for each lens the phone has.
- **W8** Turn by a quarter; mirror sideways; mirror upside down.
- **W9** Roundness, from square corners to a circle.
- **W10** (hand) (the face tracker crashes the emulator) Your avatar instead of your face: steps through your saved characters and back to the camera. Your own picture is never shown meanwhile.
- **W11** (hand) With an avatar: a clear background, so only the character floats.
- **W12** Remembers its place, size, camera, roundness and turns.
- **W13** Joybot can shrink it, grow it, and send it to any corner.
- **W14** Has its own notification, and closes itself without camera permission.
- **W15** (hand) Follows the phone when it is turned; the picture stays the right way up on a real camera.

## The visualiser

- **V1** Floats over any app and moves with the sound. Drag it anywhere.
- **V2** The corner handle makes it bigger and smaller.
- **V3** A tap shows its controls; they leave by themselves.
- **V4** Previous look, next look, or pick one from the list.
- **V5** Full screen and back. In full screen touches go through to the app below, and a small dot brings the controls.
- **V6** Says what it hears: microphone, the recording, or nothing.
- **V7** (hand) Hears the phone's own sound, after Android asks.
- **V8** Close. Remembers its place, size and look.

## Settings that belong to it

- **G1** Pause while the menu is open: on / off.
- **G2** Colour the tab while recording: on / off.
- **G3** The take's size, frame rate, quality, direction, sound source, splitting and the webcam's own file, in the recorder's settings.

## The fan (12-23, the owner's picks)

The fan does everything above too: `FanMenuTest`, `FanDrawTest` and `FanPanelsTest` run the same tests on it. The classic menu runs
them as well for as long as it can be chosen. The fan has no sections: its ring holds what is used most, two cards hold the rest.

- **F1** Slide out of the tab, let go on a button: one touch does it. The button under the finger says its name.
- **F2** One touch starts drawing with the pen in hand; one touch stops it, the fan leaves, and the app below gets its touches again.
- **F3** A touch on the app closes the fan, and the same touch works in the app.
- **F4** Sliding can be switched off in the recorder's settings: then a pull on the tab only moves it, and a tap opens the fan.
- **F5** Quiet: a black tab with a magenta arrow. Recording: the arrow swells red. Paused: the whole tab blinks yellow. Joybot can be the tab.
- **F6** From any corner every button is on the screen.
- **F7** The classic menu is one switch away in the recorder's settings, and back, while the widget is up.
- **F8** A take can be paused and stopped while drawing.
- **F9** The film shows the small tab and your drawing. The open fan holds the take, so it is not in the film (unless G1 is off).

## Faults it has today (none is a promise)

A rebuild fixes these. Nothing here is changed before the tests above exist. 1 to 7 were read in the code and are not proved;
8 to 14 were seen on the emulator on 12-22.

1. (mended) A layer's see-through was applied twice, so 50% looked like 25%.
2. (mended) Adding a shape could not be undone; neither could moving, sizing or turning a thing, or deleting words.
3. (mended) After the text editor closed, the drawing layer caught touches even if drawing was off.
4. (mended) A tap could pick a thing that was undone and was no longer there to see.
5. (mended) The board and tool buttons do not follow when another project is opened.
6. (mended) The handles are drawn 16 pixels big and could be caught only right on them; now a fingertip near one catches it.
7. (mended) Many of its messages are English only.
8. (mended) With the tab on the left edge, a tap on it did not close the menu: the menu's invisible margin lies over the tab.
9. (mended) With the tab in the middle, the open menu covered the tab completely, so there was nothing to close it with.
10. (mended) The full menu could not be dragged by its body; only the compact bar can.
11. (mended) The Snap guides switch said Off at first while the guides were on, so the first tap did nothing you could see.
12. (mended) Words aligned left or right with a background: the background sits beside the words, not behind them.
13. (mended) A shape picked with Select did not move when you dragged it, though words did. Holding a finger on the shape while drawing does move it.
14. (mended) At its smallest size the webcam bubble cut off its own Close button.
15. (mended) A visualiser box narrower than about nine tenths of the screen cut off its own buttons: Close goes first, then full screen and the phone's sound.
16. (mended) A shape you added did not show until something else was drawn or picked; words you changed or deleted likewise.
17. (mended) Its question boxes were hard to read on a phone in light mode; they are now the app's own dark boxes (pictures 23, 43, 50, 53).
18. (mended) While you wrote words, the keyboard lay over the size slider and half of every colour; the editor now sits above it (picture 33).
