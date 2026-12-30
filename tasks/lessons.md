# Lessons Learned

## Handed-over work and Android render evidence

- A follow-up to finish a pasted takeover handoff is an execution request. Start at the live job
  card, verify the active source and claims, and continue the implementation from the exact handoff.
- Bind capture logs to the process that owns the operation. Studio preview runs in the app process
  and export runs in `:export`. Use actual latched PTS in the comparison and reject stale receipts.
- Compile the assembled GLSL on a real GLES implementation. Fake-GLES ownership checks can pass
  even when a language-reserved identifier prevents the shader from compiling.

## `MediaMetadataRetriever` is not thread-safe and must not be allocated per frame

**Pattern:** `android.media.MediaMetadataRetriever` holds a native parser tied to
a single data source. The framework documentation does not guarantee thread
safety; concurrent `setDataSource()` / `getFrameAtTime()` calls on the same
instance corrupt state or crash mediaserver.

**Problem:** Creating a new `MediaMetadataRetriever` for every still-frame
extraction or dimension probe is slow (native setup + file open) and leaks if
not released in a `finally` block. In export/transition paths that decode many
frames, the per-frame allocation also churns the GC.

**Rule:** Use one retriever per worker thread, never share across threads:
- For single-threaded composition building, a `ThreadLocal<MediaMetadataRetriever>`
  is enough. Acquire once per thread, switch `setDataSource()` when the URI
  changes, and release in a `try/finally` after the composition is built.
- For per-overlay retrievers (e.g. `BitmapOverlay` subclasses decoded by Media3
  on worker threads), keep the retriever as an instance field of the overlay and
  synchronize access with a private lock. This gives "one retriever per overlay
  instance", which is safe as long as Media3 does not call the same instance
  concurrently; the lock defends against that case.
- Always call `release()` and clear the reference. Missing `release()` leaks the
  native retriever and the underlying file descriptor.

**Trigger:** User reports slow exports, GC stutter during loop still-frame
extraction, or intermittent native crashes in `libstagefright` / `mediaserver`
when transitions or loop extensions are used.

## Avoid allocating `MaskFilter`/`Shader` objects inside per-frame render paths

**Pattern:** Android `Paint` helpers such as `BlurMaskFilter` and `LinearGradient`
allocate native objects. Creating them inside `onDraw()` / `render()` every frame
is a GC and native-allocation hot spot, especially for animated preview/export
overlays that run at 30 fps.

**Problem:** `WaveformStyleRenderer.drawFrame()` previously called
`new BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)` on every frame whenever
glow was enabled. The object was immediately attached to `glowPaint` and
eligible for GC after the frame, causing per-frame allocation pressure.

**Rule:** Cache the filter (or shader) as a field and recreate it only when the
input parameters change. Store the last parameters (`lastGlowRadiusDp`,
`lastDensity`) and compare before allocating. This preserves behavior while
eliminating per-frame allocation.

**Trigger:** Profiler shows frequent `BlurMaskFilter` allocations, or choppy
preview/export playback in a visualizer/effect that uses glow, shadows, or
gradients.

## BitmapOverlay texture cache requires a fresh Bitmap per frame

**Pattern:** `androidx.media3.effect.BitmapOverlay.getTextureId()` keys its
upload cache on `bitmap != lastBitmap || bitmap.getGenerationId() != lastBitmapGenerationId`.
`Bitmap.getGenerationId()` is bumped only when the underlying native memory is
REALLOCATED — NOT when pixels are mutated in place via `Canvas.drawXxx()`.

**Problem:** If your `BitmapOverlay` subclass keeps a single `Bitmap` field and
draws into it every frame (returning the same instance), the first frame uploads
to the GL texture, and every subsequent frame hits the cache and re-samples the
stale texture. The export then shows the first frame frozen for the rest of the
file. The Media3 pipeline logs nothing; this is a silent correctness bug.

**Rule:** Return a NEW `Bitmap` from `getBitmap(long pts)`. Either:
- `Bitmap result = Bitmap.createBitmap(scratch); return result;` (allocates
  per frame, ~8 MB/frame for 1080p), OR
- bump the generation id by mutating via `setPixel` on a sub-pixel, OR
- switch from `BitmapOverlay` to a custom `TextureOverlay` that owns a GL texture
  and updates it in place (no bitmap round-trip).

When using the per-frame allocate pattern, recycle the previous returned bitmap
at the start of the next `getBitmap()` call (after the texture has been
uploaded) to keep native memory bounded.

**Trigger:** User reports "no overlays / no text / no captions in exported video"
despite a clean compile and no errors in logcat. The overlay is being created,
the GL effect is being added, but the texture is never updated past frame 1.

## GLSL uniform stripping on Adreno — declare in `main()` OR make it `const`

**Pattern:** The Adreno 650 GLSL compiler (and many mobile drivers) aggressively
strips `uniform` declarations that are never referenced in `main()`. If the
shader body uses the uniform inside a helper function (e.g. `vec4 transition(vec2 uv)`)
that is itself only called from `main()`, the driver may or may not keep it —
the behavior is undefined and depends on the optimization pass.

**Problem:** `glGetUniformLocation` returns -1 for a stripped uniform, then
`glUniform1f(location, value)` is a no-op or NPE depending on the path. The
`gl-transitions` style library relies heavily on a `ratio` uniform (e.g.
`uv.x * ratio`), so a stripped ratio of 0 collapses the entire transition
horizontally and renders black/garbage on Adreno devices.

**Rule:** For shaders whose main consumer is `main()`'s body, use
`const float NAME = <literal>;` injected at string-generation time. Compute the
value in Java/Kotlin and bake it into the shader source before compiling. The
`const` qualifier is NOT stripped because it is a compile-time constant.

For preview-vs-export divergence (where you want the same shader but different
behavior per GL context), keep two separate template strings. Don't try to
share one template and patch it — drivers behave differently in SurfaceView vs
FBO paths.

Also: bundle-param shaders (those that come with a `// = N` default comment) get
their uniforms INJECTED by the catalog loader. The bundled-path `sanitize()` must
drop the body's own `uniform float NAME;` declarations to avoid duplicates.
External (user-pinned) shaders keep their own uniforms, so the sanitize path
for them is different. Track these as two code paths.

**Trigger:** User reports transition renders correctly on Emulator/Adreno 640
but appears inverted or all-black on Adreno 650. The diff is driver-specific
uniform stripping.

## Effect ordering in Media3 export pipelines must be a single shared helper

**Pattern:** Media3 Transformer applies `videoEffects` in DECLARATION ORDER.
A post-process effect (e.g. opacity/fade/vignette) must come AFTER the
`OverlayEffect` for it to affect the composited result. A `Presentation` effect
for canvas resize must come LAST so it scales the fully-composited frame.

**Problem:** When the same pipeline is assembled in multiple call sites
(`buildClipItem`, `buildLoopExtensionItem`, `buildTransitionItem`, future
`buildStillLoopExtensionItem`), each site is free to put the opacity effect in
the wrong slot. The result is a partial fade that doesn't affect overlays
(opacity before overlay) or a fade that doesn't reach the canvas (presentation
before opacity). These bugs are silent — the export completes, the file plays,
and the user sees the wrong output.

**Rule:** Extract one helper:
```java
private List<Effect> assembleClipVideoEffects(Clip, project, timelineCursorMs, ...) { ... }
```
The canonical order (from first applied to last applied) is:
1. `SpeedChangeEffect`
2. `ScaleAndRotateTransformation` (rotate/flip)
3. `Crop` (preset or custom)
4. `EffectStack.toEffects(...)` (color grading)
5. `OverlayEffect` (text + captions + waveform)
6. **Post-process** (opacity, vignette, future fades) — affects the composited result
7. `Presentation.createForWidthAndHeight(...)` — canvas resize

All three (or N) call sites use this helper. A fresh contributor who adds a
new effect can't accidentally place it wrong.

**Trigger:** User reports "opacity/fade works for video but not for overlays"
or "the fade is the wrong color" — the effect is in the wrong slot in the
videoEffects list.

## Bitmap mutation in place defeats Android's generationId-based caches

**Pattern:** `Bitmap.getGenerationId()` is a monotonic counter bumped only on
reallocation. Any cache (GL texture, view invalidation, surface invalidation)
that keys on generationId assumes "same instance + same gen = same pixels".

**Problem:** This assumption is the OPPOSITE of canvas-mutation semantics. If
you draw to a `Canvas(Bitmap)` repeatedly, the pixels change but the generation
id doesn't. The cache hits, the consumer reads the stale texture, and the bug
is silent. This pattern caused the "no text / no captions / no waveform in
export" bug — `CompositeExportOverlay` returned the same scratch bitmap every
frame and the GL texture was only uploaded once for the lifetime of the export.

**Rule:** For any pattern that involves an external cache keying on
generationId, return a new bitmap per frame, or bypass the cache entirely. The
simplest workaround is `Bitmap result = Bitmap.createBitmap(scratch); return result;`
— the cost is ~8 MB/frame allocation for 1080p ARGB_8888, but for an export
pipeline that runs at 30 fps for a few minutes, that's bounded and acceptable.

A future optimization is to swap from `BitmapOverlay` to a custom
`TextureOverlay` that owns a GL texture and updates it in place — no Java
bitmap round-trip, no native memory churn.

**Trigger:** Any class that extends `BitmapOverlay` and mutates the backing
bitmap must verify it returns a fresh instance, not a mutated one. The
generationId test (`bitmap.getGenerationId() != lastBitmapGenerationId`) is the
guard.

## Per-frame presentation time is timeline-absolute, NOT item-local

**Pattern:** Media3 Transformer adds `offsetToAddUs` (the cumulative duration
of all preceding `EditedMediaItem`s) to each frame before handing it to effects.
`presentationTimeUs` in `GlShaderProgram.drawFrame()` and
`BitmapOverlay.getBitmap()` is therefore the absolute composition time, with the
first frame of the 2nd clip starting after the full duration of the first clip.

**Problem:** Code that assumes `presentationTimeUs` is reset to 0 per item will
add an item start offset to an already-absolute timestamp, double-counting the
position. For `CompositeExportOverlay` this placed text/caption/waveform lookups
far outside the clip window for every clip after the first. Conversely, code
that correctly subtracts an item offset (e.g. `OpacityExportShaderProgram`) was
accused of being wrong because the rest of the pipeline used the opposite
convention.

**Rule:** Treat `presentationTimeUs / 1000` as absolute timeline milliseconds
for all per-frame effects. Pass each item's timeline start offset into effects
that need clip-local time and compute:
```java
long timelineMs = presentationTimeUs / 1000;
long clipLocalMs = timelineMs - itemTimelineStartMs;
```
Use `timelineMs` for timeline-level decisions (text overlay visibility,
wavform timeline-to-source mapping) and `clipLocalMs` for clip-local lookups
(opacity keyframes, caption source time). All effects on the same item MUST use
the same convention; do not mix absolute and relative interpretations.

**Trigger:** Multi-clip export where the first clip looks right but later clips
have missing/stuck overlays, captions, or transitions.

## Relink UX must show a catalog, not a blind queue

**Pattern:** When asking the user to relink missing media, never present a blind
queue ("pick file 1 of 3") without context.

**Problem:** The user doesn't know *which* clip they're relinking, can't tell if
the picked file was accepted for the right slot, and can accidentally relink
three different missing clips to the *same* file without any warning.

**Rule:** Always show a relink catalog (à la After Effects):
- List ALL clips/audio clips with OK / MISSING status badges.
- Show the clip's timeline position and original filename for each row.
- Highlight the *current* relink target prominently.
- Validate the picked file before accepting (type, duration ballpark).
- Confirm with the user before replacing: "Replace clip N (was: X) with Y?"
- Warn if the same file was already used for a different clip.
- Check off repaired items so the user sees remaining vs. repaired count.
- For in-app-generated files (remux cache), say so and offer to fall back
  to the original source if possible.

**Trigger:** User feedback after a bad relink testing experience.

## NEVER persist cache/remux paths in the project JSON

**Pattern:** The app remuxes fragmented MP4s for seekable playback and stores
the remuxed file in cache. If the remuxed path gets saved as the clip's
`sourceUri` in the project JSON, the project breaks when cache is cleared
(reinstall, system cleanup, storage pressure).

**Problem:** User opens a project after an app update. The project references
`/cache/faditor_remux/...mp4` which no longer exists. The relink catalog shows
"MISSING — generated, cache cleared" but the user doesn't know what original
file to pick. They have to relink every chopped-up piece individually, all of
which came from the same original file.

**Rule:**
- ALWAYS store the ORIGINAL source URI in the project JSON.
- The remuxed path is a TRANSIENT runtime concern — never persist it.
- When loading a project, remux on-the-fly if needed, but keep the original URI.
- If a project JSON already has a cache path, try to recover the original
  from the path pattern or display name.

**Trigger:** User feedback — relink always fails because it's looking for
remuxed cache files, not originals.

## Confirmation dialogs should appear near the triggering button

**Pattern:** The close (X) and Export buttons are in the top bar, but their
confirmation dialogs appear at the bottom of the screen.

**Problem:** One-handed phone users have to shift their grip to reach the
confirmation button, which is awkward and error-prone.

**Rule:** Dialogs/sheets triggered from the top bar should appear near the top
(or center) of the screen, not at the bottom. Use `Gravity.TOP` or a centered
dialog instead of a bottom sheet for top-bar actions.

**Trigger:** User feedback about one-handed usability.

## Saved projects must use the same seekable playback URI as new projects

**Pattern:** New-project loading resolves/remuxes the source and passes a temporary playback URI to the player. Saved-project loading must do the same for the selected clip and for every later segment switch, including old projects that do not already have a cached remux.

**Problem:** If a saved project loads the original URI directly, fragmented MP4/content URIs can fail random-access seeking. Pressing play then appears to reset to 0, and split clips can play from the first clip/project start instead of the segment under the playhead.

**Rule:** Centralize preview loading through one helper that resolves file/remuxed playback URIs without changing the persisted original source URI. For old fragmented MP4s, remux synchronously if no cached remux exists yet. The play button should also ensure the loaded clip matches the segment under the playhead before seeking/playing.

**Trigger:** User reported saved/reopened projects always reset to zero on play, including after splitting into a second clip.

## Playback must not let buffering positions overwrite the user's seek

**Pattern:** The editor calls `seekTo()` immediately before `play()`. ExoPlayer can still report the old/current frame while the new seek is buffering.

**Problem:** If `play()` trusts that stale position, it can seek back to trim start. If the playhead updater uses `playWhenReady` instead of actual playback, it can overwrite the timeline playhead with 0 while the seek has not landed.

**Rule:** Track a short seek-in-flight window after `seekTo()` and skip `play()`'s trim-start correction during that window. The playhead updater should only pull position from ExoPlayer while playback is actually playing, not merely while `playWhenReady` is true.

**Trigger:** User reported play always reset to 0 and playhead did not scroll with playback.

## Always update ALL player trim bounds when clip in/out changes

**Problem:** Every subsequent `seekTo()` computed `absoluteMs = trimStartMs + position`
using the stale `trimStartMs`, then clamped to `[trimStartMs, trimEndMs]`. When
`trimStartMs > trimEndMs` (old inPoint > corrected duration), ALL seeks collapsed
to `trimStartMs` — making every timeline tap jump to the start of the clip.

**Rule:** Whenever clip trim points change (correction, relink, split, etc.),
update BOTH `trimStartMs` and `trimEndMs` in the player manager. Never update
only one bound. Add a `updateTrimBoundsSilently(start, end)` method for cases
where you need to update bounds without seeking.

