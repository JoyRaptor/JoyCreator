#!/usr/bin/env bash
# FILE-1 (Note 9, 12-05): a big shared-in file showed only "Saving…" for the whole copy. The card's progress
# ("clip.mp4: 1.2 GB of 2.0 GB") was written into the body line, which show("Saving…", "") had hidden, and nothing
# made it visible again. The progress must go through a call that shows the line.
set -u
cd "$(dirname "$0")/../.." || exit 1
F=app/src/main/java/com/fadcam/joyfolder/studio/ShareInActivity.java
body=$(awk '/private JoyFolder.Progress progressFor\(/{on=1} on{print} on&&/^    }$/{exit}' "$F")
[ -n "$body" ] || { echo "FAIL: progressFor not found"; exit 1; }
if echo "$body" | grep -q "body.setText(" && ! echo "$body" | grep -q "setVisibility(View.VISIBLE)\|showBody("; then
  echo "FAIL: the share-in progress is written into a line that stays hidden"; exit 1
fi
echo "$body" | grep -q "showBody(" || { echo "FAIL: progressFor does not show its line"; exit 1; }
grep -q "private void showBody(" "$F" || { echo "FAIL: no showBody helper"; exit 1; }
awk '/private void showBody\(/{on=1} on{print} on&&/^    }$/{exit}' "$F" | grep -q "View.VISIBLE" \
  || { echo "FAIL: showBody does not make the line visible"; exit 1; }
echo "ok   a big share-in's progress line is shown while it copies"
