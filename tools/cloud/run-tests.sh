#!/usr/bin/env bash
# Runs the test suites on GitHub's runner (.github/workflows/build.yml, variant "tests"), one after another, and
# writes a SHORT summary: each suite's time and pass count, and for failures only the failing tests' own output.
# The Studio list's whole log is kept beside it, in cloud-out/studio-log.txt (studio_log.sh).
# Started by `tools/cloud-build.ps1 test <ref> [suites]`; not meant for the PC (there, run suites under the lock).
#
# Suites (default: all):
#   jb-core        JoyBrush core            gradlew -p joybrush :core:jvmTest
#   jb-androidkit  JoyBrush androidkit      gradlew -p joybrush :androidkit:test
#   jb-android     JoyBrush Android unit    gradlew :joybrush-android:testDebugUnitTest
#   jb-gl          JoyBrush shader checks   joybrush/tools/gl_checks.js in the runner's Chrome (runs core's fixture tests first)
#   app-unit       the app's unit tests     gradlew :app:testDefaultDebugUnitTest (app/src/test; needs the prebuild of a harness suite)
#   studio         Studio JVM harness       tools/jvm-harness/run-studio-all.sh (one line per harness suite)
#   joyfolder      Joy Creator folder       tools/joyfolder-tests/run.sh (needs the gson jar in the Gradle cache: run a Gradle suite first)
#   joybot         Joybot harness + bench   run-joybot-flight/body/play/idles/cues/showoff.sh, run-ideas.sh, run-twolistens.sh, run-spriteframes.sh, run-picturerefs.sh, run-joybot-bench.sh (fake model only), --bridge, --talk, --markerundo, --doit, --trouble, --longday, --hunt, --history, --effects, run-talk.sh, run-bridge.sh
#
# The logs are public: nothing here prints a secret, and no live model is ever called (no key exists here).
# Exit code: the number of suites that failed.
#
# Work left out is never a pass: a suite says it with "NOT RUN: <what>: <why>" (see run-studio-all.sh) and is shown as NOT RUN
# (exit 77) or PARTLY (exit 0), with the reason under its own heading. A suite that ends well with no result line fails.
set -u
cd "$(dirname "$0")/../.." || exit 1

SUITES="${*:-all}"
SUITES="${SUITES//,/ }"
[ "$SUITES" = "all" ] && SUITES="jb-core jb-gl jb-androidkit jb-android app-unit studio joyfolder joybot"

OUT=cloud-out
LOGS=$OUT/logs
mkdir -p "$LOGS"
SUM=$OUT/tests-summary.md
FAILS=$OUT/failures.md
LIST=$OUT/failing-tests.md
NOTRUN=$OUT/not-run.md
JUNIT=$OUT/junit
rm -rf "$JUNIT"
: > "$FAILS"
: > "$LIST"
: > "$NOTRUN"
ROWS=()
failed=0

# One suite's JUnit XML -> "tests failures errors skipped". Each failing test gets a line in $LIST (class.method and
# the first line of its message), its message and first stack lines in $FAILS, and its XML file a trimmed copy under
# $JUNIT, which is uploaded with the summary.
junit() {   # suite results-dir...
    NOTRUN="$NOTRUN" python3 tools/cloud/junit_summary.py "$1" "$LIST" "$FAILS" "$JUNIT" "${@:2}"
}

record() {   # suite seconds ok result [the word in place of PASS]
    local mark="${5:-PASS}"
    [ "$3" = 1 ] || { mark="FAIL"; failed=$((failed + 1)); }
    ROWS+=("| $1 | $mark | $(( $2 / 60 ))m $(( $2 % 60 ))s | $4 |")
    echo "$mark $1 ($2 s): $4"
}