**Defensive:** `seekTo()`, `play()`, `getCurrentPosition()`, `getDuration()`
should all use `Math.min(trimStartMs, trimEndMs)` as the effective start to
avoid nonsensical clamping when state is temporarily inconsistent.

**Trigger:** User reported "clicking anywhere on the timeline always goes to
the start of the selected video."

## Editor UI polish must match the user's mental model

**Pattern:** Small visual primitives (icons, panels, and timeline taps) are not
cosmetic; they are how users understand whether an edit is safe, reversible, and
where the next action will land.

**Problem:** Users noticed confusing insert icons, persistent asset-browser
panels, abrupt transcript/AI panel appearance, and black timeline gaps that felt
permanent even though they were non-destructive.

**Rule:**
- Use obvious directional markers for insert/drop targets.
- Make panels slide from the direction users expect and disappear completely
  when collapsed.
- Keep AI/editor overlays translucent enough that the user still feels inside
  the editor.
- Treat black timeline spans as non-destructive cuts: tapping them should be an
  easy restore path.
- Give detected silence gaps a one-tap remove path after preview.

**Trigger:** User feedback after testing the asset browser, transcript panel, AI
assistant, insert marker, and silence/heal workflow.

## Fast-path optimizations must respect the slow-path feature set

**Pattern:** Media3 Transformer's `experimentalSetTrimOptimizationEnabled(true)`
skips the entire effects chain — overlays, color grading, opacity, etc. — to
do a near-lossless stream copy. Any check that decides "is this export a simple
trim?" must include the SAME feature set the slow path supports.

**Problem:** A "simple trim" check that ignores text overlays, captions, and
waveform overlays will skip the slow path even when the user has added those
features. Result: user adds text to a single-clip simple project, exports, and
gets NEITHER the text NOR the optimized trim — worst of both worlds.

**Rule:** When the slow path adds a feature, the fast-path short-circuit MUST
exclude projects that use that feature. For the export pipeline specifically:
- `isSimpleTrim` (or its equivalent) must check `!hasTextOverlays() && !isCaptionsEnabled() && !hasWaveformOverlays()`.
- If you add a new post-process effect (vignette, fade, LUT), extend the
  short-circuit to exclude projects that use it.
- The fast-path log line should be paired with a corresponding slow-path log
  line that fires when the slow path is chosen BECAUSE of a feature, not just
  when it happens to be slow.

**Trigger:** User reports "no overlays / no text / no captions in export" for
the simplest case (single clip, no canvas, no effects). The fast-trim
optimization is running and silently dropping the overlays.

## GLSL transition assets must compile against the actual uniform injection contract

**Pattern:** Bundled GL transitions in `assets/gl_transitions/*.glsl` are
templated by `GlTransitionShaderLoader` — it injects the catalog's params as
`uniform float NAME;` (and one special `uniform vec4 bgcolor;` for GridFlip),
and `sanitize()` drops the body's own declarations of those uniforms to avoid
duplicates. Other uniform types (vec3, int, ivec2, sampler2D) are NOT injected
and NOT dropped by sanitize.

**Problem:** A shader that declares `uniform vec3 color;` or `uniform int
segments;` will:
- either fail to compile (if the declaration is also kept by sanitize), OR
- silently default to 0 (if the uniform is never set) — meaning the effect
  renders with the wrong color / wrong count.

Either way the user sees a broken transition with no error in logcat.

**Rule:** When adding a new GL transition asset, declare ALL non-catalog
uniforms as `const` (not `uniform`) and hardcode the default value in the
shader body. Catalog-injected `float` uniforms are fine — those will be
injected. Special-case the GridFlip `vec4 bgcolor` pattern in `uniformsFor()`.

When auditing existing assets, grep for `uniform` in every `.glsl` file and
cross-reference against the catalog entries for that transition ID. Anything
that isn't `float NAME` (in catalog) or `vec4 bgcolor` (GridFlip special-case)
needs to be hardcoded as `const`.

**Trigger:** A new bundled transition renders incorrectly on the device but
compiles fine in the editor preview (because the preview uses a different GL
context that may not strip the uniform). Logcat is clean. User has to bisect
to find the broken shader.

## Media3 effect ordering is a silent invariant — opacity must be last

**Pattern:** When assembling `videoEffects` for an `EditedMediaItem`, every
transform must be added in the right order, because Media3 applies them in
declaration order. The `OverlayEffect` composites bitmaps onto the input
texture, and a per-frame post-process (e.g. opacity envelope) must run AFTER
it, not before, or the overlay is drawn on top of an already-dimmed video
and the visual result is "dimmed background with bright foreground" — not a
real fade.

**Problem:** The export pipeline has FOUR separate effect-list assembly sites
(`buildClipItem`, `buildLoopExtensionItem`, `buildTransitionItem`, and any
future site). Each has to know the right ordering. Easy to get wrong:
opacity was placed *before* the overlay, so text/captions/waveforms stayed
at full strength over a dimmed video.

**Rule:** Always make the post-process (color grading, opacity, vignette,
fades) the LAST effect before `Presentation.createForWidthAndHeight`. The
canonical order is:
`speed → rotate/flip → crop → color-grade → overlay → post-process → presentation`.
Bake this into a single helper that takes a list of "pre" and "post" effects
so future authors cannot accidentally re-introduce the bug.

**Trigger:** User reported "no fading or opacity black layer even though I had
animated key frames for it" — a whole-frame fade was being drawn over by the
overlay, hiding the envelope.

## Premultiplied alpha is the correct output for a compositing pass

**Pattern:** Shader passes that lie inside a compositing chain (between the
video and the encoder) must output RGBA that is consistent with the next
consumer. The simplest contract is "premultiplied" — RGB is scaled by alpha
so the next pass can do `out = src + dst*(1-src.a)` without surprises.

**Problem:** A naive `vec4(c.rgb * uOpacity, c.a)` keeps alpha=1.0, which
means a downstream compositor sees an opaque texture and never blends it
correctly. For H.264 (no alpha channel) the result accidentally works for
"fade to black" because RGB=0 is black, but the moment the texture is used
in a true alpha blend (overlay above opacity, HDR path, alpha-aware encoder)
the math is wrong.

**Rule:** A per-pixel scale/shade pass that also wants to fade the frame
should output `vec4(c.rgb * scale, c.a * scale)`. The shape is the same
multiplication for RGB and alpha, so the contract is "I am a premultiplied
opaque-only modifier" — easy to reason about, and downstream can do
`outputColor.rgb = src.rgb + dst.rgb * (1 - src.a)` to recover the over
operator.

**Trigger:** Code review of the opacity export shader — original
`gl_FragColor = vec4(c.rgb * uOpacity, c.a)` was correct for H.264 by
accident only.


## A falling source count means code left the tree — stop and find out what

**Pattern:** `typecheck.sh` prints "TYPECHECK OK — N sources, M classes". That
N is not noise: it is an inventory of what compiled. A fix commit that moves
649 → 640 sources did not fix anything; it silently dropped ~870 lines and the
checker stayed green precisely because the broken code was no longer there to
compile.

**Problem:** C1.E's seven FX processors and A6's ResamplingAudioProcessor were
committed, reported BUILT, then vanished when branch history was rewritten.
`git log --diff-filter=D` finds nothing because nothing deleted them — they
just stopped being ancestors. The next typecheck read "OK" on a tree missing
nine files.

**Rule:** Before trusting any green typecheck, compare the source count to the
last known count. If it DROPPED, stop and account for every file that left
(`git show --stat`, `git log --all --follow` on the missing paths). Green after
a shrink usually means the thing you were supposed to be testing is absent.
Never report BUILT off a run whose counts you did not read.

**Trigger:** Any "TYPECHECK OK — N sources" line where N is lower than the
previous green run, or any row whose code files are not all present in HEAD.

## Compiling is not working — model-touching rows need a harness before BUILT

**Pattern:** `typecheck.sh` proves types resolve. It says nothing about
behavior. A processor that outputs silence, a resampler that glitches at chunk
boundaries, an EQ that ignores its gain parameter — all of these typecheck
clean and are broken.

**Problem:** A6's ResamplingAudioProcessor carried the wrong fractional phase
across queueInput calls (997-frame chunks produced 13044 output frames vs 12000
monolithic for the same 0.25 s input) and FxChain drained each child processor
twice (`getOutput()` swaps in EMPTY_BUFFER, so the second call returned nothing
and the chain emitted silence). Both shipped as "BUILT" behind a green
typecheck. Nothing had ever executed them.

**Rule:** Nothing reads BUILT on a typecheck alone. Every row that touches
model/processor/math code gets a JVM harness (run-envelope.sh pattern: pure
math, off device) with a NEGATIVE CONTROL — a deliberately wrong implementation
fed through the same measurement code, which must be caught. If the negative
control passes undetected, the harness has no teeth and cannot certify
anything.

**Trigger:** Marking any row BUILT where the only evidence is "TYPECHECK OK".

## Never change shipped code to make a checker happy

**Pattern:** typecheck.sh compiles against R.jar, a build ARTEFACT. A resource
id added today is not in yesterday's R.jar, so a DIRECT `R.id.foo` reference
fails typecheck even though `res/layout/*.xml` plainly contains it. The
tempting workaround — `getResources().getIdentifier("foo", "id", pkg)` — makes
the checker green by deleting the very reference the checker exists to verify.

**Problem:** Two shipped call sites were written as getIdentifier string
lookups purely to silence typecheck (`transcript_speaker`, then
`btn_voiceover`). A string lookup loses compile-time checking (a rename
becomes a silent no-op button), costs a runtime scan, and R8 resource shrinking
in RELEASE builds can strip an id with no compiled reference — works in debug,
quietly dead in the shipped app. The actual root cause was a stale FILE LOCK on
R.jar that blocked Gradle from regenerating it; the checker was reporting a
real environment failure all along.

**Rule:** If typecheck cannot see a resource that plainly exists in res/, that
is a TRUE NEGATIVE about the checker — its own header says so. Report it and
stop. Fix the build environment (stale lock on R.jar); never convert direct
`R.id` references to reflection-style lookups to get a green run.

**Trigger:** The urge to write `getResources().getIdentifier(` anywhere in
app code, or any "cannot find symbol R.id.X" where X exists in res/.

## `git commit` without pathspecs sweeps other agents' staged work — verify the stat

**Pattern:** Multi-agent sessions share one working tree. Another lane's finished-but-
uncommitted files sit STAGED in the index. `git commit` with no pathspec commits the whole
index, not "my changes".

**Problem:** Twice in one night, commits meant to be renderer-only or UI-only swept in a
parallel lane's staged ExportManager/fx-wiring hunks (13 files instead of 5; an export file
inside a "renderer-only" commit). Each time required `git reset --soft` + selective
unstage + recommit — and each reset momentarily rewound shared history while another agent
was actively building.

**Rule:** Stage by NAMED path (`git add <file> ...`, never `-A`), then BEFORE finishing run
`git show --stat HEAD` and confirm every file in the list is yours. If a foreign path
appears: `git reset --soft HEAD~1`, `git restore --staged <foreign paths>`, re-commit.
Never `--amend` a hash another lane may have already read.

**Trigger:** Any commit whose stat lists a file you did not edit this session, or a count
of files larger than the number you named.

**Hardening (same night, second occurrence):** named  is NOT enough — the
index may already hold another lane

**Hardening (same night, second occurrence):** named `git add` is NOT enough — the
index may already hold another lane's staged entries, and bare `git commit` commits the
whole index. The bulletproof form is a PATH-LIMITED commit: `git commit -m "..." -- <my
files>`, which commits exactly those paths from the working tree and ignores everything
else in the index. Follow with `git show --stat HEAD` every time.

## View.animate() is ONE shared animator per view � name EVERY axis you don't own

**Pattern:** Multiple features translate the same container on different axes
(
eflowPreviewUnderDrawer uses translationY; H1 transcript reflow uses
translationX). View.animate() returns the same ViewPropertyAnimator instance
every call. Starting an animation that names only YOUR axis CANCELS the other
axis's in-flight tween at its mid-flight value � the other feature's transform
freezes halfway and nothing ever re-derives it.

**Rule:** Every writer of a shared view's transforms must carry the current
TARGETS of all axes it does not own (keep them in fields: drawerReflowShiftY /
transcriptReflowShiftX pattern). Bare setTranslationX/Y are safe mid-flight only
in the sense that a later animate() restart picks up current values � but only
if that later writer also names both axes.

**Trigger:** Two features animating different properties of one view; symptom is
a transform stuck at a partial value after opening two drawers quickly.

## A dead session's last edit can leave DUPLICATE declarations - grep the diff before assuming it compiled

**Pattern (2026-08-31, SPEC_20260831_CAPTION_SLIDES_UX):** the previous session died mid-edit and
left `android.widget.LinearLayout.LayoutParams flp` declared TWICE in one scope in
buildCaptionFitTab (FaditorEditorActivity). The tree could not compile; nothing downstream could
have verified. Its todo.md checkboxes also claimed work that was only half-landed.

**Rule:** When resuming after a crashed/killed session: (1) run the mojibake gate first
(`rg -c "â|Ã|Â"` on every dirty file - that session double-encoded two whole files), (2) scan the
diff for duplicate declarations / orphaned half-edits BEFORE building on top, (3) never trust the
previous session's checkboxes - grep the symbols.

## Tool encoding: only dedicated file Edit tools may touch source; shell writers double-encode

**Pattern:** PowerShell-based writes (Set-Content/Out-File/[IO.File]::WriteAllText with default
encoding) turned every em-dash into `â€"`, box-chars into `â”€` across two 1MB+ files (6,549
corrupted chars). Strict-UTF-8 read + CP1252 re-encode + strict-UTF-8 validate reverses it;
single intentional chars (like the literal â in encoding-check docs) must be left alone, so use a
run-based repair (convert only char runs whose CP1252 bytes form valid UTF-8), never a whole-file
recode on a mixed file.

**Rule:** Source edits go through Read/Edit tools only. After any bulk or scripted edit:
`rg -c "â|Ã|Â"` must be 0 (expected exceptions documented), and `git add` immediately (hazard rule).

## Handles bugs: identify the widget that ACTUALLY draws for the object type first

