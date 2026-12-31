# joyportal-pen

The pen on Windows. Wired into the engine (Host::pen); the apps still have to give it and send it.

## For the engine's Host

```rust
let pen = PenHost::new()?;                    // one per other device; errors read as plain words
pen.begin(m.stream, m.screen)?;               // at each Pen message (cheap when nothing changed)
pen.points(m.stream, m.first, points)?;       // each drawn once, in order, however late
pen.end(stream)?;                             // PenGone
pen.release_all()?;                           // LetGo, lost right, lost connection
pen.alive();                                  // every message from that device, Ping too
```

- Screen numbers are the order of `win::screens()` (main first, then left to right). Report that list in `Screens`.
- A gap, time running backwards, 3 s of silence, a refusal or `release_all` lifts the pen; the rest of that stream is
  refused with the reason. A new stream draws again. The engine still has to send `HaveLetGo`.
- Without `alive()` a perfectly still pen is lifted after 3 s.
- `begin` asks Windows for the screens each time. Call it from one place; it is not free.
- Sending side: `win::read(message, wparam)` in our own window's procedure, then `Reader::take` / `leave`, with a
  `View` saying where the far screen is shown. The window should be made on a thread after
  `win::real_pixels_on_this_thread()`.

Windows' limits, from Microsoft: one pen movement per call
([InjectSyntheticPointerInput](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-injectsyntheticpointerinput)),
no two within 0.1 ms
([POINTER_INFO](https://learn.microsoft.com/en-us/windows/win32/api/winuser/ns-winuser-pointer_info); we try again),
places counted from the top left of the whole desktop (same first page; we subtract it, so screens left of or above the
main one should land right). Pressure has 1,024 steps, lean and turn whole degrees. Windows has one side button; the
second one is not passed on here (what it does is decided before sending, see `portal/PEN.md`). A lean that shivers on the
border of two degrees stays on one of them. Windows 10 1809 or newer, no driver, no administrator.

## Measured: `cargo run -p joyportal-pen --example pen_probe`

26 December 2026, the build laptop, one screen 2880 x 1800, injected pen into our own window only.

| Stroke | Arrived | Delay, injection to window, ms (min / median / 90% / 99% / max) |
|---|---|---|
| 200 points, 200 a second | 200 of 200 touching | 0.43 / 1.51 / 6.06 / 49.77 / 82.77 |
| eraser, 20 points | 20 of 20 | 0.59 / 1.07 / 4.12 / 22.43 / 22.43 |
| 256 late points at once | 256 of 256 | 0.47 / 0.88 / 1.52 / 3.28 / 6.69 |

- Pressure 1 to 1,024, lean -60 to 60 degrees, turn, side button and eraser arrived with no difference. Place within
  0.53 px.
- Read back into contract points: all of them, one stream per stroke.
- Points stopped with the pen down: lifted after 3,012 ms, the window saw the lift, a late point was refused.
- Giving Windows the 256 late points took 442 ms (1.7 ms each). That includes the probe's safety check before every
  point; the product has no such check, and its own speed was **not measured**.
- The delay is inside one computer. It says nothing about network delay or how soon an art program shows a line.

The probe draws only while its window is on top and uncovered at that very point. Two earlier runs stopped on their
first version of that rule (it also wanted the keyboard, which another program held); what they drew was in our window.

## Untried

A real pen (the reading side saw only the injected one), Krita, ZBrush, Photoshop, any other program, two or more
screens, screens left of or above the main one, mixed scaling, two pens at once, a locked computer, programs running
as administrator, a killed process with the pen down, and anything over a network. Negative places and order rules are
tested against a stand-in for Windows only.

## Programs that use Wintab instead of Windows Ink

Microsoft documents this injection as Windows *pointer* input, which is what Windows Ink programs read. It documents
nothing about feeding Wintab, which is a separate interface that tablet makers' drivers supply. So a program set to
Wintab should see **no pressure** from Portal's pen (at most a moving mouse). This is reasoning, **untried**.

| Program | Set | Tried? |
|---|---|---|
| Krita | Settings > Configure Krita > Tablet Settings > Tablet Input API: **Windows 8+ Pointer Input**, then restart Krita ([manual](https://docs.krita.org/en/reference_manual/preferences/tablet_settings.html)) | no |
| ZBrush 2021.1 or newer | Preferences > Tablet > Tablet Driver API: **Stylus** (if that fails, WM_Event). WinTab, the default, does not handle Windows Ink ([Maxon](https://support.maxon.net/hc/en-us/articles/7945535713820-Pen-Pressure-Sensitivity-Not-Working), read through a search summary) | no |

The same setting applies to the computer's own pen or tablet. If that loses pressure afterwards, turn "Windows Ink" on
in the tablet maker's driver, or put the program's setting back.

## Checking in Krita

Nothing feeds this crate from another device yet. Until it is wired in, `portal/try-pen` (older test code, the same
Windows call) shows whether Krita takes an injected pen: see `HOW TO TRY.txt` there. It has to be built first. That
test is only right for screens to the right of or below the main one.
