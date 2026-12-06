#!/usr/bin/env bash
# TAB-1 (cloud emulator, 12-05 and again 12-06 before the fix): the lobby crashed the whole app when the window changed
# size under it. LobbyFragment.paintMarquee posts centreOnActive; after a resize took the fragment away, that ran
# dp() on a fragment with no context: "IllegalStateException: Fragment LobbyFragment not attached to a context"
# (centreOnActive -> scrollTargetFor -> dp). The strip's queued callbacks must find the strip gone.
set -u
cd "$(dirname "$0")/../.." || exit 1
F=app/src/main/java/com/fadcam/ui/lobby/LobbyFragment.java
method() { awk -v sig="$1" 'index($0, sig){on=1} on{print} on&&/^    }\r?$/{exit}' "$F"; }
fail=0
method "public void onDestroyView() {" | grep -q "marquee = null;" || { echo "FAIL: onDestroyView leaves the strip for queued callbacks"; fail=1; }
method "public void onDestroyView() {" | grep -q "removeCallbacks(marqueeSettle)" || { echo "FAIL: onDestroyView leaves the strip's settle queued"; fail=1; }
for m in "private void centreOnActive() {" "private void layoutMarquee() {" "private void settleMarquee() {"; do
  method "$m" | sed -n 2p | grep -q "isAdded()" || { echo "FAIL: $m runs on a lobby that has gone"; fail=1; }
done
method "private void scrollToWord(View word, boolean commit) {" | grep -q "if (!isAdded() || marquee == null) return;" \
  || { echo "FAIL: a snap that ends after the lobby went away still measures"; fail=1; }
[ $fail = 0 ] && echo "ok   the lobby's strip callbacks stop once the lobby has gone (window resize)"
exit $fail
