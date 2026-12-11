# UI-TOPBAR: Studio's top bar moves into the play row (direction 4)

**Milestone:** M1  ·  **State:** 🟡 built, emulator-checked (4 profiles); Note 9 look owed  ·  **Owner:** website lane  ·  **Checked:** 2026-11-28 against `claude/website-f86389`

## Why it matters (for the user)
On a tablet and on a phone held sideways the top bar was a full-width strip with a title, taking height the picture and timeline could use. Only an upright phone needs it. Now Back, the pin, the title, Export and Joybot sit at the two ends of the play row there, and the picture and timeline get the height back. An upright phone is exactly as it was.

## Done when
- [x] Owner's picks A4 B1 C4 D1 E1 (direction 4): Back, pin and title at the START of the play row; Export and Joybot at its END; the title always shown and cut with "..." when long. Page: `tasks/design/STU-landscape-topbar-options.html`, artifact https://claude.ai/artifact/DPX1wAJhGk25AL86Bbh1pE.
- [x] The rule is tested: `tools/jvm-harness/run-topbar.sh` (7 checks; fails first when the rule is broken).
- [x] Emulator shots on phone-portrait, phone-landscape, tablet-portrait, tablet-landscape (`tasks/screens/uitopbar-20261128/`).
- [x] A turn of the screen moves the controls live, nothing lost (found a real fault doing this: after sideways then upright on a phone the five controls vanished, fixed by holding the views).
- [x] Hover labels: pin "Open the asset browser", Joybot "Ask Joybot for help" (`strings_studio_topbar.xml`).
- [ ] One real look on the Note 9 sideways (narrowest case): the title is cut to 110 dp there; confirm nothing overflows.
- [ ] STATE row: done (see STATE `studio.top-bar-play-row`).

## Where it stands
`TopBarRule` (pure: phone = smallest width under 600 dp, upright means keep) and `TopBarPlacement` (moves the same views, same ids and handlers, into two holders in the play row; the top bar stays as an empty spacer so the status-bar inset is still absorbed). Wired in `FaditorEditorActivity` (apply on create, `onConfigurationChanged` re-applies and re-places an open side drawer). No switch.

## What is left
- [ ] The Note 9 look in landscape (phone lane; `tools/phone.ps1`, with its lock).
- [x] Side drawers start at the screen top now that the bar has no height: checked 12-11 with a drawer open on the tablet (below).

## Files and traps
`app/.../ui/faditor/tools/TopBarRule.java`, `TopBarPlacement.java`, `FaditorEditorActivity.java`, `res/values/strings_studio_topbar.xml`, `tools/jvm-harness/TopBarRuleTest.java`, `tools/cloud/emulator/scripts/topbar_orient.sh`. The bar's views are looked up by id elsewhere (Joybot pulse, tooltips): they keep their ids, so those still work.

## 11-28 second pass: the title gap, a real project, a long name (runs 46199564897 and 46200940660)
- **Fixed:** the title ran into the time ("Untitled audio00:00"). The time now has a 10 dp gap from the title and the title a 4 dp margin each side; the title still ends at its width limit.
- **Shots retaken on a real project** (the demo project: clips, a visualiser layer, audio; every sheet closed), in `tasks/screens/uitopbar-20261128/`: `phone_portrait.jpg` (bar unchanged), `phone_landscape.jpg`, `tablet_portrait.jpg`, `tablet_landscape.jpg`: in all but the upright phone the timeline and picture have the bar's height back and Back, pin and title lead the play row, Export and Joybot end it.
- **Long name** ("My_very_long_project_name_test"): `phone_landscape_long_name.jpg`, `tablet_portrait_long_name.jpg`: the title is cut short and there is a gap before 00:00, so it no longer overruns the time. **Honest note:** the cut leaves "My_very_" with no visible "..." at this size; whether the three dots show was not confirmed, and the cut looks shorter than needed on the wide emulator phone (the width limit is read from the screen's dp width): a follow-up for a fresh session. Still owed: the Note 9 sideways look.

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator, phone held sideways: Back, pin and title at the start of the play row, Export and Joybot at its end, nothing overlapping (run 48100627388, [shot](../screens/phone-sweep-20261208/studio_sideways.jpg)).
- Seen, not new (same as the 11-28 picture): sideways, the video is a small strip until the handle is dragged. Note 9 still owed.

## 12-11 side drawers with the bar in the play row (room-sweep, cloud emulator, Android 13)
- Script `tools/cloud/emulator/scripts/topbar_drawer.sh`: a blank audio project, a text title from the Text tool, its drawer
  reopened by a double-tap; the drawer (`ObjectDrawer`) and the five controls measured from the app's view tree
  (`tools/cloud/emulator/viewtree.py`, from `dumpsys activity top`: uiautomator never returns while the text drawer is up).
- ✅ tablet33 sideways (2560x1800): drawer 1840..2560 x 0..1136, a side panel; the play row with the five controls at y 1202..1290, all outside it. Upright (1800x2560): drawer 1080..1800 x 0..1896; controls at y 1962..2050, outside. Run 48790246338.
- ✅ phone33 sideways (2220x1080): drawer 1511..2220 x 0..426; controls at y 490..577, outside. Upright the drawer drops across the top (not a side panel), as designed. Run 48791579812.
- The drawer starting at y 0 is right: Studio runs full screen (no status bar in the shots).
- Fail-first of the check (no app bug found, so no app fix): the same measurement on the run's view tree with the drawer's bottom moved down 170 px reports Export and Joybot under the drawer.
- Shots: `tasks/screens/uitopbar-20261211/` (tablet sideways, tablet upright, phone sideways). Left: the Note 9 sideways look.

