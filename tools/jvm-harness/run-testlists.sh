#!/usr/bin/env bash
# No test script is forgotten (tools/check_test_lists.py), and that check's own test. In the UI gate too, but a push that
# only adds a test script starts this list and not the gate.
cd "$(dirname "$0")/../.." || exit 1
PY=python; command -v python >/dev/null 2>&1 || PY=python3
"$PY" -B tools/test_check_test_lists.py && "$PY" -B tools/check_test_lists.py || exit 1
# Nor does one leave work out without a word (tools/check_no_silent_skips.py).
"$PY" -B tools/test_check_no_silent_skips.py && "$PY" -B tools/check_no_silent_skips.py || exit 1
# Nor on an emulator: what one class of phone tests did, and which of its methods it left out.
"$PY" -B tools/cloud/test_class_result.py || exit 1
# Nor when the emulator dies or a part's time is up: the classes left over are listed.
"$PY" -B tools/cloud/test_emu_part.py || exit 1
# And which of them each part of a full emulator run takes: every one once, the heavy ones last.
"$PY" -B tools/cloud/test_shard_classes.py
