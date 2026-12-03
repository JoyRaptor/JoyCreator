#!/usr/bin/env bash
# SHELL-61 slice: the Capture pages (camera home and screen-record home) keep to the reading column
# on a wide window, and the column maths they use still passes. Source check, then SizeClassTest.
set -u
cd "$(dirname "$0")/../.." || exit 1
fail=0
for f in app/src/main/java/com/fadcam/ui/HomeFragment.java; do
  if ! grep -Eq "class HomeFragment extends BaseFragment implements .*ContentColumn\.Page" "$f"; then
    echo "FAIL: $f is not a ContentColumn.Page (Capture stretches across a tablet)"; fail=1
  fi
done
grep -q "pageColumnDp(root.findViewById(R.id.leftPanel)" app/src/main/java/com/fadcam/ui/HomeFragment.java \
  || { echo "FAIL: HomeFragment no longer lets the sideways two-panel layout use the whole window"; fail=1; }
# FadRecHomeFragment extends HomeFragment, so it must not be a Page of its own twice-over: it inherits.
grep -q "class FadRecHomeFragment extends HomeFragment" app/src/main/java/com/fadcam/fadrec/ui/FadRecHomeFragment.java \
  || { echo "FAIL: FadRecHomeFragment no longer extends HomeFragment; add Page to it"; fail=1; }
[ $fail = 0 ] && echo "capture-column: source checks pass"
[ $fail = 0 ] || exit 1
bash tools/jvm-harness/run-sizeclass.sh
