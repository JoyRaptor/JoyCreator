#!/usr/bin/env bash
# The whole log of the Studio list in one text file: the list's own lines, then every suite's own output, in the order they ran.
# run-tests.sh writes it beside tests-summary.md, so a suite's own lines ("WikiOlderAppTest: 4 passed") can be read after a run.
# Usage: bash tools/cloud/studio_log.sh <the list's log> <folder of the suites' logs> <the file to write>
#
# The file is public. On 12-29 the logs of a full pass were searched: only made-up test values and 127.0.0.1 were in them. A
# runner must never print a serial, a real address, a key or a person's name (nor the environment, which can hold them).
set -u
list=$1; logs=$2; out=$3
{
    echo "The Studio list @ ${TESTS_REF:-?} (${TESTS_SHA:-?})"
    echo
    cat "$list"
    # Only the suites this run names: the folder can hold older logs. A suite that left two things out has two lines.
    sed -nE 's/^(PASS|FAIL|PARTLY|NOT RUN|MISSING) +([a-z0-9][A-Za-z0-9_-]*)( .*)?$/\2/p' "$list" | awk '!seen[$0]++' | while IFS= read -r s; do
        echo
        echo "===== $s"
        if [ -f "$logs/$s.log" ]; then cat "$logs/$s.log"; else echo "(it left no log)"; fi
    done
} > "$out"
