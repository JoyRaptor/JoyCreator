#!/usr/bin/env bash
# The Remote browser page's own checks: words and hover labels (with their planted faults) and Joybot's trend warnings.
set -u
cd "$(dirname "$0")/../.." || exit 1
python tools/check_remote_page.py || { echo "FAIL remotepage (words/labels)"; exit 1; }
python tools/check_remote_page.py --selftest | grep -q "NOT CAUGHT" && { echo "FAIL remotepage (a planted fault was not caught)"; exit 1; }
bash tools/remote-page-tests/run-trend.sh | grep -q "NOT caught\|FAIL" && { echo "FAIL remotepage (trend)"; exit 1; }
node tools/remote-page-tests/live.test.js || { echo "FAIL remotepage (live picture)"; exit 1; }
node tools/remote-page-tests/quality.test.js || { echo "FAIL remotepage (quality)"; exit 1; }
node tools/remote-page-tests/record-button.test.js || { echo "FAIL remotepage (record button)"; exit 1; }
# The code box stays away until the page can use it: sent earlier, the page reloads and the code is lost (a real phone, 12-23).
grep -q '<section id="login" hidden>' app/src/main/assets/web/index.html || { echo "FAIL remotepage (the code box shows before it works)"; exit 1; }
echo "PASS remotepage"
