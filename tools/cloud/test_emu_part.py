#!/usr/bin/env python3
"""emu_part.sh with a made-up adb and emulator: what a reader is told when the emulator dies once, twice, does not come back, when
the part's time is up, and when the app freezes. No network, no Android. Exit 0 = all pass."""
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time

HERE = os.path.dirname(os.path.abspath(__file__))
bad = 0

# The emulator is a process that sleeps; it is alive while its number is. $W/plan says what a class does: "a.Two die" and so on.
EMULATOR = r'''#!/bin/bash
echo "boot $*" >> "$W/boots"
if [ "$(wc -l < "$W/boots")" -gt "$(cat "$W/may-boot")" ]; then
  [ "${SECOND:-}" = dies ] && exec sleep 5
  [ "${SECOND:-}" = mute ] || exit 1
fi
exec sleep 120
'''
ADB = r'''#!/bin/bash
[ "$1" = kill-server ] && exit 0
shift
up() { kill -0 "$(cat "$RUNNER_TEMP/emulator.pid" 2>/dev/null)" 2>/dev/null; }
up || { echo "error: no emulators found" >&2; exit 1; }
status() { printf 'INSTRUMENTATION_STATUS: class=%s\nINSTRUMENTATION_STATUS: current=1\nINSTRUMENTATION_STATUS: numtests=1\nINSTRUMENTATION_STATUS: test=x\nINSTRUMENTATION_STATUS_CODE: %s\n' "$C" "$1"; }
LINE='I/WindowManager(  1): Input event dispatching timed out sending to com.fadcam.beta/cc.joycreator.textlab.TextLabActivity.  Reason: ab1 com.fadcam.beta/cc.joycreator.textlab.TextLabActivity (server) is not responding. Waited'
case "$*" in
  get-state) echo device ;;
  "shell getprop sys.boot_completed")
    if [ -n "${SECOND:-}" ] && [ "$(wc -l < "$W/boots")" -gt "$(cat "$W/may-boot")" ]; then [ "$SECOND" = mute ] && exec sleep 300; exit 0; fi
    echo 1 ;;
  "logcat -v time") tail -n +1 -f "$W/log" --pid=$$ 2>/dev/null ;;
  "shell run-as com.fadcam.beta kill -STOP"*) touch "$W/stopped" ;;
  "shell run-as com.fadcam.beta cat"*) echo first_run_door_shown ;;
  "shell am instrument"*)
    C=$(echo "$*" | sed 's/.* -e class \([^ ]*\) .*/\1/'); echo "$C" >> "$W/ran"
    case "$(sed -n "s/^$C //p" "$W/plan")" in
      die) status 1; kill -9 "$(cat "$RUNNER_TEMP/emulator.pid")"; exit 1 ;;
      die-before) sed -i "/^$C /d" "$W/plan"; kill -9 "$(cat "$RUNNER_TEMP/emulator.pid")"; exit 1 ;;
      long) status 1; exec sleep 60 ;;
      busy) status 1; while up; do sleep 0.5; done; exit 1 ;;
      freeze) status 1; [ "$FAULT" != freeze ] || until [ -f "$W/stopped" ]; do sleep 0.5; done; echo "$LINE 5001ms for x" >> "$W/log"; sleep 2
        echo 'INSTRUMENTATION_RESULT: longMsg=Input dispatching timed out (ab1 com.fadcam.beta/cc.joycreator.textlab.TextLabActivity (server) is not responding. Waited 5001ms for x)'
        echo 'INSTRUMENTATION_CODE: 0'; exit 0 ;;
      waited) echo "$LINE 5001ms for x" >> "$W/log"; echo "$LINE 10102ms for x" >> "$W/log"; sleep 2 ;;
    esac
    status 1; status 0; printf 'INSTRUMENTATION_RESULT: stream=\n\nOK (1 test)\n\nINSTRUMENTATION_CODE: -1\n' ;;
  "shell run-as"*) cat > /dev/null ;;
esac
exit 0
'''


def check(what, got, want):
    global bad
    ok = got == want
    bad += not ok
    print("%s   %s%s" % ("ok" if ok else "FAIL", what, "" if ok else ":\n       got  %s\n       want %s" % (got, want)))


def bash():
    """Not Windows' own bash.exe, which is another system's."""
    git = shutil.which("git")
    if os.name == "nt" and git:
        for up in ("..", os.path.join("..", "..")):
            b = os.path.join(os.path.dirname(git), up, "bin", "bash.exe")
            if os.path.isfile(b):
                return b
    return "bash"


