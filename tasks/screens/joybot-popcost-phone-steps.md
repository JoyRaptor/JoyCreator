# Joybot's pop-up: what it costs on a real phone (steps to measure)

Why: under JoyBrush's Text pop-up Joybot asks for a new picture at every screen refresh. On the cloud emulator (Android 11, no
graphics chip) Android then drew the pop-up's whole window again each time, the card under him included, and a look's picture took
20 to 24 seconds. With the card kept as one ready picture it took 12.6. No phone has been measured yet. These steps do that.

## Before you start

- **Nothing here uninstalls the app, clears its data or runs `connectedAndroidTest` on a person's phone.** Do not do any of the three.
- Two phones: one with Android 11 or older, one with Android 12 or newer. Follow the project's phone rules
  ([AGENT_START](../AGENT_START.md), "The phones"): claim the phone, name it in every command, and send anything that changes it
  through `tools/phone.ps1`. Below, `adb` means adb with that phone named. Never write a phone's serial in a tracked file.
- The same on both phones and for every round: the same build (write down its commit), the same brightness, the same charge state
  (both on the charger or both off it), battery saver off. The phone is cool: wait until its temperature has stopped falling, and
  write it down before each round. A round in which the phone got hot and slowed itself down does not count.
- A drawing made for this ("TEST ..."), never one of the person's own.
- `dumpsys gfxinfo ... reset` only sets the frame counters back to nought. It removes nothing of the person's.
- **Two tests do most of this by themselves, JoybotCostTest and JoybotCostWaysTest** (branch `surface/joybot-cost`, in
  `app/src/androidTest/java/cc/joycreator/avatar/emu/`, with JoybotCosts beside them). They have only run on the emulator, and they
  make a new drawing in the app. Read them through before using them on a person's phone.

## The steps

1. Open JoyBrush, press Text, then "TitleScreen look". Wait 60 seconds and touch nothing.
2. Frames. Set the counters back, wait 30 seconds without touching the phone, then read them:

   ```
   adb shell dumpsys gfxinfo com.fadcam.beta reset
   (wait 30 seconds)
   adb shell dumpsys gfxinfo com.fadcam.beta
   ```

   Write down: total frames rendered, janky frames, the 50th and 90th percentile, the 50th and 90th gpu percentile.
   (Total frames divided by 30 is the draws per second.)
3. Processor. During another 30 seconds, still touching nothing:

   ```
   adb shell top -H -b -d 5 -n 6
   ```

   Write down the share used by RenderThread, by the app (com.fadcam.beta) and by surfaceflinger. Leave out the first of the six
   lists. If surfaceflinger's threads do not show under that name, run the same command once more without `-H` for its total.
4. How much is drawn again. Three times, a few seconds apart:

   ```
   adb shell dumpsys SurfaceFlinger
   ```

   Find the pop-up's layer: the second window named JoyBrushActivity. Read its `SurfaceDamageRegion`: is it the whole window, or a
   small part round Joybot? Write down the numbers all three times. Some Android versions do not print it; then write "not told".
5. Can this phone redraw a part only? In the same answer, in the list of EGL extensions, look for `EGL_KHR_partial_update` and
   `EGL_EXT_buffer_age`. Write yes or no for each. If the answer has no such list, write "not told", not "no".
6. How long a look takes. Pick a look, press Place, and time it from the press to the words appearing on the drawing. Five times,
   always the same look and the same words. Write down all five. (The app may keep a picture it has made: if the first is much
   slower than the rest, say so and do not average it away.)
7. Compare. Do steps 2 to 6 again in two pairs, each in the order A, B, A, B, so that a phone warming up does not decide it:
   - A = as it is, B = Joybot hidden. This shows what he costs in all.
   - A = as it is, B = the card kept as one ready picture. This shows what the mend saves.

   The app has no switch for either. "Joybot hidden" is for measuring only: Joybot always moves when he is seen, and that stays.
   Both can be set from the two tests above, or by a build made for measuring; a second build must be installed over the first with
   `tools/phone.ps1 install`, never after an uninstall. When two builds are used, all else in them is the same.

## What to write down

One line per round.

| Phone (Android version only) | Build | Round | Temperature | Frames in 30 s | Janky | Frame 50th / 90th | GPU 50th / 90th | RenderThread | App | surfaceflinger | Changed part | Place to words, five times |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| | | A1 | | | | | | | | | | |
| | | B1 | | | | | | | | | | |
| | | A2 | | | | | | | | | | |
| | | B2 | | | | | | | | | | |

Beside the table, once per phone: the screen's refresh rate, `EGL_KHR_partial_update` yes or no, `EGL_EXT_buffer_age` yes or no.

## Reading it

- The whole window is the changed part, and B saves processor or GPU time: the emulator's finding holds on phones.
- A small part only: the phone already spares the card, and the mend matters less there.
- If A1 and A2 differ as much as A and B do, the round says nothing. Let the phone cool and do it again.
