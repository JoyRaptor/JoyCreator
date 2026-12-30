#!/usr/bin/env bash
# A Studio suite that cannot run on this machine is told as NOT RUN with its reason: not passed, not failed. The real
# run-studio-all.sh and tools/cloud/run-tests.sh on a small made-up tree, where ffmpeg is there, is fetched, or cannot be.
set -u
cd "$(dirname "$0")/../.." || exit 1
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir -p "$T/tools/jvm-harness" "$T/tools/cloud" "$T/bin" "$T/tmp"
cp tools/jvm-harness/run-studio-all.sh "$T/tools/jvm-harness/"
cp tools/cloud/run-tests.sh "$T/tools/cloud/"
H="$T/tools/jvm-harness"
echo 'echo fine' > "$H/run-good.sh"
echo 'echo broken; exit 1' > "$H/run-bad.sh"
echo 'command -v ffmpeg >/dev/null || { echo "NOT RUN: the whole suite: no ffmpeg on this machine"; exit 77; }; echo fine' > "$H/run-needs.sh"
echo 'echo "no reason given"; exit 77' > "$H/run-mute.sh"
echo 'echo "NOT RUN: a part: but it broke"; exit 1' > "$H/run-liar.sh"
echo 'echo "5 passed, 0 failed"; echo "NOT RUN: the older half: its commit is not here"' > "$H/run-half.sh"
echo 'exit 0' > "$H/run-silent.sh"
echo 'echo "NOT RUN: no reason beside it"; exit 77' > "$H/run-short.sh"
echo 'echo "Test: 0 passed, 0 failed"' > "$H/run-zero.sh"
echo 'echo "Test: 10 passed, 0 failed"' > "$H/run-ten.sh"
echo 'echo "FAIL  routing: 47/48"' > "$H/run-saysfail.sh"
echo 'echo "91 passed, 1 failed"' > "$H/run-onebad.sh"
bad=0
ok() { if [ "$2" = 1 ]; then echo "ok   $1"; else echo "FAIL $1"; bad=$((bad+1)); sed 's/^/       /' "$T/said"; fi; }
says() { grep -qE -- "$1" "$T/said" && echo 1 || echo 0; }
# A PATH with the few programs both scripts use and no ffmpeg, whatever this machine has.
for p in bash sh cat chmod cp cut date dirname basename grep head ls mkdir mktemp rm sed tail tr wc sleep timeout env; do
    q=$(command -v "$p") && printf '#!%s\nexec "%s" "$@"\n' "$(command -v bash)" "$q" > "$T/bin/$p" && chmod +x "$T/bin/$p"
done
run() { ( cd "$T" && HOME="$T/tmp" TEMP="$T/tmp" PATH="$T/bin" "$(command -v bash)" "$@" ) > "$T/said" 2>&1; rc=$?; }
sudo_is() { printf '#!%s\necho asked >> "%s"\n%s\n' "$(command -v bash)" "$T/asked" "$1" > "$T/bin/sudo"; chmod +x "$T/bin/sudo"; rm -f "$T/asked"; }

run tools/jvm-harness/run-studio-all.sh good needs
ok "the reason stands beside its name" "$(says '^NOT RUN  needs .*no ffmpeg on this machine$')"
ok "it is counted by itself" "$(says '^Studio harness: 1 passed, 0 failed, 1 not run -> needs$')"
ok "it fails nobody" "$([ "$rc" = 0 ] && echo 1)"
run tools/jvm-harness/run-studio-all.sh good bad needs
ok "beside a red one, both are named" "$(says '^Studio harness: 1 passed, 1 failed -> bad, 1 not run -> needs$')"
run tools/jvm-harness/run-studio-all.sh good mute liar
ok "without a reason, or after a failure, it is a failure" "$(says '^Studio harness: 1 passed, 2 failed -> mute liar$')"
run tools/jvm-harness/run-studio-all.sh ten saysfail onebad
ok "a last line that says it failed, with a good answer, is a failure" "$(says '^Studio harness: 1 passed, 2 failed -> saysfail onebad$')"
run tools/jvm-harness/run-studio-all.sh good half
ok "a part left out is told beside its name" "$(says '^PARTLY   half .*not run: the older half: its commit is not here$')"
ok "it is not counted as passed" "$(says '^Studio harness: 1 passed, 0 failed, 1 partly run -> half$')"
ok "and fails nobody" "$([ "$rc" = 0 ] && echo 1)"
run tools/jvm-harness/run-studio-all.sh ten silent zero short
ok "no word, nothing counted, or no reason: a failure" "$(says '^Studio harness: 1 passed, 3 failed -> silent zero short$')"
run tools/jvm-harness/run-studio-all.sh good
ok "with nothing left out the line is as it was" "$(says '^Studio harness: 1 passed, 0 failed$')"

