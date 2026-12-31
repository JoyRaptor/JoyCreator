#!/usr/bin/env bash
# One part of an emulator run: its emulator, the app on it, and its classes one after another.
#
#   emu_part.sh boot              makes the emulator and waits until Android is up
#   emu_part.sh install           puts this run's app and tests on it
#   emu_part.sh again             after its death: what is left of it is ended, then boot (its data wiped) and install
#   emu_part.sh run <class,...>   every class on its own; one line for each (more when a method failed or left itself out) in
#                                 emu-out/classes.txt, read by tools/cloud/class_result.py; the list itself in emu-out/list.txt
#
# The emulator sometimes dies. The first time it is booted once more and the part goes on with the classes not yet run; one that
# was in the middle of a method is a FAIL and is not repeated (it may be what kills it). The second time, or when the part's time
# is up, the classes left over are listed as NEVER RAN: nothing is known of them, and the part is red.
#
# Planted, to prove this (the workflow's input "fault", off by default):
#   kill-once   the emulator is ended after the first class
#   kill-twice  the same, and again in the middle of the third class run
#   freeze      the app is stopped in the first class's first method, until Android calls it "not responding"
#   time-up     the part has a minute and a half
#
# Used by .github/workflows/avatar-emulator.yml, as it is in the commit the workflow comes from: the tested branch may be older.
# Test: tools/cloud/test_emu_part.py (a made-up adb and emulator, no network).
set +e -uo pipefail

T="$RUNNER_TEMP"
# What the classes of a part may take together; a second boot is not counted in it. The 241 classes of 12-31 take about 775 minutes
# (class-minutes.txt), 97 for each of eight parts; this is a third more. The step's limit in the workflow must stay above it.
PART_SECONDS=${PART_SECONDS:-7800}
CLASS_SECONDS=${CLASS_SECONDS:-900}
AGAIN_SECONDS=${AGAIN_SECONDS:-480}   # the second boot with its install (it should take a minute or two)
INSTALL_SECONDS=${INSTALL_SECONDS:-300}   # each of the two installs
LEAST_SECONDS=${LEAST_SECONDS:-60}    # with less than this left no further class is begun
ALIVE_WAIT=${ALIVE_WAIT:-5}

# <seconds> <command...>. Every wait here has an end: an adb that hangs costs its own seconds, never the part.
# --foreground: a plain timeout makes a process group of its own, so when "again" is cut off by the limit around it, the waits
# inside lived on and held the step's output open (12-31, 400 s in the test). Like this they end with it.
within() { timeout --foreground -k 5 "$@"; }

