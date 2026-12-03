Picked: Cut FadCam leftovers from About: author email, "featured by" claims, upstream website (About / FadCam leftovers, audit Table 4 row 24, ranked #12 slice)

Queue position 42, slot 2. The first open ranked items were all built or taken by other branches. I checked the Joybot "tricks" row (7) and found it already built (`do_trick`, `TrickWords`, tests), so that audit row is stale. I took the About screen instead, which no other branch touched.

## What was wrong
- About's Contact link emailed the old FadCam author's address, not the owner.
- The About text claimed Joy Creator was "featured by HowToMen, Xtream Droid, GrapheneOS and 55+ spots". That is FadCam's claim, not true for this app.
- The licence line showed FadCam's website, in English and in 12 translations.

## What changed
- `app/src/main/java/com/fadcam/ui/AboutContent.java` (new, plain Java): `CONTACT_EMAIL` is blank until the owner chooses an address. When it is filled, Contact appears with no other change.
- `AboutFragment.java`: mail link uses `AboutContent`; the Contact heading and row are hidden while there is no address. `fragment_about.xml`: heading got an id.
- `values/strings.xml` and 12 `values-*/strings.xml`: removed the "featured" sentence and the FadCam website from the licence line. "Licensed under GPL-3.0" and the "Based on FadCam by FadSec Lab" credit stay (the licence needs them).
- `tools/jvm-harness/AboutLeftoversTest.java` and `run-aboutleftovers.sh`; STATE row and audit row updated.

## Tests
- Failed first: `20-about-fail-first.txt` (5 of 7 checks failed on the old code).
- Passes now: `20-about-pass.txt` (7 of 7).
- `run-launchdoors.sh` still passes. `:app:compileDefaultDebugJavaWithJavac` compiles. All string XML files parse.

## Needs the real phone (Note 9)
Open Settings > About: no Contact section, no "featured" paragraph, licence line reads only "Licensed under GPL-3.0". Layout spacing near the hidden Contact block.

## Not done
- Owner to give a contact address (fill `AboutContent.CONTACT_EMAIL`), pick the "View source" link and the FadSec Lab footer credit (decisions, not built).
- Other FadCam leftovers in audit row 24 (`Constants` icon key `fadseclab`, the FadSec Lab launcher icon, the About footer logo) are untouched; they are also tied to the app-icon chooser.
- Other-language native review of the edited strings is not needed (text only removed).