# The whole list, as GitHub asks for it: here only three suites.
sed -i -E 's/^(SUITES=).*/\1"good needs half"/' "$H/run-studio-all.sh"
sudo_is 'echo "E: no network"; exit 100'
run tools/cloud/run-tests.sh studio
ok "ffmpeg cannot be fetched: said" "$(says '^ffmpeg could not be fetched: E: no network')"
ok "the summary names what was not run, and why" "$(says '^- `studio / needs` the whole suite: no ffmpeg on this machine$')"
ok "the summary line counts it" "$(says '^\| studio \| PASS .*1 passed, 0 failed, 1 not run -> needs, 1 partly run -> half \|$')"
ok "the part left out stands there too" "$(says '^- `studio / half` the older half: its commit is not here$')"
ok "and no suite is red for it" "$([ "$rc" = 0 ] && echo 1)"
sudo_is "echo 'exit 0' > \"$T/bin/ffmpeg\"; chmod +x \"$T/bin/ffmpeg\""
run tools/cloud/run-tests.sh studio
ok "ffmpeg fetched: the suite runs" "$(says '2 passed, 0 failed, 1 partly run -> half \|$')"
ok "and ffmpeg is not said to be missing" "$([ "$(says 'ffmpeg on this machine|could not be fetched')" = 0 ] && echo 1)"
sudo_is 'exit 1'
run tools/cloud/run-tests.sh studio
ok "ffmpeg is there: nothing is fetched" "$([ ! -e "$T/asked" ] && echo 1)"
rm -f "$T/bin/ffmpeg"
run tools/cloud/run-tests.sh nosuch
ok "another suite asked for: nothing is fetched" "$([ ! -e "$T/asked" ] && echo 1)"
# A suite outside the Studio list (here the folder tests), by the same words.
mkdir -p "$T/tools/joyfolder-tests"; F="$T/tools/joyfolder-tests/run.sh"
folder() { echo "$1" > "$F"; run tools/cloud/run-tests.sh joyfolder; }
folder 'echo "5 pass, 0 fail"'
ok "a suite of its own that passed" "$(says '^\| joyfolder \| PASS .*5 pass, 0 fail \|$')"
folder 'echo "NOT RUN: the old folder: no such file here"; echo "5 pass, 0 fail"'
ok "one that left a part out" "$(says '^\| joyfolder \| PARTLY .*5 pass, 0 fail \|$')"
ok "... with the reason under its heading" "$(says '^- `joyfolder` the old folder: no such file here$')"
folder 'echo "NOT RUN: all of it: no java here"; exit 77'
ok "one that did nothing" "$([ "$rc" = 0 ] && says '^\| joyfolder \| NOT RUN ')"
folder 'echo "all good"'
ok "one that ends well with no result line" "$([ "$rc" = 1 ] && says '^\| joyfolder \| FAIL .*no result line')"
folder 'echo "0 pass, 0 fail"'
ok "one that counted nothing" "$([ "$rc" = 1 ] && says '^\| joyfolder \| FAIL ')"
run tools/cloud/run-tests.sh jb-gl
ok "a runner that this branch does not have" "$([ "$rc" = 0 ] && says '^\| jb-gl \| NOT RUN ')"
echo "not run: $bad failed"
[ "$bad" = 0 ]
