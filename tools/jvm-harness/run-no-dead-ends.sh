#!/usr/bin/env bash
# Ranked #12 (FadCam leftovers): Records must not offer rows that only say "coming soon".
# Source check: the FadDrive upload row and the batch Save pill are gone from everyday view.
set -u
cd "$(dirname "$0")/../.." || exit 1
fail=0
A=app/src/main/java/com/fadcam/ui/RecordsAdapter.java
F=app/src/main/java/com/fadcam/ui/RecordsFragment.java
grep -q "action_upload_faddrive" "$A" && { echo "FAIL: $A still offers the FadDrive 'coming soon' row"; fail=1; }
grep -q "records_batch_coming_soon" "$F" && { echo "FAIL: $F batch Save still only says coming soon"; fail=1; }
M=app/src/main/java/com/fadcam/ui/components/ModeSwitcherComponent.java
grep -q "hideUnbuiltMicChip" "$M" || { echo "FAIL: $M still shows the Mic chip that only says 'coming soon'"; fail=1; }
grep -q "showComingSoonToast(context.getString(R.string.fadmic_coming_soon))" "$M" && { echo "FAIL: $M still toasts FadMic coming soon"; fail=1; }
[ $fail = 0 ] && echo "no-dead-ends: source checks pass"
exit $fail
