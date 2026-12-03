# Job 16: open an animated GIF in JoyBrush as an animation (owner, 12-02)

**His words:** "We should have a GIF be able to be loaded into JoyBrush, and it would load in like an animation with an animation
board and all the frames."

**Depends on:** job 15's GIF decoder. If it has landed, reuse it; if not, put the decoder in a shared module both can use (no duplicate).

**Build:**
1. JoyBrush import (the existing Import / open picture path) accepts an animated GIF. It creates a new animation drawing sized to
   the GIF, with one frame per GIF frame on the animation board (the existing clips / timeline-board structure), each frame's timing
   from the GIF delays, and the loop setting kept.
2. Frames go in as ordinary editable paint frames, so the user can draw over them.
3. Large GIFs: a sensible frame cap with a plain-English message if exceeded. Never a crash or a technical error.
4. Host tests for the conversion: frame count, timing and size. Show they fail before the code exists.

Compile the app and run JoyBrush suites. **Phone check owed:** open a GIF; the board shows all frames; it plays back at the right speed.