**Pattern (SPEC B pivot, 2026-09-05):** the pivot fold was implemented in
PreviewHandlesOverlay/textHandlesTarget — but a SELECTED IMAGE is surrendered to
TransformOverlayView + CornerPinTransformHost ("now that [transform] is simply what a selected
image looks like"), so the fix landed on a surface that never draws for images, and three
device rounds were spent on symptoms (8%/30% offsets, under-shoot, flip displacement) before
the routing was checked. The presentation fold must also round-trip: read-side fold in
readQuad comes free via frame(), but writeQuad/writeSimilarity must UN-FOLD (pin offsets and
the pose centre live in the stored pose frame) or every gesture writes polluted offsets.

**Rule:** Before fixing a handles/overlay bug, grep the routing (setTarget(null) +
ensureTransformOverlay) to learn which surface owns the object type. Any presentation-only
transform applied on read must have its exact inverse applied on write. Verify on device by
screenshot (adb shell screencap + pull; NEVER PowerShell > redirection of adb binary
output — it corrupts the PNG).

## 2026-09-06 � SPEC J: the dead panel vs the live surface (and "done" isn't done until the acceptance criteria are re-read)

A rotation-slider fix was applied to MaskKeyPanel, whose opener (showMaskDialog) turned out to have
NO caller � superseded by the object drawer's mask tab. The REACHABLE copy of the same defect
(PipDrawerTabs mask tab, a 0..360 rotation slider writing cur.rotationDeg) survived both audit
passes and was only caught in the final sweep. The spec's rule was explicit ("a rotation SLIDER
must not survive anywhere") � a dead panel satisfied the letter of a per-file grep, not the rule.

**Rules:**
- Before reporting a UI defect fixed, locate the LIVE route to the screen (grep the constructor's
  callers to the activity; zero callers = dead code � find the successor surface and check IT).
- Before declaring a spec done, re-read its acceptance-criteria section line by line and produce
  the exact artifact shapes it demands (per-host/per-method tables, per-site audits with counts).
- Sweep for a class of defect, not an instance: grep for the CONTROL (SeekBar near "rotat"), not
  for the file you already know.

## 2026-09-07 — SPEC K flip follow-ups: mirror is a cross-cutting axis, not a flag

**Pattern:** three stacked defects, each invisible on flat/unrotated pictures (the only states
device-tested), each proven by a JVM harness that failed 1:1 against the old code:
(1) `CornerPinTransformHost.flip` toggled the flag AND negated the pins — but the composition
order is pin-inside-mirror, so an exact central mirror is flag-only; the negate shifted the
picture by twice its own distortion (JoyRaptor: corner flip "flipped on a side axis").
(2) `CornerPinImageView` assembled `preConcat(mirror)` + `postConcat(pin)` = pin.base.mirror
with the mirror pivot in bitmap space — half a frame of sideways shove while the handles sat
correct; the export draws mirror.pin.base. Pin-alone pictures always rendered fine through
postConcat, which is what pins the pre/post Skia convention down (pre = source side).
(3) the GL pin inverse read mirrored coordinates through the unmirrored homography (same swap).
Deeper: mirror does not commute with rotation (`M.R = R(-).M`) or with the pivot fold, so an
exact flip is flag + negated rotation + mirror-aware folds — proven 0.0px over 400 fuzz cases.
The first fix attempt (flag-only, old angle) failed its own harness at 250-850px and forced the
full architecture; the 2x2 solve first written for it went singular at mirror+60 degrees and
collapsed to a closed form with no inverse.

**Rules:**
- A mirror flag is load-bearing in EVERY consumer of the offset it qualifies: pivot folds and
  anchors (all renderers, bake comp + verify, solve, picker comp, travel clamp), both preview
  matrix assemblies, the GL homography. Grep `mirrorSign|isFlipH` after any mirror change and
  account for each site; unmirrored must reduce bit-identically (signs are +1).
- Matrix assembly order is provable off-device: transcribe the pre/post op sequence into a
  3x3 pure-Java check against the export's order. Never trust pre/post naming from memory —
  derive it from a path that visibly works (pin-alone via postConcat).
- When a harness fails after a "complete" fix, do the term-by-term algebra before scoping down:
  the residual's shape (here: rotation-direction mismatch) names the missing piece.

## 2026-09-07 — SPEC K: the bake keeps moving the pose, capped, and why

**Pattern:** an attempt to make the commit bake never translate the pose (folding the
fit's translation back into the residual) failed the round-trip harness by exactly
the rotation angle: without fold terms the shift materializes through rotation
alone, so the absorbed constant must be un-rotated first — and with centre-neutral
folds there IS no fold term to complete it. Translation content genuinely belongs
in the pose for folds/scales (a fold IS mostly translation); the fix for teleports
is a CAP, not a relocation: no single commit recentres by more than 3 picture
sizes (genuine fold swings, sculpt settling and anchor compensation fit; stale-frame
garbage does not), else walk away keeping the gesture. Verify arbitrates regardless.

**Rule:** when two representations both preserve (move-pose vs absorb-to-pins), pick
the one whose error term has somewhere to complete — then prove it in-harness
BEFORE committing to it. An absorption proof that silently assumes fold terms is
worthless under centre-neutral semantics; the harness caught it in one run.

## 2026-09-07 — SPEC K teleport on finger-up: rebase gesture chrome when the rect moves

**Pattern:** resize-then-release teleported the object (commit baked a hundreds-of-px gap that
verify passed as self-consistent). Root cause class: gesture state is frozen in pixels but the
canvas rect can move underneath it mid-drag (drawer resize, controls fade); the frozen snapshot
and the live finger then speak different frames. Skipping the resync mid-drag (to protect the
finger) is correct for MODEL writes but wrong for the FRAME — the fix is a pure-chrome rebase
(rect-to-rect diagonal affine over every stored pixel: quads, finger origin, scaled grab
offset, pinch start fingers/pivot, re-derived grab angle; ring closed), no model write, no
undo. Exact for uniform rect changes at any rotation; bounded for non-uniform (rotation does
not commute with non-uniform scale — stated in the test, not hidden). Proved by
SpecKRebaseTest: same norm finger target stores the same pins with/without a mid-drag move.

**Rules:**
- Any View state frozen in pixels needs a named frame (the canvas rect at grab) and a rebase
  path when the frame moves; "don't sync mid-drag" without one is a teleport on release.
- Commit-time verify can only catch self-INconsistent writes; translation-in-pins from a stale
  frame is self-consistent, so guard the bake's inputs too (walk away when the pose moved
  under a pins-only gesture — distort gestures never write the pose).

## 2026-09-07 — SPEC K folds: range is real only for genuine distortion

**Pattern:** repeated folds "stopped working" from the second fold at rotation: a fold over an
edge of a ROTATED picture measures up to ~2.8 against the unrotated pose box, so the ±2 pin
gate refused what the commit bake would have cleared to mirror flags for free — a deadlock
(write refuses what bake clears). Fix: the range gate opens for exactly what normalizePin
bakes to a flat residual (pure arithmetic mid-drag, deterministic with the commit), genuine
distortion keeps the budget. Discrete fold refusals now say "Pin limit" on the gesture chip
instead of dying silent (mid-drag refusals stay silent — the drag simply stops).


## 2026-09-22 � never install the dirty tree to JoyRaptor's phone without checking it
Pattern: the watcher builds the whole working tree, which always holds other lanes' half-finished work. Installing that APK to the owner's Note 20 shipped someone else's in-flight UI (missing undo button, broken ripple) to his personal phone, and he froze real editing work waiting for safety that was already gone. Rule: before ANY install to the Note 20, run git status + read LANES.md ACTIVE lanes; if files outside your lane are dirty, say so and ask before installing. Staged-but-unverified beats verified-but-lost applies to code � it does not license delivering other lanes' drafts to the owner.

## 2026-09-22 � PC VPN kills wireless ADB (check it first)
Pattern: 10013 on connect + ping failing + mDNS advertising = packets never leave the PC. It was the VPN on the COMPUTER tunneling everything away from the LAN, not the phone, not adb, not the firewall. Rule: when wireless ADB dies with 10013/ping-fail, ask about the PC's VPN before touching anything else (phone VPN second, WiFi toggle third).

## 2026-09-22 — a focusable popover does not dismiss the keyboard, so keyboard-gated preview stays suppressed through the whole pick
Pattern: typing-suppression for text animation is gated on a keyboard-up belief flag (`imeActive`, set in `showIme`). Opening the text drawer raises the keyboard, and the animation picker is a focusable `PopupWindow` — it takes focus but never hides the IME. So the suppression spans the entire preset/granularity pick: the "suppress while typing, not while the drawer is open" fix changed nothing observable, and the stale-preview report came back a month later as a regression-that-was-never-fixed (the original commit even said NOT device-verified).
Problem: any preview gate keyed on keyboard visibility is also keyed on every surface that leaves the keyboard up incidentally. A picker opened FOR previewing keeps the very state that hides the preview.
Rule: when a setting's whole purpose is immediate visual feedback, the apply path must actively establish preview conditions (dismiss keyboard, seek into the animated zone) rather than relying on ambient state. Second hiding place: outside entrance/exit zones every preset draws the identical settled box, so un-suppressing alone still shows nothing with the playhead parked mid-hold — seek mid-entrance on explicit picks, never on undo/redo.
Trigger: "changing X does nothing until I leave and come back" where leaving ends an editing/keyboard session.

## 2026-09-22 � ffmpeg input -ss + -c copy rebases timestamps to zero
Pattern: a pre-trim baked with -ss BEFORE -i and stream copy comes out zero-based (first packet PTS 0.000000, measured), while our composition clips in absolute source time � every padded window then seeks wrong, mostly past EOF into empty items (48-min export: video ending at 1:42 with full-length audio, 137MB file). Validation passed because durations match; only the base shifts. Rule: any ffmpeg window cut feeding timestamp-based clipping MUST pass -copyts, and validation must compare coverage in the file's own base (out - padStart), never absolute out.

## Media3 1.8.0 Composition/EditedMediaItemSequence expose public fields, not getters

**Pattern:** In this project's Media3 fork (1.8.0, media3-patched), Composition.sequences
and EditedMediaItemSequence.editedMediaItems are public final fields. There are no
getSequences() / getEditedMediaItems() methods.

**Problem:** Writing c.getSequences() or seq.getEditedMediaItems() compiles in some
Media3 versions but fails here with cannot find symbol. The build log is UTF-16 and
accumulates stale errors from the watcher, so the real error is easy to miss.

**Rule:** Always read the Media3 source at C:/+Projects/Screenrecorder/media3-patched/
(see local.properties media3.patched.path) before calling Composition/Sequence APIs.
Use c.sequences and seq.editedMediaItems. Also EditedMediaItem.durationUs is a public
field. When uild.log is locked or stale, copy it first (cmd /c "copy build.log %TEMP%\blog.txt /Y")
and read the tail with a seek, not Get-Content on 200+ MB.

## phone.ps1 picks the FIRST attached device; pin  for the Note 20

**Pattern:** 	ools/phone.ps1 Get-Serial selects the first db devices line. With both
the sandbox Note 9 and JoyRaptor's Note 20 (Wi-Fi ADB) attached,
installs go to the wrong phone silently.

**Problem:** An install that succeeds but lands on the sandbox looks green while the owner's
phone keeps the old build. Discovered 2026-09-22 when the smoke screenshot showed the
sandbox UI.

**Rule:** Before any phone.ps1 device command when more than one device is attached, set
$env:PHONE = "<note20-serial>" (see tools/devices.local.sh). Verify with
phone.ps1 devices and a screenshot of the target, not just lastUpdateTime.

## 2026-09-22 - STUDIO_POLISH (Claude/Opus 5.5)

**A hunk-range commit is only as safe as the moment you listed the hunks.** I committed
FaditorEditorActivity with the range `1-99999` because an hour earlier every unstaged hunk in
it was mine. During a usage-limit pause the export lane added five unstaged hunks to the same
file; the commit only survived because an unrelated apply failure stopped it.
**Rule:** immediately before a partial commit, re-list `git diff -U0 -- <file> | grep ^@@`,
identify every hunk's owner, and give ranges covering ONLY yours. Never a whole-file range.

**A device that keeps "reconnecting" is probably someone's.** The Note 20 kept reappearing on
Wi-Fi ADB and I kept disconnecting it so build-install.sh would run - it was another lane's
live connection. **Rule:** never `adb disconnect` a device you did not connect. To install,
use `adb -s <serial> install -r <watcher apk>`; it can only reach that one device.

**`grep -h` hides which file matched.** I grepped for three string names, saw matches, and
read them as "no clash" because the filenames were suppressed. They already existed in
strings.xml; redefining them would have broken the resource merge. **Rule:** when checking for
a clash, never pass -h - print the file.

**Never append to a shared text file by decode -> re-encode.** LANES.md had picked up a
cp1252 byte; decoding it as UTF-8 threw. Re-encoding would have "fixed" another lane's bytes
- the strings.xml-to-UTF-16 incident's mechanism. **Rule:** append raw bytes, and assert the
file still starts with its old contents.

**Never use Undo as test cleanup unless you can PROVE the top step is yours.** The undo count is capped at 50, so it stays at 50 whether or not your action recorded. I dragged a clip (a plain drag pans - the contract says hold-then-drag moves), the count stayed 50, I pressed Undo "to clean up" and reverted a real step instead. Redo recovered it. **Rule:** prove your action by an independent measure (the object's position, a value) before undoing, and verify the same measure after.

## 2026-09-22 - A replaced surface must carry its undo brackets
- The drawers replaced ObjectMenuSheet but dropped its GestureHooks (onSliderStart/onSliderCommit), so every drawer slider/dial bypassed Undo for weeks. When porting controls to a new container, grep the old one for undo/commit hooks and port them FIRST.
- After adb gesture tests on a real project, diff the project's undo history snapshots for values that changed with no entry of their own (a swipe crossed a dial and spun an image -1567 deg). That is how a silent write shows up.

## 2026-09-23 - 48-min export (Claude/Opus 5.5): three models chased a misread gauge
- **Media3 progress is NOT time.** `SequenceAssetLoader.getProgress` is `itemIndex/itemCount + frac/itemCount`, and `TransformerInternal` AVERAGES it across every sequence (video + each audio lane). Every "23x -> 0.13x decay" and "stalls at item 19 / 70%" conclusion came from mapping that percent onto durations. Decoded with the real formula the export was ~1x from the start, stepped to ~0.25x, and stopped at comp ~30:35. **Rule:** never derive a rate or an item from Transformer percent; log real composition time (pts) or invert the formula first.
- **Measure before porting.** Four confident theories died against 2-minute measurements: overlay density (item 8 has more image content than the slow items), caption shadow blur (0.4 ms/frame on the Note 20 via an app_process benchmark), fMP4 deep seeks (the remux is a normal MP4 with a keyframe every ~1 s), VFR frame rate (steady 30-45 fps). **Rule:** a static theory about cost gets a device number before code. `CLASSPATH=x.dex app_process /system/bin Cls` runs framework Canvas code on the phone in minutes (call `Typeface.loadPreinstalledSystemFontMap()` first).
- **The real speed cause was the screen turning off.** ExportService held no wake lock; a foreground service keeps the process, not the CPU. Measured: busy process with screen off = asleep 30-45% of wall time at ~half speed; screen on = 100%. Clue that was in the old trace all along: the 60-second MEM ticks (uptime-based Handler timer) drifted 3-4 s per minute. **Rule:** any long background job holds a PARTIAL_WAKE_LOCK, and uptime-vs-wall drift in a trace means the phone was sleeping.
- **Resume keyed on lastModified is no resume.** The editor re-saves on pause, so opening the project discarded 5.5 h of finished chunks. Key on content.

## 2026-09-23 — a key the writer emits is not "read" just because some reader reads that name

**Pattern:** AudioClip ids were written to project.json but never read back, so every load
re-minted them — and persist_lint stayed green the whole time. The lint matches each model
field's JSON key against the WHOLE ProjectStorage file, and `"id"` is read by clips,
visualizers, link groups and a dozen others, so AudioClip's missing read was invisible. Found
only by diffing two saves of the same untouched project on the device.

**Rules:**
- For common keys (`id`, `startMs`, `label`, `enabled`...), a file-wide lint proves nothing.
  The proof for an object family is a real round trip: save → load → save must write the same
  file. `tools/jvm-harness/run-audioid.sh` is the pattern (real ProjectStorage over a stub
  Context rooted in a temp dir; `AUDIOID_BASE=<rev>` runs the positive control).
- Any model with a `final id = UUID.randomUUID()` needs a restore-with-id constructor, and the
  loader must call it. Check this whenever a model's id gets referenced from somewhere else.

## 2026-09-23 - masks: the "polarity" fix was half the bug; the GL mask was also upside down

**Pattern:** JoyRaptor's report ("export inverted, other layers vanish") was read as ONE
polarity bug. The previous lane fixed the ternary and made the preview agree with the export
on WHICH SIDE shows, but every GL consumer also evaluated the mask at a Y-UP frame uv against
Y-DOWN authored shapes, so the mask sat mirrored top-to-bottom. For a centred box the mirror is
invisible and the polarity looks like the whole story; for his box at Y 6% it is not. Fixing
only polarity made the preview disagree with the export in a NEW way. The feather was also a
2.3x-narrower linear ramp sized off the shape, not the frame.

**Rules:**
- Any shader that reads authored normalized coords must state the space of its uv. Check
  how the SAME caller converts the object's own centre (here `1f - cy` in fxPipFor) and apply
  the same conversion to every other authored coordinate in that shader.
- A preview/export mask check needs an OFF-CENTRE, edge-touching shape. A centred one cannot
  see a mirror.
- Before "the preview is right, fix the export", check the preview against the UI that
  authors the data (sliders, outlines, labels). Here the export matched the UI; the preview
  did not.

## 2026-09-24 — a chunked export's clock restarts per part; "verified" on part 1 proved nothing about parts 3-7

The text-layer fix was checked on frames at 0:16, 0:53 and 4:30 — all inside part 1 of the
48-minute export, where the part's composition clock and project time coincide. From part 3
on, CompositeExportOverlay filtered text boxes and audio captions by comparing absolute item
times with the part-local composition cursor, so they never reached the draw loop. The same
caption y-flip mistake the mask lesson above names was also sitting in the preview's caption
path.

**Rules:**
- A chunked-export fix is verified with a frame from EVERY part (or at least the first, a middle
  and the last), never only the first: part 1 is the one place both clocks agree.
- Any comparison between an item's startMs/endMs and a composition cursor is a bug in chunked
  mode. Items live on EDITOR time = pts + editorTimeOffsetMs (which carries chunkBaseMs).
- Read GL_SAMPLE before optimising: 100% busy GL thread with upload/canvasBlit on top meant
  CPU drawing, not GPU fill, was the limit — and EXPORT_ITEM's effect list showed 37 passes
  per clip, which no amount of shader work would have fixed.

## 2026-09-24 — "It used to work" means find the regression, not tune the symptom
I enlarged the Bend dots' grab radius because they were hard to grab. JoyRaptor: size was never
the problem, bend used to work. The real cause: on a keyframed picture the drag wrote a value
nothing read, so the dot sat still until release. **Rule:** when the owner says a thing used to
work, bisect/diff for what changed before touching a tuning constant.

## 2026-09-24 — An icon-font ligature that doesn't exist draws NOTHING, silently
The snap button was `android:text="magnet"` in the Material Icons font, which has no such glyph.
It rendered blank for weeks, and nobody knew the Studio had a snap button. **Rule:** after using
a ligature, screenshot it on device; prefer a vector drawable for anything new.

## 2026-09-24 — measure WHERE the export runs, not just what it does

Profiles said "the GL thread is CPU-bound" and every fix shaved that thread — but on the
Note 20 the :export process sat in Samsung's `/abnormal` cpuset (cores 0-3, the 1.8 GHz
little cluster) within ~90 s of the phone locking (`/foreground` -> `/moderate` ->
`/abnormal`). Two parts side by side there were slower in total than one. And a visualizer's
analysis took 30+ minutes because the export used the UNCACHED synchronous extractor over the
whole file, while the editor had already cached exactly the span it needed.

**Rules:**
- Before tuning an Android background pipeline, read `/proc/<pid>/cpuset` and per-thread
  `/proc/<pid>/task/*/stat` field 39 (the CPU it ran on). A thread "at 90%" on a little
  core is a scheduling problem, not an algorithm problem.
- When the export needs something the editor also computes (waveforms, thumbnails, fits),
  ask for it with the editor's exact key/span so the disk cache is shared — never a
  "cleaner" full-source variant.
- Anything that may take minutes (decode, analysis) never runs on the export's main thread:
  part scheduling, progress and Transformer callbacks all live there.
- Timings from a locked, charging, warm phone are the worst case; say so next to the number.

## 2026-09-25 — "the export is out of sync": compare stream lengths first

The owner saw lips and captions a few lines ahead of the voice in the export, never in
preview. One ffprobe answered it: picture 2907.2 s, sound 2910.2 s, project 2907.1 s. Our
recorders stamp audio with the WALL CLOCK (`RecordingClock.audioPtsUs`) while the audio
hardware delivers ~0.1% more samples; players follow timestamps, Media3 concatenates
samples (pads short items with silence, never trims long ones). Frame-level checks
(framemd5, caption placement) had all passed because they never compared the two tracks.

**Rules:**
- Every export verification includes `ffprobe` stream durations: video, audio and the
  project's own length must agree within a frame.
- A recorded file's sound is only as long as its TIMESTAMPS say. Anything that strings
  decoded samples (Media3, a mixer, a join) must fit each clip's sound to its span.
- MediaExtractor.advance() reads sample DATA; to walk timestamps of a long file, read the
  MP4 sample table (Mp4AudioTimes) — 18 s vs milliseconds on the lecture.

## 2026-09-29 — the owner does not code: never hand him a git chore

I called the six uncommitted app files on the laptop "the owner's changes" and asked him to commit
them. He has never touched code and does not know git; earlier agent sessions left them there.

**Rules:**
- Uncommitted files nobody claims belong to a past AGENT session, never to the owner.
- The owner's jobs are: rulings, pasting reports, and phone checks (Note 9 plugged in). Anything
  involving git, gradle or files goes to the orchestrator or the Lead, with exact commands.

## 2026-09-29 — a finding "rejected" by searching one language is not rejected

The Joy Brush orchestrator dismissed a spec writer's finding (the sprite packer never writes `weights`, so held
frames export at the wrong speed) because "there is no `SpriteSheet.kt` in this repo". The app is Java:
`SpriteSheet.java` exists and writes `weights`. The finding was right, and the same session's log recorded the
wrong rejection as a hard-won lesson.

