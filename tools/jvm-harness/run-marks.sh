#!/usr/bin/env bash
# Timeline marks: half-made region, mark stepping, ruler hover names, the marks' own file.
set -e
here="$(cd "$(dirname "$0")" && pwd)"
bash "$here/markers/run-draft.sh"
bash "$here/markers/run-step.sh"
bash "$here/markers/run-tip.sh"
bash "$here/markers/run-chip.sh"
bash "$here/markers/run-minidots.sh"
bash "$here/markers/run-store.sh"