gradle_suite() {   # name results-dir gradle-args...
    local name=$1 dir=$2; shift 2
    rm -rf "$dir"
    local start=$(date +%s) ok=1
    bash "$(dirname "${BASH_SOURCE[0]}")/gradlew-retry.sh" "$@" --continue > "$LOGS/$name.log" 2>&1 || ok=0
    grep '^gradlew-retry:' "$LOGS/$name.log" || true   # a second try is seen, also when it passes
    local secs=$(( $(date +%s) - start ))
    read -r t f e s < <(junit "$name" "$dir")
    if [ "$t" = 0 ] && [ "$ok" = 0 ]; then
        echo "- \`$name\` Gradle failed before any test ran (its errors are under Failures)" >> "$LIST"
        { echo "#### $name: Gradle failed before any test ran"; echo '```'; grep -E "error:|e: |FAILURE|What went wrong" -A3 "$LOGS/$name.log" | head -40; echo '```'; echo; } >> "$FAILS"
    fi
    [ "$f" = 0 ] && [ "$e" = 0 ] || ok=0
    if [ "$t" = 0 ] && [ "$ok" = 1 ]; then ok=0; echo "- \`$name\` Gradle ended well and ran no test" >> "$LIST"; fi
    record "$name" "$secs" "$ok" "$t tests, $((f + e)) failed, $s skipped"
}

harness() {   # name result-pattern command...
    local name=$1 pattern=$2; shift 2
    local start=$(date +%s) ok=1 rc=0 mark=PASS
    "$@" > "$LOGS/$name.log" 2>&1 || { rc=$?; ok=0; }
    local secs=$(( $(date +%s) - start ))
    local line
    line=$(grep -E "$pattern" "$LOGS/$name.log" | tail -1)
    if grep -qE '^NOT RUN: .+: .+' "$LOGS/$name.log"; then
        if [ "$rc" = 77 ]; then ok=1; mark="NOT RUN"; line="nothing of it was run"; elif [ "$rc" = 0 ]; then mark=PARTLY; fi
        [ "$ok" = 0 ] || grep -E '^NOT RUN: .+: .+' "$LOGS/$name.log" | sed "s|^NOT RUN: |- \`$name\` |" >> "$NOTRUN"
    fi
    [ -n "$line" ] || { ok=0; line="(no result line; last: $(tail -1 "$LOGS/$name.log" | cut -c1-120))"; }
    if [ "$mark" != "NOT RUN" ] && echo "$line" | grep -qE '(^|[^0-9.])0 (pass(ed)?|checks|tests|assertions)\b'; then ok=0; fi
    if [ "$ok" = 0 ]; then
        [ "$name" = studio ] || echo "- \`$name\` failed: $line" >> "$LIST"
        { echo "#### $name"; echo '```'; tail -40 "$LOGS/$name.log"; echo '```'; echo; } >> "$FAILS"
    fi
    record "$name" "$secs" "$ok" "$line" "$mark"
}

# The same for a runner that an older branch may not have: this file comes from another commit than the branch it tests.
if_there() {   # name result-pattern runner
    if [ ! -f "$3" ]; then
        echo "NOT RUN: a whole runner: this branch does not have it"
        echo "- \`$1\` this branch does not have $3" >> "$NOTRUN"
        record "$1" 0 1 "this branch does not have $3" "NOT RUN"; return 0
    fi
    harness "$1" "$2" bash "$3"
}