**Rules:**
- Before saying a class "does not exist", search EVERY language in the repo (`find . -name "Name.*"`), not one
  extension. This is a Java app with a Kotlin library beside it.
- A verified-looking rejection is still a claim: when it overturns another agent's finding, quote the command
  that proves it. The proof for "absent" is a search that could have found it.
- When a test asserts a key is ABSENT ("nothing the app does not write"), check the app's real writer, not the
  spec that told the builder what to write.


## 2026-10-01 — GL events and restarting build watchers

- GLSurfaceView queueEvent is a thread-ordering mechanism, not proof that EGL is current.
  It can execute before initial creation or resumed surface activation. Execute GPU work in
  renderer callbacks, and reject failed readback instead of accepting a reused buffer's bytes.
- Before replacing a watcher, inspect its parent: watch-build.ps1 has an outer restart loop.
  Killing just Gradle restarts it and leaves two writers when another watcher is launched.
  Keep one complete watcher tree; a green build can still contain corrupted dex after races.
  Verify the installed app launches and inspect actual class definitions when packaging fails.

## 2026-10-01 — Respect the owner's limited Plus usage
Keep delegated work focused; avoid extra agents, speculative work and repeated verification. Run required checks once and repeat only after a relevant change or failure.

## 2026-10-01 — Rice translucency is not height; keep texture white balance neutral
Rice paper has subtle real relief, but opacity/brightness is not a 1:1 height proxy. Dark embedded plant chunks do not imply pits. Author the look and surface independently. Use neutral D65 white balance/no amber grade in generation prompts; let the material supply its own warmth.

## 2026-10-01 - Prioritize functional paper before expanding assets
When the owner pauses generation, start no new image calls. Finish saving already-running outputs and focus on rendering, export and brush response. Candidate abundance is not a substitute for a working paper system.

## 2026-10-02 — Crumpled and flattened paper are high priority
Prioritize crumpled paper and slightly crumpled-then-flattened paper ahead of decorative looks. Physical surfaces must change brush deposition, not only lighting. Preserve 16-bit height data when packing; do not normalize a subtle height span back to full contrast. Use a shared physical slope range when comparing full and flattened versions so directional normalization does not erase their amplitude difference.

## 2026-10-02 — A test set is not the completed material experience
When the owner requests completion, track UI, persisted transparency, imported-texture drawing, material alignment/seams and phone acceptance separately from core tests. Visual structural detail must share sampling geometry with brush height; brightness and pigment alone must not become height. Do not call all paper specs complete after landing only preview/data helpers.

## 2026-10-02 — Respect usage-saving wrap-up
When the owner narrows a broad completion request to the current fix and handoff, finish that bounded fix with targeted evidence, prepare concrete next specs and gates, then stop. Do not spend the remaining allowance on new assets or unrequested parallel work.

## 2026-10-02 — Brush realism can require engine changes
Owner explicitly authorizes revising engine contracts for realistic colour interaction. Do not treat a previous one-colour implementation as a ceiling on capability or try to deliver spatial paint pickup by tuning averages. Prefer stateless local pixel transfer or a measured richer engine with CPU/GPU parity. Benchmarks: Infinite Painter Proko for raster pencil feel; Concepts soft pencil and Waterful for vector media; Rebelle for oils; Expresii for watercolour; consider Procreate too. With usage low, finish a usable tested slice before expanding research or adding more agents.

## 2026-10-02 — Mutation testing must not destroy the change under test
`git checkout -- <file>` restores the file to HEAD, not to "before my mutation". When the mutation
and the real fix live in the SAME file, reverting the mutation silently reverts the fix too, and the
next `git diff` is empty rather than loud. This cost a full re-implementation of CanvasPng.kt in
JB-9.06b. Commit the row first, or copy the file aside, before mutating; verify the revert with
`git diff --stat` and expect it to be NON-empty. Related: the main folder's continuous
`:app:assembleDefaultDebug` watcher does not take `jb-gradle.lock`, so a free lock does not prove the
machine is idle - measure daemon CPU over a few seconds before starting, and never stop another
lane's process to make room.


## 2026-10-05 - Future vector board ownership
The owner reminded us that vector brushes are planned alongside raster. Board/session/frame metadata and content-copy address plans must accept both PAINT and INK. Put renderer capability refusals in the concrete backend, and test mixed ownership plus explicit unsupported export rather than accepting silent blank artwork.

## 2026-10-06 — Sprite handles resize the cells with the board
An unlocked Sprite corner cannot change only its rectangle and then refuse the grid mismatch. Keep counts fixed, snap cell dimensions to whole pixels, update board/grid together, preview readouts during the drag and commit once on release. Typed cell dimensions grow/shrink the complete grid; typed board dimensions snap visibly to exact cells. The owner expects locking to separate resizing/painting from cell selection and rearrangement.

## 2026-10-07 — Locked Sprite input must handle unclassified touchscreen events
Phone automation exposed a locked-cell tap reaching painting. A touchscreen event may lack a classified finger tool. Accept UNKNOWN only when the source is TOUCHSCREEN, alongside FINGER; preserve stylus/eraser/mouse painting behavior. Verify production dispatcher and actual phone taps, not only constructed FINGER events.
## Media lab (2026-10-06): three silent GPU/bundle traps

**1. `tanh()` of a huge argument is NaN on ANGLE/D3D11.** A Gaussian prefilter fed `mu/sigma` with sigma ~1e-6; the NaN
pixel then spread through every later pass and showed as white blocks that grew with each layer. **Rule:** clamp the
argument of `tanh`/`exp` in any normal-CDF fit (`jb_Phi` clamps z to ±6), and guard state-writing passes with
`isnan` so one bad dab can never reach the layer.

**2. Half floats stall slow accumulation.** Watercolour deposits pigment in thousands of tiny increments; in RGBA16F an
increment below half an ulp is dropped, so deposits froze at exactly 1.0 and colour drifted. **Rule:** layer state that
accumulates small steps (pigment, water) is RGBA32F; only blend targets (deltas, brush input) stay RGBA16F. On device,
check `EXT_color_buffer_float` and refuse the medium rather than fall back.

**3. A hand-rolled module bundler dropped the second name of `export const A = 1, B = 2`.** `PASTE_DEPTH` became
undefined, a 32×undefined texture made the framebuffer incomplete, and the published lab failed at startup on the
phone, while every unbundled test passed. **Rule:** the bundler refuses multi-name exports, and every bundle is
checked by loading the BUNDLED page at phone size and reading `window.__error` (not by rendering the module build).
## 2026-10-02 - Test artwork is disposable
Owner confirms all existing Joy Brush drawings are test scratches; no user base exists. Stop backups, restoration and migration work for them. Build the correct region model directly. Future saving and undo must remain dependable.

## Pencil regression (2026-10-07): check a new realism feature against the version the owner liked

**What happened:** version 7 added three "physically richer" features at once (worn flats on the lead, a constant
soft-lead spread, a softer pad). Each was plausible on its own; together they inverted the side stroke's gradient,
moved the mark away from the pen tip, and gave every touched pixel the same deposit. The owner went from "B tier" to
"D tier" and had to tell me.

**Rule:** before publishing a change to a brush the owner already approved, render the SAME sheet with the approved
version (check it out in a scratch worktree) and the new one side by side, and measure the stroke profiles
(`media_measure.js`, `sidepro` sheet). A behaviour the owner named (here: hard tip edge fading to a soft far side)
gets a numeric check that must still pass.

**Also:** any "softening" term must scale with the local contact strength; a constant one makes the whole footprint
uniform and erases every gradient built upstream of it.

## Running water and drips (2026-10-07): five traps, each seen once

**1. A parameter that changes nothing means a second path is doing the work.** Raising how hard a dry edge holds a
running bead did nothing at all, because the slow levelling flow seeped a trace of water across the edge first; the
cell then counted as wet and the running water poured through it. **Rule:** when a knob has no effect, stop tuning
and find the bypass. Every flow that crosses an edge must face the same test.

**2. A slope taken from a ring (or box) of sparse taps sorts a fluid into stripes.** The kernel's spectrum has negative
lobes, so at some wavelengths the "downhill" flow runs uphill and the pattern grows. **Rule:** any field whose
gradient drives flow is Gaussian-blurred first (`jb_wet_bead.frag`); never estimate a driving slope from sparse taps.

**3. Momentum on an incline grows roll waves.** Gravity added to the pipe flow's kept flux left horizontal ridges.
**Rule:** running water is a memoryless (kinematic) flux in its own target; only the slow levelling keeps momentum.

**4. `hidden` loses to a class's `display`.** `.group { display: inline-flex }` beat the `hidden` attribute, so every
brush showed every control; the check passed because it read the property, not the screen. **Rule:** pages carry
`[hidden] { display: none !important; }`, and UI checks test layout (`getBoundingClientRect`), not attributes.

**5. Names repeat across media.** Watercolour and oil each have an "All-round", and a select keyed by name picked the
wrong engine's controls. **Rule:** a brush is identified by medium + name everywhere (option values, records, files).
Bundles also carry `<meta charset="utf-8">`: inlined scripts are read in the page's encoding, and "·" became "Â·".

## The weave grid under thick paint (2026-10-07): a texture bound to the wrong pass

**What happened:** to light the paper under paint from the paint's own height map, I added `u_paperBake` to "the render
call" with a scripted replace of the first matching line. That line also opened the pencil pass's call, so the render
read whatever texture was left in that unit, and the grid got WORSE. Two rounds of physics changes went in to fix a
binding bug. A per-pixel probe of what the renderer actually read (debug look mode 8) found it in one step.

