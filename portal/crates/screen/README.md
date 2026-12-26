# joyportal-screen

The live screen, served by the engine (src/source.rs, src/win/serve.rs; the curtain is src/win/curtain.rs, never shown in any test run; its way out is Ctrl+Alt+Shift+Q). Measured 2026-12-26 on one laptop (Intel Iris Xe, 2880x1800 at 60 Hz).

    cargo test -p joyportal-screen --release
    cargo test -p joyportal-screen --release -- --ignored        # needs a hardware encoder
    cargo run -p joyportal-screen --release --example ruler -- latency 1080p [added_ms]
    cargo run -p joyportal-screen --release --example ruler -- load native 20
    cargo run -p joyportal-screen --release --example hide_probe

## Things to know before wiring it in

- Capture is desktop duplication: a picture only on change, the pointer apart from it, no yellow border.
- Intel's encoder in constant bitrate pads a still picture to the full rate and ignores a new bitrate. It is set to
  peak constrained VBR instead. A new bitrate costs a key frame, so small changes are not passed on.
- The stream says "limited range" but not BT.709: the Android decoder must be told
  (`KEY_COLOR_STANDARD` BT.709, `KEY_COLOR_RANGE` limited).
- Turned (portrait) screens are refused. HDR screens are untried.

## Hiding the screen without a driver

**Finding: it can be done, as a privacy curtain, not as a guarantee.** A black, topmost, click-through window marked
`WDA_EXCLUDEFROMCAPTURE` (Windows 10 2004 and later): the screen is meant to show black while capture sees what is
under it. The probe shows capture sees through it and still notices changes under it. It used a small window: that a
person sees black was not checked (software that looks is, by design, shown what is under), and neither was that
injected clicks pass through (another dim overlay was on the laptop's screen).

Risks:

- Some things can appear above it: the Ctrl+Alt+Del and UAC screens (which capture cannot see either), and possibly
  Start, notifications, other topmost windows, volume pop-ups. Each needs a look with eyes.
- If Portal crashes or hangs-and-is-killed, the cover goes with it and the screen is visible. Safe against being
  locked out, not safe for privacy. Lock the PC when the session ends for that reason too.
- One cover per screen, redone when screens are added or change size.
- The way out for someone sitting there must be built: a key combination from the real keyboard that ends the session,
  with the words for it written on the cover. Injected keys must not count.
- The backlight stays on and the real pointer still moves on top.
- Any other capture program sees through it too.
- Do not use it for protected video or games in exclusive full screen without trying them.

`lock()` is LockWorkStation. It was not called. After it, capture gets nothing and the far side cannot unlock.
