#!/usr/bin/env bash
# Every Studio harness suite, one after another, with one PASS/FAIL line each and a total.
# STU-H1 (11-13): Studio had ~50 run-*.sh scripts and no single command; nothing ran them all.
#
# Usage:  bash tools/jvm-harness/run-studio-all.sh            (all Studio suites)
#         bash tools/jvm-harness/run-studio-all.sh timemap fx  (only these, by run-<name>.sh)
#
# Heavy: each suite compiles part of the app with javac. It takes the machine's build lock
# (jb-gradle.lock, see tasks/AGENT_START.md) for the whole run and refuses if someone holds it.
# Logs: tools/jvm-harness/out-studio-all/<suite>.log. Exit code = number of failed suites (0 = all pass).
set -u
cd "$(dirname "$0")/../.." || exit 1

STUDIO_SUITES="adjust dialogkit align anchor audio-fx audio-fx2 audioid avatar-draw avatar-edit avatar-format avatar-marks avatar-psd avatar-solve avatar-take avatar-voice avatar-share avatar-lipcal avatar-blink avatar-lids avatar-tone avatar-walk avatar-face avatar-depth avatar-stick avatar-behaviours avatar-stack avatar-reshape avatar-whole avatar-sheet avatar-cutout avatar-signalmap avatar-ledger avatar-jobs avatar-look avatar-stagefit avatar-puppetblur avatar-stagehint avatar-motion avatar-frost avatar-joytips avatar-icons avatar-cardorder avatar-panelhead avatar-chipicons avatar-cardleads avatar-charcard avatar-limbs avatar-partops avatar-angles avatar-shapes avatar-round avatar-stream avatar-newavatar avatar-scene-leaving avatar-still voiceover-tap solid-colour avatar-studio avatar-autolips captionrich batchtrim batchfade bakepop beats caption
clipwarp consolidate flipped-handles cutjumps textfxpreview ripplecheck rippleanswer spinetail overlapclock spritefx gaplesselig spritekfwrite pipvolume reversebake pingpong mastersound cutspan downmix duck envelope flextime flip frame-parity frame-time fx footagetrail gestureangle pipaudiolanes
key lane lanechain live-flow-gl mask matte mesh motion motionflow motioncard motionmodes motionrange objtime para pinbudget pip preview-parity puppet rebase resample
rotation scalesnap sequence sidecars specj-suite stereo speck specq specr spect splitcopy sheetcopies sheet-library sprite spritelab-audit spritescrub spritesplit textstyle
<<<<<<< HEAD
<<<<<<< HEAD
transvol timemap footagespans motionlayer titlestyle undo visfollow snap previewclock studiopath pathplan workloss diskstamp vislab-home heroclips lobbyidle looks-home recording-room dualstream capture-trigger app-names dual-files english-lint plain-errors undo-lint undosteps copy-lint deadstate-lint orphan-lint persist-lint stub-lint marks spriteglpose finegesture captionhide itemlabel addimage rowrefresh drawerkit sharedstart vis-keyknobs chatplace vislabplace pictureshift studioback livesteps paintroundtrip updates labs-audit textlabroom drawnspan shareinprogress nofilmcanvas lobbyresize audiorows leadfiller trimtap soundcenter soundscrub textfxroute transcripthome playerhandback transparams trimbracket glslascii transdirection spritelab-post markerclock sheetreload paneswipe videosheet pipfade widetools drawertoggle doubletapdrawer assetpins slidermagnets audiorecut cleanalign pipsound exportdeath transtotal pipkeytwice spritelab-web"
STUDIO_SUITES="$STUDIO_SUITES playheadcatch"  # W1-P013 (own line so the list above merges cleanly)
=======
transvol timemap footagespans motionlayer titlestyle undo visfollow snap previewclock studiopath pathplan workloss diskstamp vislab-home heroclips lobbyidle looks-home recording-room dualstream capture-trigger app-names dual-files english-lint plain-errors undo-lint undosteps copy-lint deadstate-lint orphan-lint persist-lint stub-lint marks spriteglpose finegesture captionhide itemlabel addimage rowrefresh drawerkit sharedstart vis-keyknobs chatplace vislabplace pictureshift studioback livesteps paintroundtrip updates labs-audit textlabroom drawnspan shareinprogress nofilmcanvas lobbyresize audiorows leadfiller trimtap soundcenter soundscrub textfxroute transcripthome playerhandback transparams trimbracket glslascii transdirection spritelab-post markerclock sheetreload paneswipe videosheet pipfade widetools drawertoggle doubletapdrawer assetpins slidermagnets audiorecut cleanalign pipsound exportdeath transtotal pipkeytwice knobfollow"
>>>>>>> 0d24b5c61 (W1-P007: any FX knob follows an object's movement or size)
=======
transvol timemap footagespans motionlayer titlestyle undo visfollow snap previewclock studiopath pathplan workloss diskstamp vislab-home heroclips lobbyidle looks-home recording-room dualstream capture-trigger app-names dual-files english-lint plain-errors undo-lint undosteps copy-lint deadstate-lint orphan-lint persist-lint stub-lint marks spriteglpose finegesture captionhide itemlabel addimage rowrefresh drawerkit sharedstart vis-keyknobs chatplace vislabplace pictureshift studioback livesteps paintroundtrip updates labs-audit textlabroom drawnspan shareinprogress nofilmcanvas lobbyresize audiorows leadfiller trimtap soundcenter soundscrub textfxroute transcripthome playerhandback transparams trimbracket glslascii transdirection spritelab-post markerclock sheetreload paneswipe videosheet pipfade widetools drawertoggle doubletapdrawer assetpins slidermagnets audiorecut cleanalign pipsound exportdeath transtotal pipkeytwice knobfollow landingseam"
>>>>>>> dc2e613d9 (W1-P022: trims and reorders land with the same seam as a dropped clip)
SUITES="${*:-$STUDIO_SUITES}"
LOCK="${TEMP:-$HOME/AppData/Local/Temp}/jb-gradle.lock"
[ -d "$HOME/AppData/Local/Temp" ] && LOCK="$HOME/AppData/Local/Temp/jb-gradle.lock"
if ! ( set -o noclobber; echo "run-studio-all.sh $(date -Iseconds)" > "$LOCK" ) 2>/dev/null; then
  echo "Build lock held by: $(head -1 "$LOCK" 2>/dev/null). Try again when it is free."; exit 99
fi
trap 'rm -f "$LOCK"' EXIT

LOGS=tools/jvm-harness/out-studio-all
mkdir -p "$LOGS"
pass=0; fail=0; failed=""
for s in $SUITES; do
  script="tools/jvm-harness/run-$s.sh"
  if [ ! -f "$script" ]; then echo "MISSING  $s"; fail=$((fail+1)); failed="$failed $s"; continue; fi
  start=$(date +%s)
  if bash "$script" > "$LOGS/$s.log" 2>&1; then
    printf 'PASS     %-16s %3ss\n' "$s" "$(( $(date +%s) - start ))"; pass=$((pass+1))
  else
    printf 'FAIL     %-16s %3ss  (see %s)\n' "$s" "$(( $(date +%s) - start ))" "$LOGS/$s.log"
    fail=$((fail+1)); failed="$failed $s"
  fi
done
echo "Studio harness: $pass passed, $fail failed${failed:+ ->$failed}"
exit "$fail"
