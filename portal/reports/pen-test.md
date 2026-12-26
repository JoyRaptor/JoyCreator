# The pen test (Part 2, item 1)

25 December 2026, a Windows 10 PC with one large screen at 200 %.

## In short

**Built, but the main question is not answered yet.** The computer was locked. Behind the lock screen no window can be
in front, and the rule is to draw only in our own window while it is in front. The guard refused, and **not one
pen movement was given to Windows**. So there are no numbers yet: no pressure steps, no delay. Nothing was done to get
round the lock.

**Next step, once the owner has unlocked the computer:** double-click `try-pen\Check the pen.cmd` and keep hands off for
about a minute. It makes all the measurements below and saves them in `target\release\pen-proof-result.txt`, with a
picture of what arrived beside it. Do this before the owner tries Krita: if it fails, Krita is not to blame.

## What this test does not show

It tests whether a companion program can pass pressure, tilt, the side button and the eraser into an art program **on
this computer**. It does not test the S Pen from the phone, nor the delay between two devices.

## What is proven

| What | How |
|---|---|
| The sender lifts the pen when points are missing, the stream ends, nothing comes for 3 seconds, Windows refuses, the wanted window is not there, it is stopped in the middle, or the program falls over (a Rust panic) | 13 tests against a stand-in for Windows. Three lines were broken on purpose: 7, 1 and 1 tests failed. Then put back, and all 13 passed |
| Every pixel (six screen sizes), all 1,024 pressure steps and every degree of tilt survive the contract's bytes and back | Same tests |
| A stroke is lifted where it was, never dragged to the next place; a message that comes twice is drawn once | Same tests |
| Windows hands out an injected pen without administrator rights or a driver | Asked for one while locked: given. It was not used |
| The guard works: no movement when our window is not in front | Seen for real, on the locked screen |
| The pad opens from its double-click, shows its buttons, and closes cleanly | Opened and closed while locked. **No button was pressed and no pen has touched it** |

## What "Check the pen" will measure (written, never yet run to the end)

All 1,024 pressure steps; tilt -90 to 90 both ways; hover; side button; eraser; a stroke of 1,000 points a second and
one that comes 64 points at a time, compared point by point; all four edges; programs that know nothing about screen
scaling; the delay from injection to arrival (median, 95th percentile, worst); the finer position that Krita uses; two
injected pens at once; and the lift when a program is killed or hangs with the pen down. Because it has never met a real
answer from Windows, it may itself need a repair after the first run.

## Results by art program

| Program and version | Thickness | Tilt | Side button | Eraser | Live or after | Remarks |
|---|---|---|---|---|---|---|
| Krita 4.1.7 | not tried | | | | | |
| Photoshop 2019, version ____ | not tried | | | | | |
| Photoshop 2020, version ____ | not tried | | | | | |

The pad writes the program's name and version by itself, with the pressure and lean it saw, in `try-pen\last-try.txt`.

## What others have documented

- **Windows** has had pen injection for ordinary programs since version 1809
  ([Microsoft](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-injectsyntheticpointerinput)).
  Pressure has 1,024 steps, tilt and turn whole degrees
  ([Microsoft](https://learn.microsoft.com/en-us/windows/win32/api/winuser/ns-winuser-pointer_pen_info)). The contract is
  finer, so the finest part is lost at this last step.
- The order of touching, lifting and leaving follows Microsoft's
  [table for injected touch](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-injecttouchinput);
  for the pen no such table was found.
- **Others do it this way:** [Sunshine 0.23.1](https://github.com/LizardByte/Sunshine/blob/v0.23.1/src/platform/windows/input.cpp)
  and [Weylus](https://github.com/H-M-H/Weylus/blob/master/src/input/autopilot_device_win.rs) inject a pen with the same
  Windows call. Sunshine's authors found that Windows drops a still pen after about a second, so it is repeated every 50
  ms; ours does the same. **No report was found of anyone drawing with an injected pen in Krita or Photoshop on
  Windows**, for or against. Weylus lists pressure and tilt only among its Linux features.
- **Krita 4.1.7**, from [its own code](https://github.com/KDE/krita/blob/v4.1.7/libs/ui/input/wintab/kis_tablet_support_win8.cpp)
  (read through a summary, not line by line): with Windows Ink it takes pressure, turn, and tilt up to 60 degrees; the
  eraser counts by "pen is upside down", which we send. It works out the place from a finer position and the pen
  device's size, which an injected pen may or may not have: **this is the likeliest thing to go wrong.** It follows one
  pen at a time. It does not look at the side button itself, only at whether Windows calls it a second button.
- **The setting in Krita:** Settings > Configure Krita > Tablet Settings, "Tablet Input API": WinTab or "Windows 8+
  Pointer Input" ([manual](https://docs.krita.org/en/reference_manual/preferences/tablet_settings.html)). The manual says a
  [restart of the computer may be needed](https://docs.krita.org/en/contributors_manual/user_support.html). These pages
  describe newer versions; words in 4.1.7 may differ a little. An injected pen comes only through Windows Ink, so with
  WinTab chosen no pressure is expected.
- **Changed since 4.1.7:** Krita 4.2 (2019) joined its own tablet code, WinTab and Windows Ink both, with that of the Qt
  toolkit ([release notes](https://krita.org/en/release-notes/krita-4-2-release-notes/)).
  [Qt's version](https://github.com/qt/qtbase/blob/5.12/src/plugins/platforms/windows/qwindowspointerhandler.cpp) does look at
  the side button (as a right click) and ignores a pen whose device size is unknown. Krita used its own altered copy of
  Qt, which was not checked. So a result in 4.1.7, good or bad, says little about a newer Krita: test again after an
  update, the side button above all.
- **Photoshop** uses Windows Ink unless told otherwise
  ([Wacom](https://support.wacom.com/hc/en-us/articles/28688249979415), seen only in search results). Nothing was found about
  2019 or 2020 with injected pens. If someone once made a PSUserConfig file with "UseSystemStylus 0", it uses WinTab and
  will not see our pressure.

## Only expected, not known

- **Two pens at once.** Nothing was found on whether Windows lets the real pen draw on the pad while an injected one
  draws elsewhere. The check tries two injected pens, the nearest thing without a hand; only the owner's real pen settles it.
  The pad starts live. If Windows cuts off the real pen or refuses the injected one, it switches by itself to "after I
  draw", says so, and later plays each stroke with the timing it had. The Mode button does the same by hand.
- **Must the art program be in front?** Our guard demands it. The pad is built not to take the front place, and asks
  Windows to bring the art program forward when the pen comes near.
- **Does the pad see its own strokes?** It should not: movements are given only where the art program itself is
  uppermost, never over the pad.
- **If the program is killed**, Windows should drop the pen. The check measures it. Our own code cannot run then.
- Injected places are whole pixels. On this screen that should not show.

## The contract: remarks for the checker, nothing changed

1. It does not say how 0 to 4,294,967,295 becomes a pixel. Two programs could differ by a pixel. Used here: the range is
   shared out evenly over the pixels, and a pixel is written as its middle.
2. It does not say whether a stream may go on after the 3 silent seconds. Here it may not, so two strokes never join.
3. Windows knows one side button. The contract's second one arrives as the first.

## For the next builder

The newest `windows-sys` does not link on this computer without Microsoft's tools: the helper that makes link files needs
an assembler that is not there. Version 0.60.2 brings ready-made link files and works. See `LICENCES.md`.

Code: `crates\pen-test`. The owner's part: `try-pen\Try the pen.cmd` and `try-pen\HOW TO TRY.txt`. No other program was
touched, no setting changed, nothing left running.