**Rule:** anchor scripted edits on text unique to the function being changed. When a new uniform does not change
what you expect, first output it raw through a debug look and compare it with a probe of the source texture,
before touching the physics.

**Also:** lighting under paint must read the same field the paint was filled against, including the soft-shadow
march (thickness alone shadows a filled weave). A guarded `setPointerCapture` belongs in every pen handler: when it
throws, the whole stroke is lost, and that looked to the owner like "the pen does nothing".

## Scripted edits: build the text, THEN open the file for writing (2026-10-07, media lane)
- A Python patch did `open(p,'w').write(s.replace(a, b),)`. The trailing comma made a tuple, so `write` threw AFTER `open(p,'w')` had already truncated the file. BrushRules.kt was left empty, and the next patch's anchor assert failed on the empty file.
- Rule: compute the whole new text first and assert every anchor. Only then write it with `with open(p, 'w') as f: f.write(out)`. If anything throws before that line, the file is untouched.
- If a file reads back empty after a failed script, `git checkout -- <file>` and reapply. Never patch on top of a truncation.

## Never drop a stash by index from memory (2026-10-07, media lane)
- After a `git stash pop`, every index shifts. I ran `git stash drop stash@{1}` to remove a redundant LANES.md stash and deleted another session's autostash (paper catalogue work) instead. I recovered it with `git fsck --unreachable` and `git stash store`.
- Rule: run `git stash show --stat stash@{N}` IMMEDIATELY before any drop, and drop only what that shows. Stashes in a shared worktree may belong to other sessions: when in doubt, leave them.

## Positional gesture cycles must survive caller reconstruction (Codex, October7)
A picker stored candidate reference identities; its actual InkEditSession caller reconstructs InkLine values each tap, so direct picker tests passed while integrated cycling reset. Compare immutable geometry snapshots in positional order (including copied arrays), keep repeated ids as separate positions, and test the real session gesture path as well as the helper.

