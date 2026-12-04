Picked: Puppet drawer covers the picture on a tablet in landscape (SpriteLab / puppets, audit SpriteLab table row 3, ANI-1 11-14 finding; queue position 33, slot 3). Ranked items 1-15 all already had a result note or branch.

## What was wrong
On a tablet in landscape the Puppet tab grows once a pin exists (name row, pin chips, tools, scope row, then the Selected panel). It sat over the top of the picture, so a tap meant for the upper body or hands hit the drawer and the owner had to collapse it first.

## What changed
- `app/src/main/java/com/fadcam/ui/faditor/tools/PuppetDrawerPeek.java` (new): a small rule for how many top-level rows the tab shows when it opens. Portrait: no limit (unchanged). Landscape: the rows you need to place pins (tools and scope, plus the name row once a pin exists, plus the chips row with two or more pins). The rest scrolls and the grip shows MORE; MORE and dragging the grip still go taller, as for other tabs.
- `FaditorEditorActivity.java`: the Puppet tab uses `.peek(PuppetDrawerPeek.rows(landscape, pinCount))`, the existing "opens short" mechanism the Text tab already uses. No off switch.
- `tools/jvm-harness/PuppetDrawerPeekTest.java`, `run-puppetdrawerpeek.sh` (new).
- Audit row marked built; STATE row added.

## Tests
- Failed first: `tasks/cloud-jobs/results/20-puppetdrawer-fail-first.txt` (the rule did not exist, so the test could not compile).
- Passed after: `20-puppetdrawer-pass.txt` (5 checks).
- App compile: `:app:compileDefaultDebugJavaWithJavac` passed (exit 0, warnings only). Neighbouring suites `run-puppet.sh` (16/16) and `run-drawerplace.sh` (21/21) pass.

## Needs the Note 9 / tablet
Open a rigged picture's Puppet tab on the tablet in landscape: it should open short, the upper body should be tappable, MORE should reveal the Selected panel. Check portrait is unchanged. The row count is fixed when the drawer is built, so a pin added while it is open keeps the old height until the next open.

## Not done
The other half of the ANI-1 note (letting placing taps pass through the drawer's empty area) is not built. The other puppet items (dangle swing, grab bar C1-C3) are untouched.
