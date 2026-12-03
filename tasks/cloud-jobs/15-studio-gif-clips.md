# Job 15: animated GIFs in Studio play as a looping clip, like a sprite cycle (owner, 12-02)

**Today:** Studio treats a `.gif` as a still picture (`FaditorEditorActivity.isImageName`, `ImageMime` sniffs "GIF"). There is no GIF
frame decoder anywhere in the app, so only the first frame shows. Sprite clips already loop and ping-pong, with frame timing
(`ui/faditor/sprite/`: `SpriteOverlayItem`, `SequenceTiming`, `SpriteFrameResolver`, `DopeSheet`).

**His words:** "load animated GIFs into Studio and have it be a clip that plays much like a sprite cycle would ... loop the frames
or ping pong in its drawer, set the frame rate, and grab the carets in or out to manually have a range of when it starts and finishes,
so that if you adjust the frame rate, those will shrink in and then you can move them. If the frame rate is locked, the start and end
of the loop will move together. Within the range you can extend the range, which is the ribbon, with the checker flags, much like the
rest: start here, end here, or expand the whole range. GIFs are coming back into style."


**Owner, 12-02 (later): make it animation-agnostic.** "The GIFs in both Studio and JoyBrush should use all the same UI plumbing
that the animation does, so it seems animation agnostic to the user. And maybe to the program as well, if it just sees it like another
sprite sheet: import and export GIFs, move them over, have them in video, have them in VisLab for effects on effect cards or particle
cards."
So: **a GIF is imported as an ordinary sprite-sheet asset** (the app's existing sprite-sheet format and Library row, with per-frame
timing), and from then on it's just a sprite. It uses the same drawer, the same loop/ping-pong, the same frame rate, the same carets.
There's no GIF-only UI or GIF-only player anywhere. **Export too:** any sprite sheet or sprite clip can be exported as an animated GIF
(a small licence-compatible encoder; host-test a round trip). Sending between rooms uses the existing send/move paths.

**Build:**
1. **Decoder:** a small pure-Java GIF decoder (all frames, per-frame delays, disposal methods, transparency, a looping flag).
   Use a licence-compatible source (Apache 2.0 or MIT, credited in the third-party notices) or write it. Host tests on tiny GIFs
   committed as test fixtures: frame count, delays, disposal and transparency. Show they fail before the decoder exists.
2. **A GIF becomes a sprite clip:** importing an animated GIF (the Add sheet and drag-in) makes a sprite-style item whose frames come
   from the GIF, with no loose PNG frames dumped in the user's folder. Decode into memory or the app cache; the project keeps a
   reference to the .gif. Default frame rate from the GIF's own delays. A one-frame GIF stays a still picture.
3. **The drawer:**
   - Loop or Ping-pong.
   - A frame-rate control, with a lock.
   - In and out carets on the clip's frames.
   - **Timing rules:** changing the frame rate keeps the frame range, so the range's time length shrinks or grows. With the frame
     rate locked, dragging moves start and end together. The ribbon with the checker flags (start here / end here / expand to the
     whole range) works as on the other timed items.
   - Pure timing logic gets host tests.
4. Preview and export match: same frames at the same times, checked with an export-frame test.

Reuse the sprite clip code paths; don't build a second animation player. Follow the house look, hover labels, and one undo step per
action. Compile the app and run the Studio suites.

**Phone check owed:** import a looping GIF; it plays; ping-pong; change the frame rate with and without the lock; set a range;
export and compare.
