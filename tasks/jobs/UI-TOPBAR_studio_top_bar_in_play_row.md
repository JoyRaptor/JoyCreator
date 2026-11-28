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
- [ ] Side drawers start at the screen top now that the bar has no height: check with a drawer open on the tablet.

## Files and traps
`app/.../ui/faditor/tools/TopBarRule.java`, `TopBarPlacement.java`, `FaditorEditorActivity.java`, `res/values/strings_studio_topbar.xml`, `tools/jvm-harness/TopBarRuleTest.java`, `tools/cloud/emulator/scripts/topbar_orient.sh`. The bar's views are looked up by id elsewhere (Joybot pulse, tooltips): they keep their ids, so those still work.
