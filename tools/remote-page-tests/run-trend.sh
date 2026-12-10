#!/usr/bin/env bash
# trend.js: passes, then each planted fault (a mutated copy) must make the test fail.
set -u
cd "$(dirname "$0")/../.." || exit 1
T=app/src/main/assets/web/js/trend.js
node tools/remote-page-tests/trend.test.js "$T" || exit 1
bad=0
M=$(mktemp -d)
fault() {
  sed "$2" "$T" > "$M/trend.js"
  if cmp -s "$T" "$M/trend.js"; then echo "FAULT $1: nothing changed"; bad=1; return; fi
  if node tools/remote-page-tests/trend.test.js "$M/trend.js" >/dev/null 2>&1; then echo "FAULT $1: NOT caught"; bad=1; else echo "fault caught: $1"; fi
}
fault "warns on too few samples" 's/samples.length < 3/samples.length < 1/'
fault "warns on under a minute" 's/dtMin < 1/dtMin < 0/'
fault "warns far in the future" 's/minutes <= horizonMin/true/'
fault "warns when moving away" 's/(toGo > 0) !== (rate > 0)/false/'
fault "battery never warns" 's/batteryMinutes(samples) {/batteryMinutes(samples) { return null;/'
exit $bad