## The owner's competitor forensics outrank my theory of them (vector specialist, October11)
I read the owner's Concepts watercolour tests as a ribbon "skin" with decorative end caps and wrote it into R12 and the
design. He corrected it with evidence I had not asked for (the brush picker's dab swatches): rotated dab samples chosen by
pressure and angle, darker-wins inside the stroke, a wash texture as the stroke's alpha. Rule: restate his mechanism
back before designing; treat any alternative I prefer as a lab hypothesis, never as "how X works" in a spec.

## On-canvas tools: copy Concepts' placement, and never grey out an intent (2026-10-12, UI specialist)
- I put the selection's action row UNDER the box (to stay off a rotate arc above it) and gave it a dark frosted pill.
  The owner reversed both: actions ABOVE the selection, the rotate handle BELOW ("your finger covers it", app-wide),
  and an unintrusive row in the paper's own colour with white/black icons by brightness.
- I greyed out the Lines chip when a loop enclosed no whole line. He hit it and called it frustrating: a chip that
  only means something for lines must switch to lines (with a Touching fallback), never sit disabled.
- Rule: for any control that floats over the art, start from where the finger and pen are (handles below, actions
  above) and from the paper (not a dark slab). For any smart default, keep the correction on screen and make every
  chip that implies a mode switch into it. Memory: on-canvas-tools-concepts-placement, automatic-guess-keeps-a-way-back.

## October14 — Verify missing diagnostics and current usage independently
On the Note9, `dumpsys window windows` omits focused-window fields. Treat an absent field as unknown; use full `dumpsys window` and Android's registered Home activity before claiming another app is foreground. The owner correctly reported Home. Also inspect current account usage when a persistent goal reports usageLimited: the account allowed ordinary usage with32% remaining, and the owner explicitly resumed work. Do not consume reset credits or invent a second goal to work around state.

## October 12 — Preserve owner-approved resolution changes when comparing prototypes
The owner prefers the sharper full-resolution watercolor pooling and judges it good overall; darker pooling and grain can be tuned with parameters. An old lower-resolution prototype's perceptual threshold is a useful diagnostic, but it cannot veto an explicitly approved resolution change. Record the actual comparison failure and the owner ruling separately; keep seam, numerical, compositing and mutation gates unchanged. Verify grain and darkness controls against rendered output before tuning. Do not infer missing behavior from a resolution mismatch alone.

## Python text-mode writes CRLF on Windows (Claude/Joybot, 2026-10-15)
Patching Java files with `open(p).read()` / `open(p,'w').write()` silently turned four LF files into CRLF. The app still compiled (text blocks normalise line ends), but the harness that reads `getToolDescriptions()` from source split on `\n`, every line kept a `\r`, the tool regex matched nothing, and 8 checks failed with "0 tools". `grep -q $'\r'` in Git Bash did NOT see the CRs.
- Rule: script edits read and write BYTES (`open(p,'rb').read().decode('utf-8')` … `open(p,'wb').write(s.encode('utf-8'))`), or pass `newline=''`. Check line endings with Python (`b.count(b'\r\n')`), not grep. Put the same rule in every brief that lets an agent script edits.


## Project JSON is pretty-printed: test patterns on a real file (Claude/Joybot, 2026-10-15)
Two Joybot regexes over project.json — `"id":"..."` (to find what a tool added) and `"lastModified":\d+` (to ignore a plain re-save) — never matched, because gson writes `"id": "..."` with a space. Result on the phone: Review rows had no Show me, and every "Undo from here" was refused as "the project has changed". It took two phone rounds to see because the code looked right and compiled.
- Rule: any pattern over a stored file is checked against a REAL file pulled from the device (`adb exec-out run-as com.fadcam.beta cat files/faditor/projects/<id>/project.json`) before it ships; allow `\s*` around every `:` in JSON patterns.

## VisLab: move the space, not the picture; never TIME x a moving speed (Claude/VisLab, 2026-10-18)
Two owner corrections in one day. (1) "Place" for every layer first drew the layer, then moved,
sized and turned the finished picture: the aurora moved like a card with a box edge. The owner
asked why it was not "a particle system in space or vectors on a canvas". Fix: hand the layer's
placement to its own shaders (`uView`: placeIn for full-screen layers, placeOut for points and
lines) so it is generated in that space; cheaper too (no extra pass). (2) Spiral Banner spun
whole turns on every kick: the shader did `rot2(TIME * SPIN)` and the look linked SPIN to the
kick, so each kick moved the angle by (change in speed) x (seconds since start). Fix: knobs used
as `TIME * knob` are "rate" and the host integrates them.
- Rule: a transform control changes the coordinates the effect is computed in, never a picture of it.
- Rule: a speed that can change (music, an edit) is integrated over time, never multiplied by the clock.
- Rule: a refactor of a shader that runs on the phone is measured on the phone before it ships.
  The Words three-part split was pilot-only tested and cost the Note 9 up to 4x (11-19 fps).

## 2026-10-18 — JoyBrush Lead (fork): a merge conflict from editing a peer's lane
- **What happened:** the lead fixed the 1 s first-media-stroke hitch inside MediaLayerEngine/MediaCanvas, the Opus helper's
  lane files, while the helper was changing the same functions. The merge into the integration branch conflicted, and a
  background test run had been launched in the SAME tool batch as the merge, so it briefly ran on a tree with conflict markers.
- **Rule:** (1) never edit a file in another agent's lane: send them the patch and the reason; (2) run
  `git merge-tree --write-tree HEAD <branch>` BEFORE any merge, and start a build only in a later step after `git status`
  shows a clean tree; (3) on a conflict: `git merge --abort`, stop the build, revert or hand off; never resolve it.

## 2026-10-20 — JoyBrush Lead: three small traps from the tile / crash / atlas day
- **`grep FATAL` on a phone log also matches OTHER apps** (a carrier service crashed during a stress loop and stopped it as
  if Joy had). Count `Process: com.fadcam` after FATAL, or the exception text itself.
- **Git Bash paths for Windows programs:** `adb.exe`, `node` and `adb install` want `C:/Temp/...`, not `/c/Temp/...` (adb: "failed to
  stat"; node: opens `C:\c\Temp\...`). Use `cygpath -m` for anything handed to a Windows binary.
- **A flaky crash is worth a stress loop plus a diagnostic build, not more reading.** The palette-knife "duplicate after texture
  ownership" (about 1 run in 8) took two diagnostic APKs: log double releases with both stacks, loop the brushes that trigger it.
- **The commit hook blocks device serials and the Windows user path** in new files (even in scripts). Resolve the serial with
  `adb devices -l | grep SM_N960U` and the folders with `$LOCALAPPDATA`.
- **A hash compare between two builds only judges deterministic cells.** Check the hash of a build against ITSELF on a board the
  change does not touch first: Sable, Bristle and every media brush differed run to run, so only the stamp brushes could be judged.

## 2026-10-21 — JoyBrush Lead: what made the atlas fast on the Note 9 (and what did not)
- **On this tiled GPU a pass costs in proportion to its TARGET, not to what it draws.** Same build, atlas capped at 4 x 6 slots
  instead of 6 x 6: update and bead per pixel about half. A scissor round what the pass draws bounds it (MediaAtlasGl.drawRect).
  Any big render target here: scissor every pass. One unscissored blended draw (the wet input in one draw, clipped in the
  shader) cost 70 ms a frame against 10.
- **Measure per pixel, not per frame.** A pixel counter (`wet.kpx`) showed the atlas simulating FEWER pixels yet costing more;
  without it the cause looked like the shader. And an engine that does more real work (water the window cut off) is not slower.
- **A pile-up has a cliff.** Per-step cost 1.35x the window's made oil frames 3x slower: slow frames gather more input, more
  steps. Cut the per-step cost to parity, or the steps per frame (PasteSpacing), not just the average.
- **Test the expensive idea's cost before keeping it.** The half-resolution drip field cut the flux 21 % and added a pass
  costing twice that: dropped. Time both sides on the phone before committing.
- **Never edit the worktree while a build of it runs** (the build picks up half the change). Wait for the APK copy, or build in
  another worktree.
- **The bench screenshot is the FIRST brush's.** Put the brush to judge first in the list.
- **A failed build leaves the last APK in place.** `build && cp apk` still copied a stale APK when the wrapper's exit code was 0;
  copy only after `grep -q "BUILD SUCCESSFUL"` on the build log, and delete the copy name first.

## 2026-10-21 — JoyBrush Lead: coarse water, and a knob that was never wired
- **A brush knob can be dead end to end and nobody notices.** Watercolour granulation (`WetBrush.gran`, with a slider) never
  reached the shader: `u_gran` was absent from `wetUniforms` and an unset uniform reads 0. The lab set it per scenario; the
  Kotlin port dropped it. The owner spotted it by eye. When porting a shader, list its uniforms and grep that every one is set.
- **Kotlin `a + if (c) x else y + z` puts `+ z` inside the else.** Two conditional program lists appended without parentheses
  meant the window engine never built the coarse programs (NPE only on device). Parenthesise each `if` in a `+` chain.
- **Have the device probe report WHERE it failed** (file:line of the top frames): "NullPointerException" alone cost a build.
- **Per-stage timing before believing a cost model.** Coarse water cut the flux 5x, yet the frame barely moved: the look was 60 %
  of it (drawn per wet tile with overlapping halos). Measure the whole frame by stage first, then pick the lever.
- **The owner's eye is the judge of a quality trade.** A faster water that looks blobbier is not shipped as the default; keep it
  selectable and say plainly why it lost.

## 2026-10-21 (afternoon) — JoyBrush Lead: water jobs
- **A "fast" build can be fast because it skipped the work.** The first water-jobs build drew the dabs' look only when a job
  started (the dirty rect was taken there), so its 30-59 ms frames hid marks that did not show. Count what each frame draws
  (px, pieces) beside its time before believing a win.
- **Bench phase timers glFinish around every section**: many small calls (one look piece each) inflate the bench far beyond
  the real cost. Batch the calls (one renderLook for all pieces) and the bench and the phone both speed up.
- **Halo only where the body changes.** Input not yet in the water changes colour, not paint body: its look needs no
  shading halo; 200-450 k px a frame fell to 50-70 k.
## 2026-10-22 — VisLab: a shell ate the web pilot's $$
- **Never pass JavaScript (or any text with `$$`, `$(`, backticks) through a shell command or an unquoted heredoc.**
  A 10-18 edit to `tools/vislab-web/vislab-app.js` went through bash, which expanded `$$` (the pilot's query helper) into
  its process number: `53436('.pill', input)`. Every choice button (Order, Look, Colour by) then threw "is not a
  function" on click, unseen until the owner hit it four days later. Edit code with the Write/Edit tools or a script
  FILE written by them, then run `node --check` on the result and grep it for bare 4-7 digit calls
  (`[^A-Za-z0-9_.'"#x][0-9]{4,7}\(`).
## 2026-10-22 — Studio: undo steps lost after an export
- **Before freeing a field to save memory, grep who saves it to disk.** Export start nulled every in-session undo snapshot
  (a leftover from in-process export); the undo sidecar saves exactly those snapshots, so leaving the editor after any
  export dropped every step of the session (48 recorded, 46 reloaded) and the first undo after reopening reverted an
  older edit. Repro on the phone: `releaseSnapshotMemory: cleared 3` in logcat, then `Loaded 38` instead of 41.
- **A throttle defers, it never drops.** A baseline capture skipped as "too soon" left the baseline stale until some later
  edit, so that edit (however much later) shared the previous edit's before-state and a reopened history merged the two.

## October 24 — A refused phone claim must stop everything after it
- **Never chain an install after `phone.ps1 claim` with `;`.** The claim was REFUSED (another session was mid-test),
  the chain carried on, and `build-install.sh` reinstalled the app under them. Check the claim's answer first
  (`claim ... && install`), and read `phone.ps1 who` before every phone step after a long gap.
- `build-install.sh` now refuses to install while someone else holds a fresh lock (it strips the BOM PowerShell
  writes, so the holder's own name still matches `PHONE_OWNER`).
- **Never commit with `-c core.hooksPath=`** (or `--no-verify`): it skips `.githooks/pre-commit`, the guard that keeps
  the owner's personal identifiers out of the repo. A 10-24 push did; the guard was run on it afterwards (clean).

## 2026-10-27: a background build that never started
- A background Bash line began with a stray `cat > file` (no heredoc), which waited on stdin forever, so the Gradle script after it never ran and no lock file appeared. Found only because the lock was missing when it should have been held.
- Rule: write build scripts with the Write tool, then launch them with a bare `bash script.sh`. When a background build's lock file or log is missing a minute in, treat it as not started.
- Also: a fresh `git worktree` has no `local.properties` (copy it from the canonical checkout), and the joybrush build has no wrapper of its own (`./gradlew -p joybrush ...` from the root).

## 2026-10-27: a GLSL keyword broke every media brush on the Note 9
- A local named `flat` in jb_paste.glsl is an interpolation keyword; the JVM tests cannot compile shaders, so the build was green and the phone refused all pencil, watercolour and oil.
- Rule: after any shader edit, run a media device probe (mediaUndoProbe) before telling anyone it is on the phone, and grep the log for "compile failed". Avoid GLSL reserved words (flat, smooth, sample, patch, input, output, filter, common, active) as names.

## 2026-10-27 — Project lead: staleness, session tails and a key in tasks/
- **Never list an item as open from an old list without checking it.** A loose-ends report repeated "Viz Lab room has
  no screen: remove it or build one" from a 10-15 `todo.md` while the same report said VisLab R1-R7 were built; the room
  had been built and wired into the lobby days before. Rule: every open item cites its source and that source's date,
  and gets a `git log` / `git grep` check against current code before it is reported. Unchecked items are labelled
  "unverified", never "open".
- **A session's last messages are mostly the owner's feedback, not its state.** To learn where a session stands, read
  its handoff, its roadmap rows and the git log of its branch; use the transcript tail only to find those.
- **Never `git add` the whole of `tasks/`.** `tasks/api.txt` (untracked) holds a real API key; a rescue commit that swept
  `tasks/` was refused by GitHub push protection. Add explicit paths, and scan staged text for `sk-` style keys first.
- **The main folder is not a safe place for finished work.** A whole Codex feature (timeline marks) and the binding UI
  design records sat uncommitted there for days. When you stop, commit and push, even to a WIP branch.
- **Search every branch for an item before building it.** On 10-27 VisLab R8 was built twice, in two worktrees, by two sessions, because each looked only at its own folder and the roadmap row. Before starting a roadmap or job item: `git branch -a --list`, `git log --all --oneline --grep=<item>`, and read the BOARD claims. If the item exists on any branch, extend that one.

## 2026-10-28 — Project lead: check owner rulings before recommending a cut
- I put "cut Forensics and Annotation from the launch build" to the owner (S20) from an audit's recommendation. He had already ruled
  (HANDOFF_STUDIO_UI_20261017 "OWNER DECISIONS"; DESIGN_JOY_CREATOR.md §7) that Remote and Smart Detection are launch
  features and forensics is to be rebranded and folded in. **Rule:** before any owner item that removes a feature, grep the
  OWNER DECISIONS sections, DESIGN_JOY_CREATOR.md, INBOX.md and STATE for that feature's name, and quote what was ruled.

## October29 — canonical folder rename
- Use C:/+Projects/JoyCreator, not the retired Screenrecorder/FadCam path. Read its current AGENTS, ROADMAP, BOARD and AGENT_START before relying on an old worktree handoff.
- Check the new canonical private devices.local.sh before asking the owner to recreate a missing device mapping. Serial identities remain untracked; never choose adb's first phone.
- Watcher and local.properties operational helpers must follow the renamed root. Existing repaired isolated worktrees can remain; never reset the primary's unsaved files.

## 2026-10-30 — Engine Lead: landing HYG-2
- A bench printing `done` proves nothing: read each report's pass field, and pass the right brush. My first run "finished" with oil and water never tested.
- Before merging a branch, read `git log base..branch` and its diffstat. `lead/paper-cache` looked like one fix but carried a test snapshot and 38,000 deleted lines; cherry-pick the fix.
- Adding a SelectBench shot means adding its step and PNG to `select_bench_manifest.json`, or the host runner stops mid-run.

## 2026-10-31 — Engine Lead: phone runs and disk
- A phone run with no timeout can hang for hours when USB drops. Every adb call gets a timeout, and each step checks the phone is still there.
- Pass the switch a check depends on: lineParity with lines off "fails" everything and proves nothing.
- Compare a suspect brush with and without the change on one base before blaming either. Texture differs run to run by design.
- A cure found for one path (one paint pass a frame, 10-19) belongs on every path with the same shape: ordinary strokes stalled for 11 more days.
- Each job that makes a C:/Temp copy removes it when landed: 178 copies and their builds filled the disk. Check for unsaved or unpushed work first.
- One unreadable tile must never cost the whole drawing: a save reads everything, so a repair belongs before the read, and the owner is told what was lost.
- Attach a debugger before quitting a failing app: unsaved work lived only in that process, and jdb on the debuggable build found the tile and let the save finish.
- Measure from the owner's picture too: frames per stroke went up while his curves went sawtooth. A speed number alone does not accept a spacing change.

## 2026-10-31 — Shared folder copy
- A fix that stops new bad data must also repair the bad data already saved: the 10-18 adoption guard left one wrong remembered path writing over a drawing's folder copy for 13 days.

## 2026-10-31 — The razor-cut eraser
- An error path that throws work away needs the same test as the happy path: the catch released the engine unwritten, and the two copies of the paint disagreed without either knowing.
- Straight axis-aligned edges in paint are never the brush: read them as bookkeeping (a rectangle, a tile, a copy) before touching the paint rules.
- A catch that only shows a toast loses the evidence: log the stack there. The cause of this failure can't be recovered now.
- Press Home, then wait for the save's `.tmp` to appear and go. An empty folder the moment after Home proves nothing: the force-stop after it cut a save off at 15:00.
- A shell `&&` after a failed lock still let the next line run and remove the lock at the end: take a lock with an exit on failure and a trap.
- One fix for a failure path covers one path: the refused frame reached the same stale stores a minute after the failed frame was fixed. List every way out of a frame.
- Before raising a limit, find what it protects: the 256 MB paint room looked like a guess, but saves hold all of it in a 512 MB heap. A code review caught what the phone test had not reached.
- A freed name is not a dead name: delete a GL object once, and clear every record of it when you do. A stale id looks like a real tile.
- A probe that passes without reaching the bug proves nothing: count whether the condition happened. 32 textures survived, but no name was reused, so the double delete never had a victim.
- A stricter test that fails is not proof of the bug it was aimed at. Check the control first: two water runs differ by 87 tiles, so 18 more said nothing. I called it proof to the owner and had to take it back.

## 2026-11-11 TextLab: a handful of blockbusters, never a shelf of presets (owner)
- I showed thirteen looks from one pass. The owner: "early 90s computer graphics", "cute Microsoft presets", desaturated, leaning on glow. The bar for any look is a movie poster.
- Finish ONE look to that bar before starting the next. Never widen the set while the best one is still weak; a preset nobody would use costs more than a missing one.
- Glow and bloom are a finish, never the execution. Judge a look with bloom off first; if it is weak then, it is weak.
- Check colour at the source before blaming the screen: a film curve applied to each colour channel bleaches bright colours toward white. Use one that keeps the hue.
- Model the real object, never the effect. Neon is gas in a bent glass rod: thick tube, bends that cannot be sharp, gas that gathers and drifts, a window-light on the glass, tie wires, a strike that catches in patches. An inner and outer glow on an outline is the cheap version everyone ships (owner, with a photo of a real sign).
- Match the reference first, then generalise. My first real-neon pass was too thick because I built from my idea of the object; the owner's photo had the answer (one thin tube writes each letter of a small sign; a big sign's tube runs round the outline). Measure the reference (tube width against letter height) before choosing numbers.
- A real thing has rules; find the rule and build from it. Neon: a letter is as few tubes as still read, and one tube never joins another (it stops short, doubles back or crosses over); every tube has two ends that turn back to the case, often painted black. Thickening a typeface can never obey that, so the letters became centre-line paths (`tubefont.json`).
- Seven looks judged from one or two frames each is the same mistake as thirteen: three came back "completely unconvincing". A look assembled from existing knobs is a guess. Each new material needs its own real features (rock: broken edge, relief, dark hollows, patchy colour; ice: milky middle, fractures, frost, snow) and a close look before it is shown.
- What reads as cheap: even flat light, fat 45-degree depth, pastel stages, big star sparkles, a white halo. What reads as film: deep blacks, one hard key light, thin crisp bevels, real studio reflections, small surface wear, restraint.
- A change to the SHAPE (a drip, a chip) made at one point and then blurred with its untouched neighbours is diluted to nothing: put new shape in with its own pass, then round it. And when a URL goes to the phone through `adb shell "... -d '...'"`, write `&` bare inside the single quotes: a backslash there is kept, and silently changed which looks were timed (TextLab, 2026-11-11).
- What a material throws off must be MADE OF that material. Water with sprite bubbles round it: the owner saw at once that "the drip particle emitters don't look as good as the rest of the text". A drop that leaves water is a true shape in the same field with the same finish, never a sprite beside it (TextLab, 2026-11-12).
- A dissolve convinces only if what LEAVES visibly comes from what DISAPPEARS: the same place, the same moment, the same grain, starting from rest. Soft round sprites read as "round clusters"; more particles did not fix it. What did: draw the thing's own grains, carried along the wind (for sand, one look upwind per pixel), and let particles be only the stray ones (owner on Dust, 2026-11-12).
- Do not polish painted backdrops for a text look: there will be video, a visualiser or a picture behind. Give Clear and his own picture, and judge the look over those (owner, 2026-11-12).
- Weathering is LAYERS with thickness, not a colour swap. The first Rust (paint patches recoloured to rust) was "needs a lot of improvement". What the owner's photographs showed: a coat that breaks in sharp flakes standing proud of an older coat, rough many-coloured rust (mostly deep red-brown, orange only where fresh, black pits), the frame and seams going first, the object's own construction (plates, rivets). Look at the reference up close before writing the shader; then compare up close again (TextLab, 2026-11-12).
- A worn object has as many LIGHTING models as it has materials: bare metal (bright, brushed, its highlight across the grain and moving with the tilt), paint (a satin sheen), rust (no shine at all). One shared shine knob made all three look alike (owner, 2026-11-12). Rivets and other fixings follow the maker's rule (a rivet at every corner, evenly spaced between, a fixed distance in from the edge), never random scatter.
- On the Note 9 a GPU program's SIZE costs more than its work: code switched off by a setting still slows the rest, and splitting one big program into two passes (with a 32-bit target between) took Rusted from 45 to 20 ms. Guesses about what the compiler will do were wrong three times in one night (a shared search, a compile-time kind, a loop of unknown length): time every change on the phone, and prove the picture unchanged with a pixel comparison, before keeping it (TextLab T13, 2026-11-13).

### Joybot visual fidelity — 2026-11-09
- Match approved home/expression/turnaround references directly: open eyes are ribbed illuminated headlamp lenses with gold bezels; closed eyes may be curved lines. Preserve the polished fine-crackle blue shell material.
- Always use the backpack turnaround: two distinct canisters, blue caps, pink bands, central connector and brass nozzles; inspect visible profile silhouettes before delivery.

- Collage extraction: isolate complete connected artwork and associated props before cropping; never assume uniform grid boundaries are clean. Trim alpha bounds, pad to a square, and inspect a contact sheet for adjacent-pose bleed.

- Sprite animations: every prop must emerge from behind Joybot, backpack, or belly door, never from a frame edge. Reserve transparent safety padding for maximum motion. Animate floating symbols and push mouth/finger acting with controlled squash-and-stretch.

SCALE LOCK (owner correction): Keep Joybot at the earlier approved full scale consistently across ALL sheets. Do not shrink the whole scene to add padding. Existing small transparent margin is enough. Solve clipping by changing prop angle, articulation, fold, position or reveal route within the cell. Keep character body scale and anchor consistent; squash/stretch is temporary acting around that common scale. The latest tiny video-choice generation is rejected.

## 2026-11-13 - Never put a timeout around a build that holds the shared lock
A `timeout` around a script that waits for `jb-gradle.lock`, takes it and runs Gradle killed Gradle mid-build and left the lock file behind, blocking every lane until removed by hand. Run lock-holding builds in the background with no timeout and wait on their completion; if a run is cut anyway, check the lock file and remove it only if its text is yours.

## 2026-11-14 - A phone command chain must stop when the claim is refused
One shell line ran `phone.ps1 claim`, then Home, `adb install` and a relaunch, without checking the claim. The claim was refused (another session held the Note 9 for its before/after shots), and the install still went over its build. Rule: claim in its own step; go on only if the output says "claimed", e.g. `phone.ps1 claim ... | grep -q claimed || exit 1` at the start of any chain that touches the phone. Raw adb never replaces the claim.

Repeated 11-14 23:01 by the brush lane (a PowerShell line pressed Home after a refused claim; the press landed between another lane's taps and opened the phone's email app). Also check the lock's first line is your name right before EACH input, launch or install, not only at a script's start: a helper like `mine() { [ "$(head -1 $LOCK)" = "<you>" ] || exit 3; }` in front of every `adb shell input`.
Repeated 11-15 02:40 by the TAB-1 sizes lane (its claim lost a same-second race to the lobby lane; the tool refused the install and taps, but raw `adb shell input keyevent` Home/Back still landed in the other lane's test). Raw key presses never check the lock: route them through a `who` check too.
Repeated 11-15 13:17 by the Play build lane, in PowerShell: `claim` piped to `Out-Null` hid the refusal, and the raw `adb shell am force-stop` / `run-as cp` / `sed` that followed changed the bug hunt's Fold (its app stopped once, a throwaway project appeared). In PowerShell: `$r = .\tools\phone.ps1 claim $h; if ($r -notmatch 'claimed by') { throw $r }` as its own call, and never pipe a claim to Out-Null.

## 2026-11-14 - Joybot always animates, and he lives lower left
The owner corrected two things in the first wiring of his sprite sheet. (1) I made Joybot hold a still pose when the phone's "remove animations" setting is on, because a code comment said the Note 9 has animations off. He did not know why it would be: "he's a character that guides you. He needs to be animated." Joybot's own frames, sway and squash never follow that setting; a comment about a device is not the owner's choice. (2) I left him lower right. Lower right is the person (the send button); lower left is Joybot, and his speech bubbles carry a tail that points at him.

## 2026-11-16 - Read the screen, not the constants; and check which phone a command goes to
Two of my own slips in FX-1 (Joybot carries your work between rooms), both caught on a device before they reached the owner's hands.
(1) I told the owner Studio sits to the LEFT of JoyBrush on the lobby dial, from the order of the `ROOM_` constants. The dial on the
phone reads Studio, Capture, SpriteLab, Avatar, VisLab, TextLab, JoyBrush and round again: Studio is the next room to the RIGHT. A
whole show had been designed to bring the room in from the wrong side. **Rule: anything about where a thing is on screen is read off the
running app (a screenshot), never off the order of constants or an enum.** (2) A `$env:PHONE_SLOT = 'fold'` set in one PowerShell tool
call was still set in the next, and an install meant for the Note 9 went to the Fold. Both are test devices, so nothing was lost.
**Rule: print the slot (`"slot: [$env:PHONE_SLOT]"`) and clear it at the top of every command that installs or taps, and read the
device's own clock or model back before believing where it went.**

## 2026-11-20 - Fixing one complaint must not take away what already worked

The owner's complaint about matching two head angles was one thing: where two dots sat on top of each other he picked up the
wrong one. I answered it by rebuilding the whole flow (the drawing swapped under the finger after the first tap, and only the
solid drawing's dots could be moved). He called it a regression: "how you had it before was easier, where I could click on any
of the buttons from any of the angles". **Rule: fix the thing that was reported and keep the rest of the interaction as it was;
if a rebuild seems better, keep the old behaviour reachable and say so.** And when two states are told apart by colour, the
colour belongs to the thing (this drawing is always blue, that one always pink), never to its state of the moment.

## 2026-11-21: folding everything away is not organising it (AVA-1 pilot, round 9)

An audit said the cards were too long, so I folded every section shut and added more controls. The owner's next pass:
"all the options are drilled closed so I keep having to open them", "a zillion drawers with one single button", and the simple
acts ("I just want to nudge that part over", turn a part) were "frustratingly hidden". Two of my previews also lied: Build showed
a stance with the hands in the air that Perform plants, and a slider detached the arms from the body. And a button press threw
the card back to its top, away from what he had just changed. **Rules: order a surface by what the user does first (bring it in,
wire it up, make it look right in one place, then in every pose, then moving, then playing); keep sections open and put only the
seldom-used ones behind ONE drawer; the plain acts (move, turn, put back) are one tap from anywhere; a still view never shows
what the moving one will not do; an edit never moves the page; a part in focus is never under the floating buttons.** When a
repair cannot reach the user's own saved copy, repair that copy too (once, undoable) instead of asking him three times.

## 2026-11-21: a value kept "relative" must say relative to what (AVA-1)
- The all-fours stance kept each hand placement as a difference from the worked-out placement, in the torso's frame. Changing the tip turned that frame, so the same numbers meant a different place and the limbs came off the body. Rule: when a setting re-derives a pose, carry hand edits across in picture terms, and test the setting with a character that HAS hand edits, not the clean demo.
- A script that only switches a feature on is not a test of it. Drag the real control with the mouse, then switch away and back.
- 2026-11-21 (AVA-1): a test must be shown to FAIL on the fault before its pass means anything. My first break test passed the very bug it was written for (it measured distance to a bounding box). Feed every new test the old broken behaviour first.
- 2026-11-21 (AVA-1): a test that reaches round the room (pushes a pin into the list, sets a flag to null) tests nothing the user can do, and hides the fault when the fix lives in the real function. The helper's pins and held-pose checks did this; they now call what the button calls. Also: a check that assumes a clean slate fails for the wrong reason after another test; compare before and after instead.
- 2026-11-21 (AVA-1, Scenes): the owner asked for scenes to "integrate easily with" Perform and I built a second room beside it, with its own rail, its own Play and a menu-only way in. He called it "a separate app taped on". A new ability goes INSIDE the surface people already use, reached from where they already are; when the owner has sketched the way in, build that way in. An argument I won in talk ("a scene sits above the character") is not a licence to restructure the room. And before building: does Video Studio already do this, and well? Then plug it in.
- 2026-11-22 (AVA-1): I told the owner building the phone room would be "weeks of work" and used it to argue for keeping Avatar Studio out of the launch. He: "AI can't judge time well. Avatar Studio will ship in Joy Creator." Never estimate work in human time or let a guessed duration steer a decision; give the steps and what each needs, and leave timing to him.
- 2026-11-22 (FACE-1, face pins round 5): my check read the pins' positions from the numbers I had set (style left/top), so it passed while every pin was drawn 46 points above the finger on the phone (the layer sat against the page, not the stage). Measure what the eye sees (the drawn element's own box against the finger) and start a drag where the thing is drawn. Also check on the device, not only a PC window at phone size: the layout above the stage differs.
## Budget-limited reviews · November 19, 2026

When the owner asks to conserve review credits, keep concurrency small, checkpoint each verified finding to the Explorer-visible audit immediately, and close each research lane after its strongest findings. A larger coverage list is useful only when each lane returns a durable result.

## 2026-11-24: an undo gap is only a gap if no layer above records it (undo sweep)
- A read-only helper said Studio's Hide / Lock / Pass-through had no undo step, and I added one. They already had one: `ObjectDrawer` records every header toggle through its `undoSink`, one level above the call site, so each tap would have cost two presses. Before adding a step, look for the container's own recorder (drawer undo sinks, `beginEdit`/`endEdit` brackets, a session-close commit) as well as the method's callers. And a helper's "no step" is a lead to check in the code, never a finding to act on.

## 2026-11-26: pin the requested phone transport (STU-7)
- When the owner connects the Note 9 over Wi-Fi, confirm the model and TCP connection in the Android device list before driving it. Pin the same Wi-Fi target for the lock, capture, and recovery checks, and recheck the target after a reconnect.

## 2026-11-27: align the device matrix with the owner’s Android target (STU-7)
- Keep the supported platform and the physical performance floor distinct. The available Snapdragon Note 9 anchors timing checks. Use the existing Android test fleet to broaden coverage, and report evidence by device and OS. A device the owner has explicitly ruled out is recorded as untested outside the required matrix.

- 11-28 (Avatar lead): a UI port split across fast sessions passed every parity test yet looked unlike Studio (emoji icons, half-empty columns, off-spec radii); the owner caught it. Rule: name one session as the look owner from day one, using Studio's own drawables, sizes and palette, with before/after emulator screenshots judged against Studio, checked by the lead at each landing.

- 2026-11-28 (STU-7): a review page sent to the owner showed no pictures, because it linked to images in the repo and only the page itself was sent. Before sending a page to the owner, embed every image (data URIs) or publish it with its files. Open it from where he will open it before saying it is ready.

- 2026-12-04 (UI-DIALOGS): I treated the playhead marks sheet as a finished reference; the owner called it "a good start", not a finished design (its edge melted into the graffiti behind it). Before building a family on top of a reference, ask what is still wrong with it and offer fixes for that first. He also set the slant rule for button rows: square start, slanted joints, square end for a finished set; a progression leaves its last edge slanted; one direction per row (rows may differ).

- 12-04 (Joybot sprites, owner's review of cloud jobs 21-22): new Joybot motion replaced old details instead of adding to them (the wall sparks vanished) and broke a standing ruling (the card flipped in 3D; he rotates in z only). Rule: before changing how he moves, list what he already does, down to the small touches, and read [the principles](joybot/JOYBOT_ANIMATION_PRINCIPLES.md) Part 1; every cloud brief for Joybot links them and says "add, never replace".

- 12-04 (same lane): the rest-clock fix passed 70k host checks while the director froze him in his idle on a real run (a flourish waiting for its picture was swallowed by `keeps()`). Host tests cover the pure classes, not `JoybotDirector`'s state. Rule: a change to how he chooses what to do is not done until `tools/cloud/emulator/scripts/joybot_life.sh` (or a phone) shows it in his log, `adb logcat -s JoybotLife`.

- 12-04 (UI-DIALOGS round 4): I spread two notes past the thing they named. "Black, not grey" was about the yes/no option buttons; I made list and menu rows black and outlined too. "Move the icon over" was about Delete; I moved every row. I also stripped the toast's title tab. He liked the round-1 rows better ("keep literally everything the same except for the Delete"). Rule: apply a note only to the element it names, and leave everything else as he last approved it. When a requested value does not do the job (10 dp did not clear Joybot), show it on a dial next to the value that does, and do not quietly swap it.

- 12-04 (JoyBrush on-brand options page): two layout misses on an options page. (1) The picks sat at the bottom, so he could not see a choice and its effect at once. (2) I bundled parts he might want apart (keyline with the title tab, grey tiles with icons). Rule: on an options page, keep one scrolling picker beside the live previews, and every change shows at once (flash what changed). Give every visual part its own row; only bundle parts in "whole look" presets. Also, he finds a plain keyline looks like an ordinary stroke: offer designed edges (light-catch, rim, lift) instead.

- 12-05 (BRUSH-DRAG, Note 9): the JoyBrush bench screen closes itself when its run ends, and a Back key afterwards drops into whatever Joy Creator screen is under it. Mine landed on the owner's open Studio project; a tap meant for the brush button selected his background clip (no edit, nothing moved, checked by screenshot diff). Rule: keep the bench open with `--es jb_bench_then "'wait 240000'"`, and read `mCurrentFocus` right before EVERY tap or key on a phone; if it is not JoyBrushActivity, stop. Never press Back to "close" a bench screen.

- 12-05 (STU-7 final): `git rebase origin/joy-creator ... | tail -3 && git push origin HEAD:joy-creator` pushed in the middle of a stopped rebase, because `tail` succeeded, not the rebase. The commits already applied were tested and clean, so no harm, but it could have published half a series. Never pipe a rebase or merge into `tail` before `&&`; check `git status` (no rebase in progress) before any push to the shared branch.

- 12-05 (DOOR-4): `rm -rf "$TMP"` in a Bash call deleted part of the WINDOWS TEMP FOLDER: the variable I had set in an earlier call was gone (each Bash call is a fresh shell) and Windows always defines `TMP` as `%LOCALAPPDATA%\Temp`. Stopped within two minutes; lock files and most of Temp survived, but other sessions' scratch/background logs may have gone. The same mistake also put another branch into my index (`git --work-tree=X checkout <branch> -- .` writes the index too; `git reset` put it back). **Rules:** never name a scratch variable `TMP`, `TEMP`, `TMPDIR`, `HOME`; never `rm -rf "$VAR"` unless the same command set VAR and checked it (`[ -n "$D" ] && [ "${D#*scratchpad}" != "$D" ]`); make scratch folders only under the session scratchpad with a literal path; to make a branch with one extra file use `git worktree add` or `git commit-tree`, never a work-tree checkout.

- 12-07 (STU-4 fixes): I landed three Studio fixes on joy-creator with only host tests and emulator proof, then listed the Note 9 checks as owed because the 295 MB APK download was slow. The lead's rule for the run was phone pass first, then merge. Rule: a fix lands only after its phone check passes; if the cloud APK is slow to download, build locally (`./gradlew --offline assembleDefaultDebug` in the worktree, with a copy of the main folder's local.properties) instead of landing unchecked.
- 12-05 (UI-DIALOGS Note 9 pen check, orchestrator correction): I held the Note 9 lock while a cloud fix build ran and downloaded, while Select, oil heap and motion blur waited behind me. Rule: hold the phone lock only while actually installing or driving the phone. Release it before any build, download or code change, and claim it again (wait, never force) once the APK is on disk and ready to install.

- 12-08 (UI-DIALOGS keyboard): two rules for any window we draw ourselves. (1) An `AlertDialog` whose content we replace (`setContentView`, `setCustomTitle`) is marked `FLAG_ALT_FOCUSABLE_IM`: its text boxes take the cursor and no keyboard comes. Clear it. "Taps do not open the keyboard" is a real bug until `dumpsys window` says otherwise, never "a robot limitation". (2) On Android 10 a full-screen dialog window gets no keyboard height in its insets even with ADJUST_RESIZE: measure `getWindowVisibleDisplayFrame` (`dialogkit/KeyboardCover`). A source-reading test cannot prove a layout fix; the cloud emulator shows the keyboard (`settings put secure show_ime_with_hard_keyboard 1`).

- 12-07 (STU-7 video trails): I spent two cloud rounds fixing real but secondary rule mismatches before I knew which route the playing preview had drawn. It had drawn none of them: one frame threw "Empty trail", and that exception turned the preview's whole indexed-footage route off for the session (`highFootageFailed`), so every later frame was the plain one-frame blur. Rule: when a preview and an export disagree, first log which route drew the compared frame and whether a route has failed (the `MOTION_READBACK ... footage=` line does this for footage); read the logcat for the route's own warning before touching any maths. Also: on the cloud emulator the playing preview draws about one frame a second, so a test that needs every playing frame (a trail) must slow the player (`FaditorPlayerManager.setPlaybackSpeed`), and the emulator artifacts are fetched in seconds by reading only the wanted files out of the zip with HTTP ranges.

## 2026-12-08: an emulator screenshot can be a stale frame

- Heavy screens (TextLab, tablet, VisLab) can stall the cloud emulator's graphics (`dequeueBuffer failed -110`): every later
  screenshot is the same picture, status clock included. Before calling a layout failure, compare the clock and the view dump,
  and settle it on the Note 9.

## 2026-12-09: a wait-for-the-phone loop must stop when the claim fails

- A `for ... until free` loop that times out falls through to the next command. Chained with `;`, the phone script then ran
  while another worker held the Note 9 (and force-stopped the app under their check). Gate the run on the claim itself:
  run only when `phone.ps1 holds` exits 0 for your holder name (it prints REFUSED and exits 3 otherwise). Wrap the run so a failed claim sends nothing to the phone. For long checks, use the queue (`C:\Temp\phone-queue`): its runner holds the lock.

## 2026-12-09: `find /sdcard` finds nothing on the Note 9; it has two Joy folders (TEXT-1 worker)
- Three queue scripts lost their phone turn on "no Supplies/Looks folder": `/sdcard` is a link, and `find /sdcard ...`
  does not follow it. Write `find /sdcard/ ...` (trailing slash).
- The Note 9 has two Joy Creator folders (`Joy Creator`, `JoyCreatorPlayTest`). A script that writes TEST files for
  the app to open must write them into every `*/Supplies/Looks` it finds, or check which one the app is using.
- Test-run the script's FIRST phone-facing lookup by hand (a raw read is allowed) before queueing, not only its
  refusal path: the refusal test never reaches the lookup.

## Auto-resolving rebase conflicts (2026-12-09)
- A retry loop that resolves conflicts with a helper must STOP when the helper refuses, never `git add` the file anyway. Mine did and pushed conflict markers in `run-studio-all.sh` to joy-creator (repaired 6b67fd194 minutes later). Check `grep -c '<<<<<<<'` on every resolved file before `git add`, and again on the pushed tree.

## 2026-12-09 Cloud emulator runs use joy-creator's scripts (Joybot lane)
- `tools/cloud-build.ps1 emulator <branch> <script>` builds the branch's APK but takes the workflow, and with it
  `tools/cloud/emulator/scripts/<script>.sh`, from **joy-creator**. A script edited on a branch is ignored until it lands:
  three runs checked old expectations against new code. Set `$env:CLOUD_BUILD_WORKFLOW_REF=<your pushed branch>` first.
  Tell-tale: a step you just added is missing from the `mcp_*.json` files.

## 2026-12-10 Phone-queue scripts: two traps a cloud emulator hides (front door + files lane)
- A room's own activity (JoyBrushActivity and others) is not exported: on a real phone `am start -n` from adb only
  prints "Starting:" and nothing opens, while the cloud emulator starts it anyway. Open rooms through the debug door:
  `am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room joybrush` (rooms: lobby, library, joybrush,
  studio, vislab, textlab, avatar, joybot-chat, packs).
- The Note 9 (Android 10) `dumpsys activity activities` has no `topResumedActivity` line; match
  `topResumedActivity|mResumedActivity` when checking which app is in front.
- 2026-12-10 (tween-finish lane): never `git commit -a` in a worktree where a subagent is editing: it swept an agent's unfinished AVA-k into a docs commit. Commit named paths only. And check BOARD **and** `git log origin/joy-creator --grep <row>` before starting a row: AVA-k had already landed from another lane.

- Library checks need no screen dump: `am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room library --ez all true -e q <words> --ez sheet true`
  shows every kind (the remembered chip is ignored), fills the search, opens the first match's sheet, and logs `LibraryDoor: shown N: names [pinned]`
  and `LibraryDoor: row <words> at x,y` for each sheet row: tap those coordinates (emulator library_door 9/9, 12-10).

- 2026-12-10 (Joybot lane): a harness "pass" is its EXIT CODE, never a grep of its output: I filtered run-lane.sh to its assertion lines, missed LaneShipTest's NPE, and reported green twice. Run `cmd > log; echo exit=$?` and read the tail. Studio code (StudioLayerOrder, ExportService) must never reach a Joybot view class: Studio's JVM harnesses compile app sources with a stub Context (null preferences). Wait for the cloud run you started before landing.

- 2026-12-10 (Avatar AVA-i): a new strings file must not reuse a name another file already has: `avatar_door_pictures` was in the room's strings, the build refused it, and two emulator runs tested nothing. Then a sed rename caught `_hover` too. Before pushing res or `R.string` edits, run a duplicate-name check over `app/src/main/res/values*/*.xml` and a missing-name check over the classes you touched; read "failed step: Build" before reading any result folder (a failed build leaves the previous run's pictures there).

## 12-10: a phone check never touches a project it did not create (phone sweep)
- Entry 244 tapped Studio's Text button inside another worker's TEST fixture and saved a stray text object; my cleanup (Undo, entry 251) removed exactly that text (CORRECTED later by studio-bugs: I first thought it had emptied the project, but the project had no clips and the 5 s "clip" was Studio's blank filler), yet Redo was lost on reopen, a real app bug (STU-UNDO-a). A debug-door check must make its OWN TEST project (name it TEST-<entry>) and only touch that. Check what a step contained before calling damage: compare the BEFORE picture with an earlier one of the same project.
- Rule: the Text/Add buttons change the project. A look-only entry opens a screen and backs out of sheets; anything that adds content goes in a project the entry made.
- A queue entry installs the APK it needs itself: another entry's install can replace the app between yours.

## 12-10: a shared-tool change gets a device test of every subcommand it touches before landing
My phone.ps1 quoting change (52bce8cf1) was proven on `shell` only; `start` passes its am options as one array, so it became one quoted word ("Unknown option: --es") and every queued check that launched with extras failed until aa92215a0. Before landing a change to tools/phone.ps1 (or any shared queue tool), run a device test entry for EVERY subcommand the edited function sits under (start, shell, shell-write, tap, shot ...), including the multi-argument and spaced-argument cases, and read each result.

## 12-10: a change to the shared emulator or CI scripts passes a branch run BEFORE it lands on joy-creator
My heap change to tools/cloud/emulator/run.sh went straight to joy-creator unrun: the framework restart never came back, every emulator.yml script failed at install (INSTALL FAILED) for two landings, and TextLab lost runs 48703047203 and 48703625694. A one-line fix to the first attempt was also unrun, and failed the same way.
- Rule: any change to .github/workflows/*, tools/cloud/** or the scripts they call (run.sh, lib.sh, run-tests.sh, cloud-build.ps1) is first pushed to a branch and run there (workflow_dispatch with the workflow ref on that branch, e.g. the emulator smoke script), and lands on joy-creator only after that run is green.
- Memory-heavy emulator checks use the avatar-emulator profile (pixel_4, own AVD, 576 MB app heap); emulator.yml's AVD gives an app 16 MB and no setting we tried raises it. **Solved 12-23:** it was a race at start-up (some boots gave every app 16 MB, most gave 576). `run.sh` now measures what Android really gives apps, restarts it with 512 MB when it is low, and stops with "BAD EMULATOR" if that fails. Proven on a boot forced to 16 MB (51365146745) and on phone, phone33 and tablet.

## 12-10: a delete on a phone needs a guard in the shared tool, not in each script
Queue entry 306 computed "new files" as a before/after difference of a SHORT "before" list, so every existing file looked new and its cleanup started deleting ~1300 of the owner's real videos (only the runner's 30-minute kill stopped it). The same cleanup line also double-quoted the path, so in other entries it deleted nothing and still said deleted. Rules: (1) every delete goes through `phone.ps1` where `tools/phone-delete-guard.ps1` refuses wildcards, directories, -r, more than 10 paths, and any name without TEST (or an agent take made inside the run window); (2) name test files TEST_*; (3) never derive "files I made" from a before/after listing without a bail-out when more than 3 files differ; (4) after every rm, `ls` the path and print FAIL if it is still there; (5) a check written after the code it checks has not failed first: when a guard matters, run it first against the unguarded tool on harmless targets.

- 2026-12-11 (front door + files lane): a BOARD claim pushed with `git push origin HEAD:joy-creator` carried two unproven TextLab code commits sitting on the branch onto the shared branch (one never compiled; reverted). Rule: before any push to joy-creator, `git log origin/joy-creator..HEAD` must list only commits whose checks passed; push a claim from a docs-only state (commit the claim before the code, or land the claim from a clean branch).

- 2026-12-11 (JB paint engine): I added `append: Boolean = false` AFTER a function-type parameter (`MediaAtlasDraw.rects(..., slotOf, append)`); every caller passing `slotOf` as a trailing lambda stopped compiling, and I read the first cloud failure as the runner's Gradle error. Rule: never put a new parameter after a lambda parameter (add a separate function), grep every caller incl. tests before pushing, and read each suite's own error (`e:` lines in build/cloud/joycreator-tests-*/tests-summary.md) before calling a failure the runner's.

- 2026-12-11 (JoyBrush tools): I added BoardKind.DOCUMENT with create, render, export and JSON round-trip tests, but no test that a SAVED drawing with one REOPENS. JbCanvasView.refusalFor kept an allow-list of board kinds, so the Note 9's working sketch refused to open ("This drawing didn't open"). Rule: any new kind/field in the drawing format gets a save -> reopen test through the public open check (CanvasLoadAdmissionTest `checkContents`), and grep for allow-lists of the enum (`in listOf(BoardKind.` / `setOf(`) before landing.

- 2026-12-11 (Studio STU worker, the same mistake again): a BOARD claim pushed with `git push origin HEAD:joy-creator` carried b9da80bb4 (decoder operating rate, built but its Studio suite still running) onto joy-creator. Rule: before ANY `HEAD:joy-creator` push run `git log --oneline origin/joy-creator..HEAD`; if it lists a code commit that is not green yet, push the doc change from a temp worktree off origin/joy-creator (cherry-pick the doc commit) instead.

## 12-11: jb-android passing does not mean the app builds
`cloud-build.ps1 test <branch> jb-android` ran 821/821 green on claude/rec-uw-failover, yet the APK build failed at processDefaultDebugMainManifest: a debug manifest comment held `--ei`, and XML comments cannot contain `--`. jb-android compiles the unit-test sources, not the app's manifests or resources. Rule: a change to a manifest, resource or Gradle file is proven only by an APK build (`cloud-build.ps1 run`) or an emulator run, never by jb-android alone; keep `--` out of XML comments.

- 2026-12-11 (free1-ui1): resolving a merge conflict, my Python resolver failed its own assert, but the next commands
  were joined with `;`, so `git add && git commit` still ran and committed the conflict markers in tasks/lessons.md
  (caught before any push). Rule: a resolver step and the commit after it are one `&&` chain, and grep for `^<<<<<<<`
  must return 0 before `git add`.
- 2026-12-11 (TEXT-1): a queue entry's cleanup `phone.ps1 adb shell rm "'/sdcard/Joy Creator/TEST_x.md'"` was refused by
  the delete guard (it split the path at the space and read 'Joy'), so the run's own TEST file stayed on two test devices.
  Rule: delete with `phone.ps1 shell-write rm -f $path`, the path passed bare (phone.ps1 quotes it), and test the exact
  argument list against `Get-DeleteRefusal` (tools/phone-delete-guard.ps1) before queueing.
- 2026-12-11 (STU-7c): my landing push dropped another lane's commit (360a11496, restored as c21f21c56). I rebased
  onto `origin/joy-creator`, resolved a conflict, then read the ref again for `--force-with-lease`; another session's
  fetch had moved it, so the lease matched and the push forced over the new commit. Rule (orchestrator, 12-11): on
  joy-creator use only `git pull --rebase origin joy-creator && git push origin HEAD:joy-creator`; no `--force` and
  no `--force-with-lease`, ever. A refused push means rebase again, never force.
- 2026-12-13 (timeline integrity): every add-clip path except one inserted after the HIGHLIGHTED clip and none of them
  opened the ripple bracket, while undo always does. So an insert left layers at their old times, and undoing it then
  shifted them back by an amount they had never moved: layers drifted off their footage with every add/undo pair.
  Rule: any edit that changes where master clips start (insert, duplicate, move buttons, reorder, trim, speed) goes
  through `beginStructuralEdit()` / `endStructuralEdit()`, and in-session undo/redo also restores the recorded layer
  times (`RiderPositions`, `UndoManager.applyPendingPositionRestore()` after the bracket closes).
- 2026-12-17 (landing): a docs-only landing (a BOARD claim) from a worktree branch that also carried unproven test
  commits pushed them all to joy-creator with `git push origin HEAD:joy-creator`, before their emulator runs ended.
  Rule: before `HEAD:joy-creator`, run `git log origin/joy-creator..HEAD` and land only when every listed commit is
  proven; a quick doc landing goes from a clean branch cut from origin/joy-creator (or cherry-picked onto one).
- 2026-12-18 (player quick edits, PTK-p): FFmpegKit's `saf:` link (`FFmpegKitConfig.getSafParameterForRead`, the way
  FFmpeg reads any file in the user's Joy Creator folder) opens ONE file descriptor that the first session closes. The
  runner opened it once, probed the file with it, then gave the same link to every encode: every edit failed on the
  Note 9 with "Bad file descriptor" / "detected only with low score", and Clean my voice hung. The emulator never
  showed it because its test file was a plain path. Rule: call `getSafParameterForRead` again for EVERY FFmpeg or
  FFprobe run (QuickEditRunner keeps a stand-in name in its plans and swaps in a fresh link per try), and prove file
  tools on a phone with a file reached through the folder, not only a pushed path.
- 2026-12-18 (Note 9 encoder): `h264_mediacodec` is refused at configure ("MediaCodec configure failed") unless it is
  fed `-pix_fmt nv12` with a key-frame interval (`-g <fps>`); `yuv420p` is refused outright. Without them every copy
  silently fell back to MPEG-4. Studio's reverse cache had found the same for HEVC.
- 2026-12-22 (edge hunt): three ways a check lied. (1) A test that only fails "under load" was a real fault: a take's voice
  jumped back whenever a frame stalled, because the room asked the player before the clock followed it. The pure test had the
  order right, so it passed. Rule: a test that fails twice is a finding until the log says otherwise, and a pure rule's test
  also checks the order the app calls it in. (2) A `FAIL` on the old code is not proof either: the emulator was dying. Look at
  the picture before writing "fails first". (3) `git pull --rebase ...; git push` pushed from a stopped rebase again (only
  proven commits went, by luck). Every step is joined with &&, the push too.
- 2026-12-22 (AUD-late, sound in step): (1) Touching cuts passed while pieces from all over the film were still a second off: test
  the messy project (gaps, mixed sample rates, three kinds of film, a long film in parts), not only the tidy one. (2) A new
  harness suite is not in the full suite until its line in `run-studio-all.sh` is there: grep for it. (3) Media3 announces the
  end of a sound while the last output may be unread, and `replaceOutputBuffer` hands out that same memory: write a tail with
  `TailAudioProcessor.endBuffer`. (4) An empty export or a silent recording is a broken test, not a result: Git Bash rewrites
  `/sdcard/...` in arguments (`MSYS_NO_PATHCONV=1`).
- 2026-12-23 (AUD-live, preview in step): (1) A recording of the phone's own mixer is an instrument with an error of its own:
  two test sounds showed it 40 ms out whenever the recorder had been asleep. Measure the instrument before chasing a number.
  (2) A better way that is not better everywhere can still land: let the app choose by what was measured, keep the old way one
  tap off, and fall back by itself. (3) A phone-queue entry over 30 minutes is cut off: split long rounds. (4) The cloud
  emulator cannot run our FFmpeg or the voice cleaner (ARM code on a PC chip): plant their output there, run them on a phone.
- 2026-12-23 (sound cards): Android's playback capture (`HearProofActivity`) takes a player's sound BEFORE its output volume: a
  muted film stands in the recording at full level though nobody hears it. Look for `AudioTrack: setVolume(0` in the log before
  calling it a bug, and take the film out of the recording before comparing the rest.
- 2026-12-23 (AUD-late's aftermath): a new use of FFmpeg in a path everybody runs (every export's first seconds) broke that path
  on the cloud emulator for a day: our FFmpeg is ARM code, and there it kills the process instead of throwing. Before landing one,
  run an export on the emulator, and give x86 an answer that needs no FFmpeg.
- 2026-12-23 (W1-P014 F3): a name kept by a paragraph's NUMBER moved to other words as soon as a paragraph was parted before it.
  Whatever is kept by a number must be carried over by the one place that changes the numbers (`PeopleNames`).
- 2026-12-24 (AUD-rec, our recorders' sound against their picture): (1) Android goes on counting the samples it threw away when a
  microphone is stopped, so its position is right only until the first pause. (2) A hole in a sound track is not a wait: players
  run over it, and all that follows is early. Fill it with silence. Right time stamps are therefore no proof; play the file and
  measure what comes out. (3) A piece of a film with sound and no picture is the end of the film to Android 11's own reader: draw
  a still screen again each second. (4) A test that wants "within 20 ms" of the clock fails on a busy PC: take the time just
  before and just after, and ask that the answer lies between.
  (5) `cloud-build.ps1 avatar-emu` with a long list of tests (about ten full names) fails within a minute and says nothing: most
  likely GitHub refuses a run's name over 400 characters. Split the list, each half at a commit of its own.
- **2026-12-24 (jb-lines), two things I took for granted.** (1) I took the Note 9 for a swipe lock and had a test turn its screen off: it has a
  fingerprint lock, so the phone stayed shut and the queue behind it ran against a locked phone. Read a phone's state before a script relies on it.
  (2) I put "has anyone else changed this code?" and the landing in one command, so it landed whatever the answer was. A check that should stop
  something must be able to stop it.
- **2026-12-24 (stu-hunt, awkward sound):** (1) `-ac 1` is not harmless: sides that run against each other cancel to silence, with no error
  anywhere. Check what a mixdown leaves, not just that it ran. (2) A filter chain that is fine at normal loudness can blow up on sound over full
  scale (FFmpeg's `deesser`). Try every chain with far too loud sound. (3) A test helper named `wait(long)` does not compile: Object has it.
- **2026-12-24 (stu-hunt, progress bars):** fixed shares for the steps of a long job are a guess that no phone matches: keep what each
  step really cost (work per second of sound), learn from every run, and take both the estimate and the bar from it.
- **2026-12-24 (stu-hunt, drawers):** `getMinimumWidth()` is not what `TextView.setMinWidth` sets (it was 0): measure the view.
- **2026-12-24 (stu-hunt, voice-over):** (1) a mute done once is undone by whoever sets the next volume: put it in one gate that every volume goes through. (2) What is being recorded needs a note on the disk from its first second, or a kill loses it without a word. (3) A lock held while waiting for a thread that needs the same lock is a second's hang on every press. (4) The cloud emulator's microphone beeps, and it can take four seconds to start a film from the middle. (5) After `pm revoke`, `pm grant` alone does not give an app the microphone back in the same walk: do refusals last. (6) A background job that asks git for the branch's tip after a pause may get another commit: write the SHA down first.
- **2026-12-25 (stu, late sounds):** `OpeningTime` guessed how long a slow step takes and started it earlier; on the phone it changed nothing. The log of each reader's age and packets showed the real cause in one look (every reader counted the file from its start). Write down which one was late and why before building a cure, and take the work away rather than start it earlier.
- 12-29: `cloud-build.ps1 motion-emu <branch> <case>` with a case only the branch's workflow knows runs the whole general set instead, without a word (two runs lost). Set `CLOUD_BUILD_WORKFLOW_REF=<branch>` first, and read `Tests run`/class names in instrument.txt: exit 0 came back although the emulator had died.
- **2026-12-30 (stu, preview against film):** (1) A check that shows nothing on both sides passes: my sprite had no frame, and the drawn parity matrix made both of its pictures itself. Make a check say how much the thing it tests changed the picture. (2) Read what a phone run says about HOW it compared before believing its PASS: on the Note 9 films go to the Joy Creator folder, so the check fell back to single frames and left its films there. (3) A sheet whose preview row looks bigger may be the sheet: a screenshot carries the phone's density and a Canvas scales by it. (4) MediaPipe ships for ARM only: the cloud emulator can never run the body or face model. (5) One clean or one red emulator run proves nothing about timing: I bisected a trail fault to one commit on single runs, and three runs of the commit before it then gave clean, 2 % and red. Repeat the control as often as the suspect before naming a cause. (6) A rule that depends on play or pause must be applied on the play and pause edges; mine was only read when the chain started.