def part(classes, plan="", boots=2, fault="none", **more):
    """(the lines of classes.txt, its count, the classes that were begun, how often it booted)"""
    with tempfile.TemporaryDirectory() as d:
        d = d.replace("\\", "/")
        for folder in ("bin", "temp", "sdk/emulator", "avd/avatar.avd", "app/build/outputs/apk/default/debug", "app/build/outputs/apk/androidTest", "emu-out"):
            os.makedirs(os.path.join(d, folder))
        for path, text in (("bin/adb", ADB), ("sdk/emulator/emulator", EMULATOR), ("plan", plan), ("may-boot", str(boots)), ("log", ""), ("boots", ""), ("ran", ""),
                           ("bin/python3", '#!/bin/bash\nexec "%s" -B "$@"\n' % sys.executable.replace("\\", "/")),
                           ("app/build/outputs/apk/default/debug/arm64-v8a.apk", ""), ("app/build/outputs/apk/androidTest/t.apk", "")):
            with open(os.path.join(d, path), "w", encoding="utf-8", newline="\n") as f:
                f.write(text)
        for path in ("bin/adb", "bin/python3", "sdk/emulator/emulator"):
            os.chmod(os.path.join(d, path), 0o755)
        shutil.copy(os.path.join(HERE, "class_result.py"), os.path.join(d, "temp"))
        env = dict(os.environ, W=d, RUNNER_TEMP=d + "/temp", ANDROID_HOME=d + "/sdk", ANDROID_AVD_HOME=d + "/avd", GPU="guest", MSAA="4", ORIENT="portrait",
                   FAULT=fault, PKG="com.fadcam.beta", RUNNER_CLASS="r.Runner", ALIVE_WAIT="0", S=os.path.join(HERE, "emu_part.sh").replace("\\", "/"))
        env.update({k: str(v) for k, v in more.items()})
        # (the first boot as the workflow's own step does it, but for making the emulator; whatever sleeps on is ended)
        script = 'cd "$W"; W=$(pwd); export W; export PATH="$W/bin:$PATH"; "$ANDROID_HOME/emulator/emulator" first > /dev/null 2>&1 & sleep 1; echo $! > "$RUNNER_TEMP/emulator.pid"; ' \
                 'cd "$W"; export PATH="$PWD/bin:$PATH"; bash "$S" run "%s"; kill -9 "$(cat "$RUNNER_TEMP/emulator.pid")"' % ",".join(classes)
        p = subprocess.run([bash(), "-c", script], env=env, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=240)
        said = p.stdout.decode("utf-8", "replace")

        def lines(name):
            with open(os.path.join(d, name), encoding="utf-8") as f:
                return f.read().split("\n")[:-1]
        total = subprocess.run([sys.executable, "-B", os.path.join(HERE, "class_result.py"), "total", d + "/emu-out/classes.txt"], stdout=subprocess.PIPE).stdout.decode("utf-8")
        got = lines("emu-out/classes.txt")
        if not got:
            print(said)
        # (how long the second boot took is not the same every time)
        got = [w.split(" more in ")[0] if w.startswith("NOTE") else w for w in got]
        return got, total.split("; fast")[0].strip(), lines("ran"), len(lines("boots"))


ABCD = ["a.One", "a.Two", "a.Three", "a.Four"]
P = "PASS %s (1 method)"
NOTE = "NOTE the emulator died before %s: booted once"
NEVER = "NEVER RAN %s: %s"
DIED = "FAIL %s (it broke off in x, the emulator died: run it again; 0 methods run, 0 left out)"

check("nothing happens: as before", part(ABCD[:2]),
      ([P % "a.One", P % "a.Two"], "pass: 2 classes: 2 passed, 0 failed, 0 known, 0 never ran", ABCD[:2], 1))
check("one class alone", part(ABCD[:1]), ([P % "a.One"], "pass: 1 classes: 1 passed, 0 failed, 0 known, 0 never ran", ABCD[:1], 1))
check("it dies between two classes: booted once more, nothing lost, green", part(ABCD[:3], fault="kill-once"),
      ([P % "a.One", NOTE % "a.Two", P % "a.Two", P % "a.Three"], "pass: 3 classes: 3 passed, 0 failed, 0 known, 0 never ran", ABCD[:3], 2))
check("it dies in a method: that class is a FAIL and is not repeated, the others run", part(ABCD[:3], "a.Two die\n"),
      ([P % "a.One", DIED % "a.Two", NOTE % "a.Three", P % "a.Three"], "fail: 3 classes: 2 passed, 1 failed, 0 known, 0 never ran", ABCD[:3], 2))
check("it is gone before a method began: the class gets its run on the second", part(ABCD[:2], "a.One die-before\n"),
      ([NOTE % "a.One", P % "a.One", P % "a.Two"], "pass: 2 classes: 2 passed, 0 failed, 0 known, 0 never ran", ["a.One", "a.One", "a.Two"], 2))