boot() {   # [more of the emulator's options]
  "$ANDROID_HOME/emulator/emulator" -avd avatar -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu "$GPU" -accel on "$@" > "$T/emulator.log" 2>&1 &
  local pid=$!
  echo "$pid" > "$T/emulator.pid"
  # (looked at all the way: it can be gone again after adb has listed it)
  local end=$((SECONDS + 600))
  until [ "$(within 30 adb -e shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
    if ! kill -0 "$pid" 2>/dev/null; then echo "the emulator ended while it was booting:"; cat "$T/emulator.log"; return 1; fi
    if [ "$SECONDS" -ge "$end" ]; then echo "the emulator was not up in 10 minutes:"; cat "$T/emulator.log"; return 1; fi
    sleep 2
  done
  # steadier taps and screenshots: no animations, screen stays on, portrait
  within 30 adb -e shell settings put global window_animation_scale 0 &&
  within 30 adb -e shell settings put global transition_animation_scale 0 &&
  within 30 adb -e shell settings put global animator_duration_scale 0 &&
  within 30 adb -e shell settings put global hide_error_dialogs 1 &&   # (the emulator's own "Pixel Launcher isn't responding" lay over the app for a whole run and took every tap, 12-22)
  within 30 adb -e shell svc power stayon true || return 1
  within 30 adb -e shell input keyevent 82 || true
  echo "abi: $(within 30 adb -e shell getprop ro.product.cpu.abilist | tr -d '\r')"
  # the screen is turned by the tests themselves (Emu.turn, -e orientation): adb user_rotation did not turn API 30
  within 30 adb -e shell wm size; within 30 adb -e shell wm density
}

create() {
  mkdir -p "$ANDROID_AVD_HOME"
  echo no | "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd --name avatar \
    --package "system-images;android-$API;google_apis;x86_64" --device "$DEVICE" || return 1
  # (a front and a back camera, both the emulator's own moving picture: AvatarCameraTest opens each)
  printf 'hw.ramSize=3072\nvm.heapSize=512\ndisk.dataPartition.size=4G\nhw.keyboard=yes\nhw.camera.front=emulated\nhw.camera.back=emulated\n' >> "$ANDROID_AVD_HOME/avatar.avd/config.ini"
}

install() {
  local apk tapk
  apk=$(find app/build/outputs/apk/default/debug -name '*arm64-v8a*.apk' -print -quit)
  [ -n "$apk" ] || apk=$(find app/build/outputs/apk/default/debug -name '*universal*.apk' -print -quit)
  tapk=$(find app/build/outputs/apk/androidTest -name '*.apk' -print -quit)
  echo "app: $apk"; echo "tests: $tapk"
  within "$INSTALL_SECONDS" adb -e install -r -g "$apk" && within "$INSTALL_SECONDS" adb -e install -r "$tapk" &&
  within 30 adb -e shell mkdir -p /sdcard/JoyTest   # an empty folder for AvatarSendToStudioTest to choose as the Joy Creator folder
}

kill_emulator() {
  kill -9 "$(cat "$T/emulator.pid")" 2>/dev/null
  pkill -9 -f 'qemu-system.*-avd avatar' 2>/dev/null
  true
}

again() {   # (one that hangs still holds its port and its files)
  kill_emulator
  within 20 adb kill-server > /dev/null 2>&1
  sleep 2
  rm -rf "$ANDROID_AVD_HOME"/avatar.avd/*.lock
  cp "$T/emulator.log" "$T/emulator-first.log" 2>/dev/null
  boot -wipe-data && install
}

# It answers, not only: it is in adb's list. Three times, for one that is only slow, or that adb is just finding again.
alive() {
  local n
  for n in 1 2 3; do
    [ "$(within 20 adb -e shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && return 0
    [ "$n" = 3 ] || sleep "$ALIVE_WAIT"
  done
  return 1
}

never_ran() {   # why, class...
  local why=$1 c; shift
  for c in "$@"; do echo "NEVER RAN $c: $why"; done | tee -a emu-out/classes.txt
}

in_a_method() {   # (or its class's time is over)
  local end=$((SECONDS + CLASS_SECONDS))
  until grep -q '^INSTRUMENTATION_STATUS_CODE: 1' emu-out/one.txt 2>/dev/null || [ "$SECONDS" -ge "$end" ]; do sleep 0.2; done
}

plant() {   # the number of the class that begins, from 1; runs beside it
  case "$FAULT:$1" in
    kill-twice:3) in_a_method; echo "PLANTED: the emulator is ended in the middle of a method"; kill_emulator ;;
    freeze:1) in_a_method; sleep 5
      echo "PLANTED: the app is stopped"
      within 20 adb -e shell "run-as $PKG kill -STOP \$(pidof $PKG)"
      for _ in 1 2 3 4 5 6; do within 20 adb -e shell input tap 500 900; sleep 2; done ;;
  esac
}

live_log() { adb -e logcat -v time >> emu-out/logcat-live.txt 2>&1 & LOGCAT=$!; }   # kept even if the emulator dies mid-test

run() {
  local list=() C i=0 begun=0 boots=1 FIRST=1 t0=$SECONDS limit=$PART_SECONDS left secs RC SEEN HPID LAST P STATE PLANT t
  [ "$FAULT" = time-up ] && limit=90
  IFS=, read -ra list <<< "$1"
  COMMON=(-e msaa "$MSAA" -e orientation "$ORIENT")
  case "$FAULT" in none|kill-once|kill-twice|freeze|time-up) ;; *) COMMON+=(-e fault "$FAULT") ;; esac
  READ="$T/class_result.py"
  # The known faults are the tested commit's own list: a branch that mends one takes its line out. An older branch has none.
  KNOWN=(); [ -f tools/cloud/known-red.txt ] && KNOWN=(--known tools/cloud/known-red.txt)
  within 30 adb -e logcat -c
  printf '%s\n' "${list[@]}" > emu-out/list.txt
  : > emu-out/logcat-live.txt; : > emu-out/instrument.txt; : > emu-out/classes.txt
  live_log
  mkdir -p "$T/pics"
  # the app's permissions, given again after each clean start (as install -g gave them; a grant that is not a runtime one fails, harmlessly)
  PERMS=$(within 30 adb -e shell dumpsys package "$PKG" | sed -n '/requested permissions:/,/install permissions:/p' | grep -o 'android.permission.[A-Z_]*' | sort -u)
  # each class on its own, from a clean start as when it runs alone (the app's data cleared, an empty JoyTest folder):
  # a crash, a freeze, or what a class leaves behind (characters, scenes, the room's last tab), costs only that class
  while [ "$i" -lt "${#list[@]}" ]; do
    C=${list[$i]}
    if ! alive; then
      if [ "$boots" = 2 ]; then never_ran "the emulator died twice" "${list[@]:$i}"; break; fi
      boots=2; t=$SECONDS
      echo "the emulator died before $C: booting it once more"
      kill "$LOGCAT" 2>/dev/null
      if ! timeout -k 5 "$AGAIN_SECONDS" bash "$0" again; then never_ran "the emulator died and did not come up again" "${list[@]:$i}"; break; fi
      live_log
      t=$((SECONDS - t)); limit=$((limit + t))
      echo "NOTE the emulator died before $C: booted once more in $t s, and the part went on" | tee -a emu-out/classes.txt
      FIRST=1
    fi
    left=$((limit - (SECONDS - t0)))
    if [ "$left" -lt "$LEAST_SECONDS" ]; then never_ran "the part's time was up" "${list[@]:$i}"; break; fi
    secs=$CLASS_SECONDS; [ "$left" -lt "$secs" ] && secs=$left
    if [ "$FIRST" = 0 ]; then
      within 60 adb -e shell pm clear "$PKG" > /dev/null 2>&1   # (this also ends the app, a frozen one too)
      for P in $PERMS; do within 20 adb -e shell pm grant "$PKG" "$P" > /dev/null 2>&1; done
      within 30 adb -e shell "rm -rf /sdcard/JoyTest && mkdir -p /sdcard/JoyTest" > /dev/null 2>&1
    fi
    # (12-11) a fresh or cleared app shows the one-time first-run door a few seconds after the room opens, over every card and tap:
    # marked as already shown, as on any phone after its first visit. The door's own test (AvatarFirstRunDoorTest) sets the
    # flag itself before each of its visits.
    echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="first_run_door_shown" value="true" /></map>' \
      | within 30 adb -e shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cat > shared_prefs/avatar_room.xml'" > /dev/null 2>&1 || true
    within 20 adb -e shell "run-as $PKG cat shared_prefs/avatar_room.xml" 2>/dev/null | grep -q first_run_door_shown \
      || echo "NOTE $C: the first-run door's flag could not be set" | tee -a emu-out/flake.txt
    FIRST=0
    echo "=== $C" | tee -a emu-out/instrument.txt
    SEEN=$(($(wc -l < emu-out/logcat-live.txt) + 1))
    # MusicScape and TitleScreen are drawn by the graphics chip: in software one picture can hold the screen for over 5 s, and
    # Android then ended the whole test as "not responding". Marked as being debugged, the app is waited for (12-22); each such
    # freeze is told of in a FROZE line. (JoybotBadgeTest and JoybotUndoRoomsTest open TitleScreen themselves: it ended both on 12-31)
    case "$C" in
      *TitleScreen*|*MusicScape*|*.Mash*|*.JoybotBadgeTest*|*.JoybotUndoRoomsTest*) within 20 adb -e shell am set-debug-app --persistent "$PKG" ;;
      *) within 20 adb -e shell am clear-debug-app ;;
    esac
    : > emu-out/one.txt
    begun=$((begun + 1)); plant "$begun" & PLANT=$!
    within "$secs" adb -e shell am instrument -w -r -e class "$C" "${COMMON[@]}" "$PKG.test/$RUNNER_CLASS" > emu-out/one.txt 2>&1
    RC=$?; [ "$RC" = 137 ] && RC=124   # (its time was up, and it had to be ended the hard way)
    kill "$PLANT" 2>/dev/null
    echo "instrument exit: $RC; device: $(within 20 adb -e get-state 2>&1)" >> emu-out/one.txt
    if [ "$RC" = 124 ] && [ "$secs" -lt "$CLASS_SECONDS" ]; then echo "the part's time was up" >> emu-out/one.txt; fi
    if [ "$RC" = 124 ]; then
      # a class that ran out of time: every thread's Java stack at that moment, so a hang shows where it is (AVA-z, 12-11)
      HPID=$(within 20 adb -e shell pidof "$PKG" | tr -d '\r')
      if [ -n "$HPID" ]; then
        # (su is not on this image and /data/anr is root's: adb root for the read, unroot after so later classes run as before)
        within 30 adb -e root > /dev/null 2>&1 || true
        within 60 adb -e wait-for-device || true
        within 20 adb -e shell kill -3 "$HPID" || true
        sleep 6
        LAST=$(within 20 adb -e shell "ls -t /data/anr | head -1" 2>/dev/null | tr -d '\r')
        [ -n "$LAST" ] && within 30 adb -e shell "cat /data/anr/$LAST" > "emu-out/hang-${C##*.}.txt" 2>&1 || true
        within 30 adb -e unroot > /dev/null 2>&1 || true
        within 60 adb -e wait-for-device || true
        echo "TIMEOUT $C: stacks in hang-${C##*.}.txt ($(wc -l < "emu-out/hang-${C##*.}.txt" 2>/dev/null || echo 0) lines)" | tee -a emu-out/flake.txt
      fi
    fi
    # 12-11: ONE retry, only for the known infrastructure crash: the arm64-on-x86 emulator image (libndk_translation) dies
    # with SIGILL on an instruction it does not implement (AvatarKeyVideoTest, 1 run in 60). A failed assertion or any
    # other crash is never retried.
    if grep -q 'shortMsg=Process crashed' emu-out/one.txt && tail -n +"$SEEN" emu-out/logcat-live.txt | grep -q 'Fatal signal 4 (SIGILL)' \
        && tail -n +"$SEEN" emu-out/logcat-live.txt | grep -q 'libndk_translation'; then
      echo "FLAKE: emulator translation SIGILL in $C (known, infrastructure): retrying it once" | tee -a emu-out/flake.txt
      echo "### Flake: emulator translation SIGILL in $C, repeated once" >> "$T/flakes.md"
      cat emu-out/one.txt >> emu-out/instrument-first.txt
      within "$secs" adb -e shell am instrument -w -r -e class "$C" "${COMMON[@]}" "$PKG.test/$RUNNER_CLASS" > emu-out/one.txt 2>&1
      echo "retry instrument exit: $?; device: $(within 20 adb -e get-state 2>&1)" >> emu-out/one.txt
    fi
    cat emu-out/one.txt >> emu-out/instrument.txt
    STATE=device; alive || STATE=gone
    if [ "$STATE" = gone ] && ! grep -q '^INSTRUMENTATION_STATUS_CODE: ' emu-out/one.txt; then
      echo "(the emulator was gone before a method of $C began: this does not count as its run)" | tee -a emu-out/instrument.txt
      continue
    fi
    # PASS, PARTLY RUN (some methods left themselves out: each with its reason), FAIL, or NOT RUN
    python3 "$READ" one emu-out/one.txt "$C" "$STATE" "${KNOWN[@]}" > emu-out/one-result.txt || echo "FAIL $C (its output could not be read)" > emu-out/one-result.txt
    # and a line for each time a screen of the app did not answer, whether Android ended the test for it or waited
    python3 "$READ" froze emu-out/logcat-live.txt "$SEEN" "$C" emu-out/one.txt >> emu-out/one-result.txt || echo "FAIL $C (its log could not be read for freezes)" > emu-out/one-result.txt
    tee -a emu-out/classes.txt < emu-out/one-result.txt
    i=$((i + 1))
    if [ "$STATE" = device ]; then
      within 20 adb -e shell input keyevent 3 > /dev/null 2>&1 || true   # (Home between classes)
      # this class's pictures, before the next clean start clears them
      within 120 adb -e exec-out run-as "$PKG" tar -cf - files/avatar-emu 2> /dev/null > "$T/one.tar" && tar -xf "$T/one.tar" -C "$T/pics" 2> /dev/null || true
    fi
    case "$FAULT:$begun" in kill-once:1|kill-twice:1) echo "PLANTED: the emulator is ended between two classes"; kill_emulator ;; esac
  done
  kill "$LOGCAT" 2>/dev/null
  true
}

case "${1:-}" in
  boot) create && boot ;;
  install) install ;;
  again) again ;;
  run) run "$2" ;;
  *) echo "emu_part.sh boot | install | again | run <class,...>"; exit 2 ;;
esac
