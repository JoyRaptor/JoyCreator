# Job 01 result: pencil shading blanks squares

Branch `cloud-job/01-pencil-tiles-lost-47023082113`, based on `4a05e5c84`. Three commits:
`913282ad3` (A harness), `611a106e8` (B failing test), `c981bebe7` (B fix).

## In short

- **B (the media room never let go) is found and fixed.** The phone never told the drawing engine how much room pencil,
  watercolour and oil may take, so it had no limit at all.
- **A (the "duplicate after texture ownership" crash) is not found.** I built a way to run the real engine on the build
  machine and pushed thousands of pencil strokes through it. It never produced the duplicate. B removes the conditions the
  duplicate appeared under (about 420 MB held, with no limit), but that's a likely link, not proof. A needs the phone.

## B: what was wrong

The engine only lets old pencil paint "set" (it keeps the picture and lets go of the pencil's extra state) when a room
budget is set. The app set that budget in one place only: when the layer stack changed. That happens when you add, select
or delete a layer, undo, or open the Layers column. If you open JoyBrush with the Layers column shut (the default) and just
draw, the budget is never set. The engine then keeps its built-in default, which is "no limit". So the 11-28 session grew to
1116 MB and let nothing go. On a Note 20 the room should be about 341 MB.

The log line `… 0 tiles' dry water let go so far` was a red herring. That counter covers drying watercolour only, and pencil
has no water. Pencil's let-go path is the room budget (`setOldMedia`), and it never ran.

## B: what changed

- `joybrush/androidkit/.../JbCanvasView.kt`: the canvas now reads the phone's memory when it is created. The engine gets its
  room budget at that moment, before any stroke. The app's later updates still work as before. They are also never dropped
  any more during a graphics restart (`onGl(allowLost = true)`), since the budget is just a number. The bench's held budget
  (`mediaBudgetHeld`) works as before.

## B: the test that failed first, then passed

`joybrush-android/src/test/.../media/CanvasMediaRoomFromStartTest.kt` (Robolectric, an 8 GB phone). It creates a canvas
and checks its room and the engine's room before any layer action. On today's code it failed:

```
java.lang.AssertionError: the canvas's own idea of the room expected:<357913941> but was:<9223372036854775807>
```

(9223372036854775807 is "no limit".) After the fix it passes.

At engine level, `PencilShadingSessionTest.aLongDryMediaSessionLevelsOffAtTheRoom` runs 80 shading strokes wandering
across the page. Held memory never goes past the room, it levels off over the last 40 strokes, and old pencil paint sets to
make room. `withoutARoomTheSameSessionNeverLetsGo` shows the phone's state before the fix: the same session with no
budget only grows, and nothing is ever let go.

## A: what I did

- `joybrush/androidkit/src/test/java/android/opengl/GLES30.java` is a test-only stand-in for the graphics chip. It draws
  nothing, but it handles texture names the way a driver does. A deleted name stops being a texture, and new textures
  reuse freed names. So a texture let go while still in use shows up as another tile's texture, as on the phone. It can
  also refuse new textures now and then, like a phone short of graphics memory. The phone uses Android's real class. This
  one is only on the test classpath, and the whole androidkit suite still passes with it there (1412 tests, 0 failures;
  1408 before plus the new ones).
- `PencilShadingSessionTest` runs the real `GlPaintEngine` media path the way the atlas does. Each stroke writes the
  ground, the pencil stores and the look, then the stroke ends. It also adds random window loads that drop a stale payload
  in the middle of a stroke, a full room that sets old paint during a stroke, write-backs after the pen lifts, undo and
  redo, a small undo budget (so old steps are trimmed and their textures freed), and refused textures. That's 120 sessions
  of 60 strokes. After every stroke it checks that no texture is used twice and that every tile's texture still exists. It
  never found a duplicate. The prior fix for this message (`MediaStrokeChanges.addDrops`, 10-20) holds in every path I
  could model.
- **Why it may still happen on the phone:** paths I could not model without a device. These are the atlas's own slot
  writes and reserve calls (`MediaAtlas.writeTiles` / `reserveStores`), the media prewarm and file-print uploads, and driver
  behaviour under real memory pressure. The duplicate showed up at 420 MB held with no room limit. B stops that state from
  happening for pencil, so the crash may simply stop. That is a guess until the phone check below.
- **Next step for A if it comes back** (per the 10-20 lesson: a stress loop plus a diagnostic build): log every
  `recycleLayerTex(t)` where `t` is still a layer tile or is named by the open `mediaStroke`, with the stack trace. The
  first such line is the cause. The new host harness can then replay that path as a failing test.
- `UndoLog.Step`'s `require` was not touched.

## Phone check owed (Note 9)

1. JoyBrush with the Layers column **shut**, Proto Pencil at a bigger size, about 15 minutes of back-and-forth shading with
   `adb logcat -s JoyBrushMediaAtlas JoyBrushMedia JoyBrushTiles`. Expect the `media room: N MB held` number to level off
   near 256 MB on the Note 9, and `media room: … old tiles set to make room` lines to appear. There should be no
   `duplicate after texture ownership`, no `tile texture N lost`, and no out-of-memory.
2. Then run all the media brushes (pencil, watercolour, oil, knife) against same-hour main. This is the house rule for any
   change to the media room.
3. If the duplicate-owner error still appears, build the diagnostic described under A.

## Not done

- A's root cause, as above.
- No ROADMAP/STATE rows were edited. The reviewing session decides whether this lands, after the phone check.

## Receipts (this runner)

- `./gradlew :app:compileDefaultDebugJavaWithJavac`: passes.
- `./gradlew -p joybrush :androidkit:test`: 1412 tests, 0 failures (with the GPU stand-in on the classpath).
- `:joybrush-android:testDebugUnitTest`: `CanvasMediaRoomFromStartTest` failed before the fix and passes after it.
  `CanvasBoundSaveGuardTest`, `BrushLineActivityBindingTest`, `CanvasLoadAdmissionTest` and `WorkingSaveRestoreBindingTest`
  (the other suites that create a `JbCanvasView`) all pass. The full joybrush-android suite was not run.
