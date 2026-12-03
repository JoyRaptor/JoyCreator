# Job 04: screen recording with the front camera in landscape (owner, 12-02)

**His words:** "I tried to have it front facing, and I wanted to hold it in landscape mode to record. At first it wasn't rotating.
When I set it by default, forcing it into landscape mode, it stretched the aspect ratio of portrait into landscape so that my face
was completely distorted ... recording one aspect ratio in the other aspect ratio's resolution and then just squashing it. Also,
every time I pressed record, it would say, hey, do you want to start casting? ... an Android question every time I'm trying to hit
record. It got in the way."

This is the screen recorder with the camera bubble (FadRec): `app/src/main/java/com/fadcam/fadrec/` (`MediaProjectionHelper`,
`services/ScreenRecordingService`, `ui/FadRecHomeFragment`, `ui/TransparentPermissionActivity`) and the front-camera overlay.

**Fix three things, each with a host test where the logic allows one:**
1. **Rotation:** turning the phone to landscape must rotate the recording and the camera bubble, with no forced setting needed.
2. **No squash:** the recorded size must match the screen's current orientation (width/height swapped in landscape), and the
   camera bubble keeps its own aspect ratio (crop, never stretch). Put the size and aspect maths in a small pure class with tests:
   portrait→landscape swaps the recording dimensions, and a 4:3 or 16:9 camera frame drawn into a bubble keeps its ratio.
3. **Ask once:** Android requires the screen-capture consent, but the app must keep the granted projection for the whole session
   (several recordings in a row) instead of asking on every Record. Ask again only when Android has revoked it. Note what
   Android 14+ allows here (a new consent per MediaProjection session) and reuse one projection across takes where possible.
   If the platform truly forces a prompt per take, say so plainly in the result note.

Compile the app. **Phone check owed (Note 9):** front camera, phone held sideways, record twice in a row. It should rotate, the face
should not be stretched, and the consent should appear at most once.