for s in $SUITES; do
    case "$s" in
        jb-core)       gradle_suite jb-core joybrush/core/build/test-results -p joybrush :core:jvmTest ;;
        jb-gl)
            if [ ! -f joybrush/tools/gl_checks.js ]; then
                echo "NOT RUN: the shader checks: this branch does not have them"
                echo "- \`jb-gl\` this branch does not have joybrush/tools/gl_checks.js" >> "$NOTRUN"
                record jb-gl 0 1 "this branch does not have them" "NOT RUN"
            else
                # The checks read files that core's fixture tests write. Gradle does not know of those files: when jb-core comes
                # out of its cache, the results are there and the files are not (12-29: 6 of 11 red). So the tests that write
                # them run here every time, past the cache.
                if bash "$(dirname "${BASH_SOURCE[0]}")/gradlew-retry.sh" -p joybrush :core:jvmTest --rerun --no-build-cache --tests '*FixtureTest' > "$LOGS/jb-gl-fixtures.log" 2>&1; then
                    npm install --no-save --prefix "${RUNNER_TEMP:-/tmp}/gl" playwright-core@1.62.1 > "$LOGS/jb-gl-npm.log" 2>&1
                    NODE_PATH="${RUNNER_TEMP:-/tmp}/gl/node_modules" harness jb-gl "^shader checks:" node joybrush/tools/gl_checks.js
                else
                    echo "- \`jb-gl\` core's fixture tests failed, so no shader check ran" >> "$LIST"
                    { echo "#### jb-gl: core's fixture tests"; echo '```'; grep -E "error:|e: |FAILED|What went wrong" -A3 "$LOGS/jb-gl-fixtures.log" | head -40; echo '```'; echo; } >> "$FAILS"
                    record jb-gl 0 0 "core's fixture tests failed, so no shader check ran"
                fi
            fi ;;
        jb-androidkit) gradle_suite jb-androidkit joybrush/androidkit/build/test-results -p joybrush :androidkit:test ;;
        # Without Gradle's saved plan: after a suite with "-p joybrush" it could not be read back, 14 times out of 14 on
        # 12-24/25, and never otherwise (__buildFusService__). A runner starts with no plan, so nothing is lost.
        jb-android)    gradle_suite jb-android joybrush-android/build/test-results :joybrush-android:testDebugUnitTest --no-configuration-cache ;;
        app-unit)      gradle_suite app-unit app/build/test-results/testDefaultDebugUnitTest :app:testDefaultDebugUnitTest ;;
        studio)
            # The loudness suite runs a real ffmpeg, which this machine does not have. If it cannot be fetched, the suite
            # says NOT RUN.
            command -v ffmpeg >/dev/null 2>&1 || {
                timeout 300 sudo apt-get install -y -q ffmpeg || { timeout 120 sudo apt-get update -q; timeout 300 sudo apt-get install -y -q ffmpeg; }
            } > "$LOGS/ffmpeg-install.log" 2>&1 || echo "ffmpeg could not be fetched: $(tail -1 "$LOGS/ffmpeg-install.log" | cut -c1-150)"
            harness studio "^Studio harness:" bash tools/jvm-harness/run-studio-all.sh
            # Every suite's own lines, for whoever reads the run later.
            bash "$(dirname "${BASH_SOURCE[0]}")/studio_log.sh" "$LOGS/studio.log" tools/jvm-harness/out-studio-all "$OUT/studio-log.txt" \
                || echo "the whole Studio log could not be written"
            grep -E '^(NOT RUN|PARTLY) ' "$LOGS/studio.log" | sed -E 's/^(NOT RUN|PARTLY) +([^ ]+) +[0-9]+s +(not run: )?/- `studio \/ \2` /' >> "$NOTRUN"
            # Each failing harness suite's own last lines (the overall log only names it).
            for l in tools/jvm-harness/out-studio-all/*.log; do
                n=$(basename "$l" .log)
                if grep -q "^FAIL *$n " "$LOGS/studio.log" 2>/dev/null; then
                    why=$(grep -E "FAIL|Exception|Error|expected" "$l" | head -1 | cut -c1-180)
                    echo "- \`studio / $n\` ${why:-failed (its last lines are under Failures)}" >> "$LIST"
                    { echo "#### studio / $n"; echo '```'; tail -30 "$l"; echo '```'; echo; } >> "$FAILS"
                fi
            done ;;
        joyfolder)
            harness joyfolder "pass(ed)?, .* fail" bash tools/joyfolder-tests/run.sh ;;
        joybot)
            harness joybot-flight "flights," bash tools/jvm-harness/run-joybot-flight.sh
            harness joybot-body "body language" bash tools/jvm-harness/run-joybot-body.sh
            harness open-doors "open-doors:" python3 -B tools/check_open_doors.py
            harness library-parts "library parts:" python3 -B tools/play/test_library_parts.py
            harness joybot-play "checks, .* failed" bash tools/jvm-harness/run-joybot-play.sh
            harness joybot-idles "checks, .* failed" bash tools/jvm-harness/run-joybot-idles.sh
            harness joybot-cues "checks, .* failed" bash tools/jvm-harness/run-joybot-cues.sh
            if_there joybot-undoask "passed, .* failed" tools/jvm-harness/run-joybot-undoask.sh
            harness joybot-showoff "checks, .* failed" bash tools/jvm-harness/run-joybot-showoff.sh
            harness joybot-firsts "checks, .* failed" bash tools/jvm-harness/run-joybot-firsts.sh
            harness joybot-ideas "passed, .* failed" bash tools/jvm-harness/run-ideas.sh
            harness joybot-spriteframes "passed, .* failed" bash tools/jvm-harness/run-spriteframes.sh
            if_there joybot-cutout "passed, .* failed" tools/jvm-harness/run-cutout.sh
            harness joybot-personcut "passed, .* failed" bash tools/jvm-harness/run-personcut.sh
            harness slide-offline "passed, .* failed" bash tools/jvm-harness/run-slideoffline.sh
            if_there joybot-aiapps "passed, .* failed" tools/jvm-harness/run-aiapps.sh
            if_there joybot-helppick "passed, .* failed" tools/jvm-harness/run-helppick.sh
            harness joybot-picturerefs "passed, .* failed" bash tools/jvm-harness/run-picturerefs.sh
            # The bench exits 0 whatever its tasks did: its last line is the grade ("fake 74/74 passed (100%)").
            harness joybot-bench "FAKE run|passed \(" bash tools/jvm-harness/run-joybot-bench.sh
            grep -E "^FAIL " "$LOGS/joybot-bench.log" | sed 's/^/- `joybot-bench` /' >> "$LIST" || true
            harness joybot-bridge "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --bridge
            harness joybot-talk "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --talk
            harness joybot-talk-unit "passed, .* failed" bash tools/jvm-harness/run-talk.sh
            harness joybot-bridge-unit "passed, .* failed" bash tools/jvm-harness/run-bridge.sh
            harness joybot-language "passed, .* failed" bash tools/jvm-harness/run-language.sh
            harness joybot-markerundo "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --markerundo
            harness joybot-twolistens "passed, .* failed" bash tools/jvm-harness/run-twolistens.sh
            harness joybot-doit "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --doit
            harness joybot-trouble "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --trouble
            harness joybot-longday "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --longday
            harness joybot-hunt "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --hunt
            harness joybot-history "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --history
            harness joybot-filmmarks "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --filmmarks
            harness joybot-cuts "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --cuts
            harness joybot-strikes "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --strikes
            harness joybot-effects "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --effects
            harness joybot-landings "passed, .* failed" bash tools/jvm-harness/run-joybot-bench.sh --landings ;;
        *) record "$s" 0 0 "unknown suite (known: jb-core jb-gl jb-androidkit jb-android app-unit studio joyfolder joybot)" ;;
    esac
done

{
    echo "### Tests @ ${TESTS_REF:-?} (${TESTS_SHA:-?})"
    echo
    echo "| Suite | Result | Time | Count |"
    echo "|---|---|---|---|"
    printf '%s\n' "${ROWS[@]}"
    echo
    if [ -s "$NOTRUN" ]; then echo "### Not run, so not passed ($(wc -l < "$NOTRUN"))"; echo; cat "$NOTRUN"; echo; fi
    if [ -s "$LIST" ]; then echo "### Failing tests ($(wc -l < "$LIST"))"; echo; cat "$LIST"; echo; fi
    if [ -s "$FAILS" ]; then echo "### Failures"; echo; cat "$FAILS"; else echo "No failures."; fi
} > "$SUM"
cat "$SUM"
exit "$failed"
