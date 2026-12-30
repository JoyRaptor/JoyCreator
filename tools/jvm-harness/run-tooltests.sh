#!/usr/bin/env bash
# The tests of our own tools, and of file formats that a tool writes and the app reads: Avatar characters and scenes, app downloads in
# parts, JoyBrush's papers, archives and proof lists, the Select bench, Joybot's steady loops. No app code is compiled. On no list
# until 12-29.
set -u
cd "$(dirname "$0")/../.." || exit 1
PY=python; "$PY" -c "import sys" >/dev/null 2>&1 || PY=python3
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
n=0; bad=0
tool() {
  local name; for name in "$@"; do case "$name" in *.py|*.mjs) break ;; esac; done
  n=$((n+1)); echo "== $name"
  "$@" > "$T/said" 2>&1 || { echo "FAIL $name"; cat "$T/said"; bad=$((bad+1)); return; }
  tail -3 "$T/said"
}
py() { tool "$PY" -B "$@"; }
for t in tools/test_watercolour_ordinary_acceptance.py tools/tests/test_apk_delta.py tools/tests/test_joybrush_docs.py \
         tools/play/test_contact.py tools/motionref/test_blind_review.py tools/joybot/check_steady.py \
         joybrush/tools/diagnostics/test_jb_archive_report.py joybrush/tools/paper/test_approved_evaluation.py \
         tasks/joybrush/ui-scripts/test_validate_select_bench.py; do
  py "$t"
done
py tasks/joybrush/ui-scripts/test_run_select_bench.py
if grep -q "skipped=" "$T/said"; then echo "NOT RUN: letting a phone claim go the Windows way, 1 test: this machine is not Windows"; fi
py joybrush/tools/paper/test_pack.py --xml "$T/pack.xml"
py joybrush/tools/diagnostics/test_evidence_manifest.py
if grep -q "skipped=" "$T/said"; then echo "NOT RUN: a proof file that is a link, 1 test: this machine makes no links"; fi
if command -v node >/dev/null 2>&1; then tool node tasks/avatar/format-tests/run.mjs
else echo "NOT RUN: the Avatar file format, both ways round: no node on this machine"; fi
echo "$((n-bad)) of $n tool tests passed, $bad failed"
[ "$bad" = 0 ]