twice = NEVER % ("a.Four", "the emulator died twice")
check("it dies twice: the rest never ran, and that is red", part(ABCD, "a.One die\na.Three die\n"),
      ([DIED % "a.One", NOTE % "a.Two", P % "a.Two", DIED % "a.Three", twice], "fail: 4 classes: 1 passed, 2 failed, 0 known, 1 never ran", ABCD[:3], 2))
check("the same, planted by the workflow's input", part(ABCD, "a.Three busy\n", fault="kill-twice"),
      ([P % "a.One", NOTE % "a.Two", P % "a.Two", DIED % "a.Three", twice], "fail: 4 classes: 2 passed, 1 failed, 0 known, 1 never ran", ABCD[:3], 2))
check("it does not come up again: the rest never ran", part(ABCD[:3], "a.One die\n", boots=1, AGAIN_SECONDS=20),
      ([DIED % "a.One"] + [NEVER % (c, "the emulator died and did not come up again") for c in ABCD[1:3]],
       "fail: 3 classes: 0 passed, 1 failed, 0 known, 2 never ran", ABCD[:1], 2))
# (12-31: the wait inside the second boot outlived the limit around it, and held this output open for 400 s)
for second, limit, what in (("mute", 20, "it comes up, but adb hangs: the limit ends the boot and all that waits in it"),
                            ("dies", 200, "adb lists it, and then it is gone: that is seen, not waited out")):
    t = time.time()
    check(what, part(ABCD[:3], "a.One die\n", boots=1, AGAIN_SECONDS=limit, SECOND=second),
          ([DIED % "a.One"] + [NEVER % (c, "the emulator died and did not come up again") for c in ABCD[1:3]],
           "fail: 3 classes: 0 passed, 1 failed, 0 known, 2 never ran", ABCD[:1], 2))
    check("   and nothing holds the part up after it", time.time() - t < 150, True)
check("it dies after the last class: no second boot for nothing", part(ABCD[:1], fault="kill-once"),
      ([P % "a.One"], "pass: 1 classes: 1 passed, 0 failed, 0 known, 0 never ran", ABCD[:1], 1))
check("the part's time is up: the class cut off is a FAIL that says so, the rest never ran", part(ABCD[:3], "a.Two long\n", PART_SECONDS=20, LEAST_SECONDS=1),
      ([P % "a.One", "FAIL a.Two (the part's time was up in x; 0 methods run, 0 left out)", NEVER % ("a.Three", "the part's time was up")],
       "fail: 3 classes: 1 passed, 1 failed, 0 known, 1 never ran", ABCD[:2], 1))
check("a freeze that Android ends the test for: told of, the next class runs", part(ABCD[:2], "a.One freeze\n"),
      (["FAIL a.One (it broke off in x; 0 methods run, 0 left out)", "FROZE a.One: TextLabActivity did not answer for 5 s or more, and Android ended the test", P % "a.Two"],
       "fail: 2 classes: 1 passed, 1 failed, 0 known, 0 never ran; 1 freeze", ABCD[:2], 1))
check("the same, planted by the workflow's input", part(ABCD[:2], "a.One freeze\n", fault="freeze"),
      (["FAIL a.One (it broke off in x; 0 methods run, 0 left out)", "FROZE a.One: TextLabActivity did not answer for 5 s or more, and Android ended the test", P % "a.Two"],
       "fail: 2 classes: 1 passed, 1 failed, 0 known, 0 never ran; 1 freeze", ABCD[:2], 1))
check("a freeze that was waited out: the pass does not hide it", part(ABCD[:2], "a.One waited\n"),
      ([P % "a.One", "FROZE a.One: TextLabActivity did not answer for 10 s or more, waited out", P % "a.Two"],
       "pass: 2 classes: 2 passed, 0 failed, 0 known, 0 never ran; 1 freeze", ABCD[:2], 1))
with open(os.path.join(HERE, "emu_part.sh"), encoding="utf-8") as f:
    code = [w.split(" #")[0] for w in f.read().split("\n") if not w.lstrip().startswith("#")]
check("no adb without a limit, but the live log", [w for w in code if len(re.findall(r"\badb (?:-e|kill-server)", w)) != len(re.findall(r"\bwithin \S+ adb ", w))],
      [w for w in code if w.startswith("live_log()")])
check("one timeout inside another would outlive it: only within() and the second boot have one", len([w for w in code if re.search(r"\btimeout -", w)]), 2)
print("emulator part: %d failed" % bad)
sys.exit(1 if bad else 0)
